package com.mmplayer.android.player

import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.floor

/** Playback state derived from mpv's idle-active/pause properties. */
sealed interface EngineState {
    data object Idle : EngineState
    data object Paused : EngineState
    data object Playing : EngineState
    val isPlaying: Boolean get() = this is Playing
}

/**
 * libmpv engine. A HandlerThread "mpv-pump" drains nativeWaitEvent on a wakeup message or
 * a ≤250 ms timeout; time-pos is throttled to 4 Hz (latest kept, flushed on due, like the
 * desktop mod_mpv). All other native calls may come from any thread (mpv locks internally;
 * the contract only requires event draining on the pump thread).
 */
class MpvPlayer(
    createOptions: Array<String> = emptyArray(),
    /** Per-load proxy for the `http-proxy` loadfile opt (scheme-completed), null = direct/unset. */
    private val proxyResolver: (String) -> String? = { null },
) {

    companion object {
        private const val TAG = "MpvPlayer"
        private const val PUMP_TIMEOUT_MS = 250L
        private const val POSITION_THROTTLE_MS = 250L
        private const val OBS_TIME_POS = 1L
        private const val OBS_DURATION = 2L
        private const val OBS_PAUSE = 3L
        private const val OBS_IDLE_ACTIVE = 4L

        /**
         * Network tuning ported from desktop mmplayer app/player.ts:43-54. These names are
         * mpv OPTIONS, not properties: they must be set before mpv_initialize (nativeCreate
         * applies each "name=value" via mpv_set_option_string); after init they only exist
         * as options, so set-property fails silently (mp_property_do rejects options).
         */
        internal val NETWORK_TUNING: List<String> = listOf(
            "cache=yes",
            "demuxer-max-bytes=32MiB",
            "demuxer-readahead-secs=30",
            "cache-secs=60",
            "network-timeout=20",
            "stream-lavf-o=reconnect=1,reconnect_streamed=1,reconnect_on_network_error=1,reconnect_delay_max=10",
        )

        /** Create-time option list: vid=no first, then tuning, then caller extras (mpv last-wins). */
        internal fun createOptionList(tuning: List<String>, extra: Array<String>): List<String> =
            listOf("vid=no") + tuning + extra
    }

    private val pumpThread = HandlerThread("mpv-pump").apply { start() }
    private val pump = Handler(pumpThread.looper)

    @Volatile private var handle: Long = 0L
    @Volatile private var idleActive: Boolean = true
    @Volatile private var pauseProp: Boolean = true

    /** URL passed to the last successful load(); null after stop/destroy. */
    @Volatile var currentUrl: String? = null
        private set

    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    val state: StateFlow<EngineState> = _state.asStateFlow()
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()
    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    /** Raw event tap (end-file, playback-restart, seek, log, ...). */
    private val _events = MutableSharedFlow<MpvEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<MpvEvent> = _events.asSharedFlow()

    // time-pos throttle: keep the latest value, flush when due (4 Hz).
    @Volatile private var lastPosFlushMs = 0L
    @Volatile private var pendingPosMs: Long? = null
    @Volatile private var posFlushScheduled = false
    private val flushPosition = Runnable {
        posFlushScheduled = false
        val pending = pendingPosMs ?: return@Runnable
        pendingPosMs = null
        lastPosFlushMs = SystemClock.uptimeMillis()
        _positionMs.value = pending
    }

    private val wakeHook: () -> Unit = {
        pump.removeCallbacks(wakeupRunnable)
        pump.post(wakeupRunnable)
    }
    private val wakeupRunnable = Runnable { drainEvents() }
    private val timeoutRunnable = object : Runnable {
        override fun run() {
            drainEvents()
            pump.postDelayed(this, PUMP_TIMEOUT_MS)
        }
    }

    init {
        val abi = runCatching { MpvNative.nativeAbiVersion() }.getOrNull()
        if (abi != null && abi != 1) Log.w(TAG, "bridge ABI $abi != 1")
        val created = MpvNative.nativeCreate(createOptionList(NETWORK_TUNING, createOptions).toTypedArray())
        if (created == 0L) error("mpv create failed: " + MpvNative.nativeErrorString(created))
        handle = created
        MpvNative.nativeObserveProperty(created, "time-pos", OBS_TIME_POS)
        MpvNative.nativeObserveProperty(created, "duration", OBS_DURATION)
        MpvNative.nativeObserveProperty(created, "pause", OBS_PAUSE)
        MpvNative.nativeObserveProperty(created, "idle-active", OBS_IDLE_ACTIVE)
        MpvNative.wakeupHook = wakeHook
        MpvNative.nativeSetWakeupCallback(created)
        pump.postDelayed(timeoutRunnable, PUMP_TIMEOUT_MS)
    }

    // --- pump thread -----------------------------------------------------------------

    /** Drains every pending event (pump thread only). */
    private fun drainEvents() {
        val h = handle
        if (h == 0L) return
        while (true) {
            val json = MpvNative.nativeWaitEvent(h, 0) ?: return
            val event = parseMpvEvent(json) ?: continue
            _events.tryEmit(event)
            handleEvent(event)
        }
    }

    private fun handleEvent(event: MpvEvent) {
        when (event) {
            is MpvEvent.PropertyChange -> when (event.name) {
                "time-pos" -> onTimePos(event.value)
                // mpv reports duration in seconds (like time-pos); the flow is ms.
                "duration" -> if (!event.value.isJsonNull) _durationMs.value = (event.value.asDouble * 1000).toLong().coerceAtLeast(0)
                "pause" -> { pauseProp = event.value.asBoolean; refreshState() }
                "idle-active" -> {
                    idleActive = event.value.asBoolean
                    if (idleActive) flushPendingPosition()
                    refreshState()
                }
            }
            is MpvEvent.Log -> {
                val text = event.text.trimEnd()
                if (event.level == "error" || event.level == "fatal") Log.w(TAG, "mpv[${event.prefix}] ${event.level}: $text")
                else Log.d(TAG, "mpv[${event.prefix}] ${event.level}: $text")
            }
            else -> Unit
        }
    }

    private fun onTimePos(value: JsonElement) {
        if (value.isJsonNull) return
        val ms = (value.asDouble * 1000).toLong().coerceAtLeast(0)
        val now = SystemClock.uptimeMillis()
        if (now - lastPosFlushMs >= POSITION_THROTTLE_MS) {
            lastPosFlushMs = now
            pendingPosMs = null
            _positionMs.value = ms
        } else {
            pendingPosMs = ms
            if (!posFlushScheduled) {
                posFlushScheduled = true
                pump.postDelayed(flushPosition, POSITION_THROTTLE_MS - (now - lastPosFlushMs))
            }
        }
    }

    private fun flushPendingPosition() {
        pendingPosMs?.let { _positionMs.value = it }
        pendingPosMs = null
    }

    private fun refreshState() {
        _state.value = when {
            idleActive -> EngineState.Idle
            pauseProp -> EngineState.Paused
            else -> EngineState.Playing
        }
    }

    // --- ops (any caller thread) -----------------------------------------------------------------

    /**
     * Loads a URL/file. Headers are split like desktop player.ts:134-144: user-agent/referer
     * become per-loadfile options (with %byte-length% encoding), the rest go into the global
     * http-header-fields change-list (cleared first so they never leak into other loads).
     */
    fun load(url: String, startMs: Long = 0, headers: Map<String, String> = emptyMap()): Boolean {
        val h = handle
        if (h == 0L) return false
        MpvNative.nativeCommand(h, arrayOf("change-list", "http-header-fields", "clr", ""))
        val opts = mutableListOf<String>()
        // Desktop player.ts:142 pushes http-proxy as a per-loadfile opt (not set-property);
        // loadfile opts join with ",", so a comma in the proxy value would corrupt the string.
        proxyResolver(url)?.let { px ->
            if (',' !in px) opts += "http-proxy=$px"
            else Log.w(TAG, "http-proxy skipped: value contains a comma")
        }
        if (startMs > 0) opts += "start=${seconds(startMs)}"
        for ((key, value) in headers) when {
            key.equals("user-agent", ignoreCase = true) -> opts += "user-agent=${mpvOption(value)}"
            key.equals("referer", ignoreCase = true) || key.equals("referrer", ignoreCase = true) -> opts += "referrer=${mpvOption(value)}"
            else -> MpvNative.nativeCommand(h, arrayOf("change-list", "http-header-fields", "append", "$key: $value"))
        }
        val args = if (opts.isEmpty()) arrayOf("loadfile", url) else arrayOf("loadfile", url, "replace", "-1", opts.joinToString(","))
        if (MpvNative.nativeCommand(h, args) == null) {
            Log.w(TAG, "loadfile failed: " + MpvNative.nativeErrorString(h))
            return false
        }
        currentUrl = url
        _durationMs.value = 0
        pendingPosMs = null
        _positionMs.value = startMs.coerceAtLeast(0)
        return true
    }

    // Flag properties parse their string via m_option's bool parser, which only accepts
    // yes/no (empty = yes) — "false"/"true" are rejected with "Invalid parameter for pause
    // flag" and the set silently fails.
    fun play(): Boolean = setProperty("pause", "no")
    fun pause(): Boolean = setProperty("pause", "yes")
    fun togglePlay(): Boolean = if (_state.value.isPlaying) pause() else play()

    /** Live streams have no timeline; callers skip seek for them. */
    fun seekMs(ms: Long): Boolean = command("seek", seconds(ms.coerceAtLeast(0)), "absolute") != null

    fun stop(): Boolean {
        currentUrl = null
        pendingPosMs = null
        _positionMs.value = 0
        return command("stop") != null
    }

    fun setProperty(name: String, value: String): Boolean =
        MpvNative.nativeSetPropertyString(handle, name, value) == 0

    fun getProperty(name: String): JsonElement? =
        MpvNative.nativeGetPropertyString(handle, name)?.let { runCatching { JsonParser.parseString(it) }.getOrNull() }

    fun command(vararg args: String): String? = MpvNative.nativeCommand(handle, arrayOf(*args))

    fun destroy() {
        pump.removeCallbacksAndMessages(null)
        val h = handle
        if (h != 0L) {
            handle = 0L
            if (MpvNative.wakeupHook === wakeHook) MpvNative.wakeupHook = null
            MpvNative.nativeDestroy(h)
        }
        pumpThread.quitSafely()
    }

    /** mpv time options are seconds; whole seconds print without a decimal part. */
    private fun seconds(ms: Long): String {
        val sec = ms / 1000.0
        return if (sec == floor(sec)) sec.toLong().toString() else sec.toString()
    }

    /** mpv option value with explicit UTF-8 byte length (%N%value), like desktop's opt(). */
    private fun mpvOption(value: String): String = "%${value.toByteArray(Charsets.UTF_8).size}%$value"
}