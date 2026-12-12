package com.mmplayer.android.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.mmplayer.android.MmApplication
import com.mmplayer.android.data.Song
import com.mmplayer.android.plugins.AudioQuality
import com.mmplayer.android.plugins.PluginJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Repeat modes. Int values match the old media3 Player.REPEAT_MODE_* constants so the
 * persisted QueueSnapshot.repeat and the UI keep working unchanged.
 */
object RepeatMode {
    const val OFF = 0
    const val ALL = 1
    const val ONE = 2
}

/**
 * Owns the [MpvPlayer] engine and the queue (port of desktop mmplayer app/player.ts:
 * seq/one/all + shuffle with order-preserving restore, enqueue/playNext/removeAt/move/
 * clear/jumpTo, EOF auto-advance). Binds [PlaybackService] for the MediaSession,
 * notification and foreground handling; persistence through the existing QueueStore.
 *
 * Plugin songs resolve their media URL at the prepare boundary (never stored), like
 * desktop's startOnline: getMediaSource → url + headers/UA/referer → engine.load, with
 * backupUrls fallback and one retry.
 */
class PlayerConnection(context: Context) {
    private val appContext = context.applicationContext
    private val container = (appContext as MmApplication).container
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Lazily created so queue restore / service wiring never needs the native libs. */
    val engine: MpvPlayer by lazy {
        MpvPlayer(
            createOptions = MpvTlsCa.createOptions(appContext),
            proxyResolver = { url -> container.proxyConfig.mpvProxy(url) },
        )
    }
    private var engineReady = false

    // --- public state (UI contract) -----------------------------------------------------------------
    private val _current = MutableStateFlow<Song?>(null)
    val current = _current.asStateFlow()
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying = _isPlaying.asStateFlow()
    private val _position = MutableStateFlow(0L)
    val position = _position.asStateFlow()
    private val _duration = MutableStateFlow(0L)
    val duration = _duration.asStateFlow()
    private val _queue = MutableStateFlow<List<Song>>(emptyList())
    val queue = _queue.asStateFlow()
    private val _currentIndex = MutableStateFlow(-1)
    val currentIndex = _currentIndex.asStateFlow()
    private val _source = MutableStateFlow<String?>(null)
    /** Human-readable origin of the current queue, e.g. "歌手 · 周杰伦"; null when unknown (single song or restored queue). */
    val source = _source.asStateFlow()
    private val _order = MutableStateFlow<List<Int>>(emptyList())
    /** Queue indices in actual playback order (differs from list order when shuffle is on). */
    val order = _order.asStateFlow()
    private val _shuffle = MutableStateFlow(false)
    val shuffle = _shuffle.asStateFlow()
    private val _repeat = MutableStateFlow(RepeatMode.OFF)
    val repeat = _repeat.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _quality = MutableStateFlow<AudioQuality?>(null)
    val quality = _quality.asStateFlow()
    private val _preview = MutableStateFlow(false)
    val preview = _preview.asStateFlow()
    private val _replacedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits when play() replaced a different multi-song queue; the UI can offer undoReplace(). */
    val replacedEvents = _replacedEvents.asSharedFlow()

    private class Replaced(val songs: List<Song>, val index: Int, val positionMs: Long, val source: String?, val playing: Boolean)
    private var replaced: Replaced? = null

    // --- queue state (list order is the original order; playOrder is the playback order) -------------------
    private var songs: List<Song> = emptyList()
    private var playOrder: List<Int> = emptyList()
    private var cur: Int = -1
    private var repeatMode: Int = RepeatMode.OFF
    private var shuffleOn: Boolean = false
    private var sourceLabel: String? = null
    /** Restore position applied on the first play after a restart (desktop pl.startAt). */
    private var startAtMs: Long = 0
    /** Bumped on every play request; a late resolve of an older generation is dropped. */
    private var playGen: Int = 0

    /** Desktop recovery state machine: live backoff, in-place retry, error-skip counter. */
    private val recovery = PlaybackRecovery()

    // --- desktop srcState (player.ts:126): resolved source of the current online song -----------
    private var srcGen: Int = -1
    private var srcUrls: List<String> = emptyList()
    private var srcAttempt: Int = 0
    private var srcHeaders: Map<String, String> = emptyMap()
    private var srcStartAt: Long = 0

    /** Something is loaded into mpv (desktop pl.loaded); gates the recovery paths. */
    private var loaded: Boolean = false

    // --- service binding --------------------------------------------------------------------------
    @Volatile private var service: PlaybackService? = null
    private var serviceStarted = false
    private val binderConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = (binder as? PlaybackService.LocalBinder)?.service
        }
        override fun onServiceDisconnected(name: ComponentName?) { service = null }
    }

    init {
        restoreQueue()
        runCatching { appContext.bindService(Intent(appContext, PlaybackService::class.java), binderConnection, Context.BIND_AUTO_CREATE) }
    }

    private fun startEngine() {
        if (engineReady) return
        engineReady = true
        scope.launch { engine.state.collect { onEngineState(it) } }
        scope.launch { engine.positionMs.collect { _position.value = it } }
        scope.launch { engine.durationMs.collect { _duration.value = it } }
        scope.launch { engine.events.collect { onEngineEvent(it) } }
        scope.launch { while (isActive) { delay(5_000); if (_isPlaying.value) persist() } }
    }

    private fun ensureStarted() {
        if (serviceStarted) return
        serviceStarted = true
        runCatching { ContextCompat.startForegroundService(appContext, Intent(appContext, PlaybackService::class.java)) }
    }

    // --- restore --------------------------------------------------------------------------------------

    /** Restored paused with nothing loaded into mpv until the user presses play (desktop restore0). */
    private fun restoreQueue() {
        val saved = runCatching { container.queueStore.load() }.getOrNull() ?: return
        if (saved.songs.isEmpty()) return
        songs = saved.songs
        shuffleOn = saved.shuffle
        repeatMode = saved.repeat.coerceIn(0, 2)
        playOrder = if (saved.shuffle && saved.shuffleOrder.size == songs.size && saved.shuffleOrder.all { it in songs.indices })
            saved.shuffleOrder else songs.indices.toList()
        cur = saved.index.coerceIn(songs.indices)
        startAtMs = saved.positionMs.coerceAtLeast(0)
        _shuffle.value = shuffleOn
        _repeat.value = repeatMode
        _position.value = startAtMs
        _duration.value = songs.getOrNull(cur)?.durationMs ?: 0
        updateQueueFlows()
    }

    private fun updateQueueFlows() {
        _queue.value = songs
        _currentIndex.value = cur
        _order.value = playOrder
        _current.value = songs.getOrNull(cur)
    }

    private fun currentSong(): Song? = songs.getOrNull(cur)

    // --- playback -----------------------------------------------------------------------------------

    /** Replace the queue with [list] and start at [index] (shuffle: starts there, rest shuffled, order kept in the list). */
    fun play(list: List<Song>, index: Int = 0, source: String? = null) {
        if (list.isEmpty()) return
        ensureStarted()
        startEngine()
        val old = songs
        replaced = if (old.size > 1 && old.map { it.id } != list.map { it.id })
            Replaced(old, cur, _position.value, sourceLabel, _isPlaying.value) else null
        songs = list
        sourceLabel = source
        _source.value = source
        val selected = index.coerceIn(list.indices)
        playOrder = if (shuffleOn) shuffleKeep(list.indices.toList(), selected) else list.indices.toList()
        playSong(selected, 0)
        if (replaced != null) _replacedEvents.tryEmit(Unit)
    }

    fun undoReplace() {
        val saved = replaced ?: return
        replaced = null
        songs = saved.songs
        sourceLabel = saved.source
        _source.value = saved.source
        val index = saved.index.coerceIn(saved.songs.indices)
        playOrder = if (shuffleOn) shuffleKeep(saved.songs.indices.toList(), index) else saved.songs.indices.toList()
        ensureStarted()
        startEngine()
        playSong(index, saved.positionMs)
        if (!saved.playing) engine.pause()
    }

    /**
     * Prepare boundary: local file / plain stream → direct loadfile; plugin song →
     * getMediaSource at play time (never stored), headers split into UA/referer options +
     * http-header-fields, backupUrls fallback, one retry.
     */
    private fun playSong(index: Int, startMs: Long = 0) {
        if (index !in songs.indices) return
        val gen = ++playGen
        recovery.onNewPlay(System.currentTimeMillis())
        srcGen = -1
        srcUrls = emptyList()
        cur = index
        startAtMs = 0
        val song = songs[index]
        _error.value = null
        _quality.value = null
        _preview.value = false
        updateQueueFlows()
        if (song.pluginId == null) {
            // Local file: content:// documents need a real path — mpv's loadfile has no
            // content:// support (ExoPlayer's ContentDataSource used to provide it).
            // Load failure is deterministic, so no retry here; mid-playback errors still
            // arrive as EndFile(ERROR) → onPlayError.
            val path = resolveLocalPath(song.uri)
            if (path == null) {
                loaded = false
                _error.value = "无法播放 ${song.title}：本地路径无法解析"
                sync()
            } else if (!isReadable(path)) {
                // Scoped storage: stat can pass while open() is denied — mpv's loadfile
                // reads the path directly, so playback needs a file-access grant.
                loaded = false
                _error.value = "无法播放 ${song.title}：文件不可读，请在 设置 → 音乐库 授予文件访问"
                sync()
            } else if (engine.load(path, startMs)) {
                loaded = true
                engine.play()
            } else {
                loaded = false
                _error.value = "无法播放 ${song.title}：loadfile 失败"
                sync()
            }
        } else {
            engine.command("stop")
            loaded = false
            resolveAndLoad(song, if (PluginJson.isLive(song)) 0L else startMs, gen)
        }
        persist()
        sync()
    }

    /**
     * Local song URI → real filesystem path. Two resolutions for content://: the MediaStore
     * DATA column (works for media:// and externalstorage documents alike), then externalstorage
     * tree document IDs ("primary:" / "XXXX-XXXX:" volume prefixes). file:// and bare paths
     * pass through unchanged.
     */
    private fun resolveLocalPath(uri: String): String? {
        if (uri.startsWith("file://")) return Uri.parse(uri).path
        if (!uri.startsWith("content://")) return uri
        val parsed = Uri.parse(uri)
        val data = runCatching {
            appContext.contentResolver.query(parsed, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
            }
        }.getOrNull()
        if (data != null && File(data).isFile) return data
        val docId = runCatching { DocumentsContract.getDocumentId(parsed) }.getOrNull() ?: return null
        val sep = docId.indexOf(':')
        if (sep <= 0) return null
        val volume = docId.substring(0, sep)
        val base = if (volume.equals("primary", ignoreCase = true)) "/storage/emulated/0" else "/storage/$volume"
        return File(base, docId.substring(sep + 1)).takeIf { it.isFile }?.absolutePath
    }

    /** open() probe: stat can succeed while scoped storage denies the read — that is
     *  exactly what mpv's loadfile hits before a file-access grant is in place. */
    private fun isReadable(path: String): Boolean = runCatching { java.io.FileInputStream(path).use { } }.isSuccess

    private fun resolveAndLoad(song: Song, startMs: Long, gen: Int) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { container.plugins.resolve(song) } }
            if (gen != playGen) return@launch
            result.onSuccess { resolved ->
                if (gen != playGen) return@onSuccess
                _quality.value = resolved.quality
                _preview.value = resolved.preview
                // BackupDataSource port: primary URL first, up to 8 backups (desktop slice(0, 8)),
                // item-scoped headers. srcState mirrors desktop's for recovery + backup stepping.
                val urls = (listOf(resolved.url) + resolved.backupUrls.take(8))
                    .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
                srcGen = gen
                srcUrls = urls
                srcAttempt = 0
                srcHeaders = resolved.headers
                srcStartAt = startMs
                loadWithBackups(resolved.headers, urls, startMs, gen, 0, song)
            }.onFailure { e -> failPlay(song, gen, startMs, e.localizedMessage ?: "媒体解析失败") }
        }
    }

    private fun loadWithBackups(headers: Map<String, String>, urls: List<String>, startMs: Long, gen: Int, attempt: Int, song: Song) {
        if (urls.isEmpty()) { failPlay(song, gen, startMs, "插件没有返回有效的 http(s) 地址"); return }
        if (engine.load(urls[attempt], startMs, headers)) {
            srcAttempt = attempt
            loaded = true
            engine.play()
            sync()
        } else if (attempt + 1 < urls.size) loadWithBackups(headers, urls, startMs, gen, attempt + 1, song)
        else failPlay(song, gen, startMs, "loadfile 失败")
    }

    private fun failPlay(song: Song, gen: Int, startMs: Long, msg: String) {
        if (gen != playGen) return
        // Desktop failPlay (player.ts:153-158): error, errors++, loaded=false, skip check.
        loaded = false
        recovery.noteError()
        _error.value = "无法播放 ${song.title}：$msg"
        sync()
        skipAfterError(gen)
    }

    // --- engine events ------------------------------------------------------------------------------

    private fun onEngineState(state: EngineState) {
        _isPlaying.value = state.isPlaying
        sync()
    }

    private fun onEngineEvent(event: MpvEvent) {
        when (event) {
            is MpvEvent.EndFile -> when (event.reason) {
                // Desktop onMpv (player.ts:74-85): recovery gets first shot on eof/error.
                MpvEndFileReason.EOF, MpvEndFileReason.ERROR -> if (!tryRecover(event.reason)) {
                    if (event.reason == MpvEndFileReason.EOF) onEnded() else onPlayError(event.error)
                }
                else -> Unit // STOP/QUIT/REDIRECT: our own loadfile/stop
            }
            // PlaybackRestart is deliberately ignored: mpv fires it on every file load and
            // after every seek (a start signal, not a recovery signal). Re-resolving there
            // looped loadfile → playback-restart → loadfile forever for plugin songs.
            // Recovery lives in the EndFile path above (tryRecover/onPlayError).
            else -> Unit
        }
    }

    private fun onEnded() {
        recovery.noteEnded() // desktop player.ts:202
        if (repeatMode == RepeatMode.ONE) { playSong(cur, 0); return }
        val pos = playOrder.indexOf(cur)
        if (pos >= 0 && pos + 1 < playOrder.size) { playSongAtOrder(pos + 1, 0); return }
        if (repeatMode == RepeatMode.ALL || shuffleOn) {
            if (shuffleOn && songs.size > 1) playOrder = playOrder.shuffled()
            playSongAtOrder(0, 0)
            return
        }
        // seq: queue finished
        _position.value = 0
        persist()
        sync()
    }

    private fun playSongAtOrder(pos: Int, startMs: Long) {
        playOrder.getOrNull(pos)?.let { playSong(it, startMs) }
    }

    private fun onPlayError(msg: String?) {
        val song = currentSong() ?: return
        val gen = playGen
        // tryRecover already ran (live restarts + the in-place retry); what is left:
        val lastTried = srcUrls.isNotEmpty() && srcAttempt >= srcUrls.size - 1
        if (song.pluginId != null && srcGen == gen && srcUrls.isNotEmpty() && loaded && !lastTried) {
            // Desktop tryBackup (player.ts:146-152): mid-play error with backups remaining.
            loadWithBackups(srcHeaders, srcUrls, srcStartAt, gen, srcAttempt + 1, song)
            return
        }
        recovery.noteError()
        _error.value = "无法播放 ${song.title}：${msg ?: "error"}"
        sync()
        skipAfterError(gen)
    }

    /**
     * Desktop tryRecover (player.ts:92-116): online songs only, same generation, loaded.
     * Live streams restart with 1/2/4/8/16 s backoff (full re-resolve, startAt 0, max 5,
     * counter reset after 30 s); non-live songs retry once in place from the current
     * position after the last backup URL also failed.
     */
    private fun tryRecover(reason: Int): Boolean {
        val song = currentSong() ?: return false
        if (song.pluginId == null) return false // desktop isOnline(t) guard
        if (srcGen != playGen || srcUrls.isEmpty() || !loaded) return false // desktop srcState guard
        if (PluginJson.isLive(song)) {
            when (val decision = recovery.liveRecover(System.currentTimeMillis())) {
                is LiveDecision.Retry -> {
                    val g = playGen
                    scope.launch {
                        delay(decision.delayMs)
                        if (g != playGen) return@launch
                        recovery.markRetryExecuted(System.currentTimeMillis())
                        resolveAndLoad(song, 0, g) // live: always restart at 0
                    }
                }
                LiveDecision.GiveUp -> {
                    _error.value = "直播中断，重试失败：${song.title}"
                    loaded = false
                    sync()
                }
            }
            return true
        }
        if (reason == MpvEndFileReason.ERROR &&
            recovery.canRetryInPlace(playGen, srcAttempt >= srcUrls.size - 1, _position.value)
        ) {
            resolveAndLoad(song, _position.value, playGen)
            return true
        }
        return false
    }

    /** Desktop skipAfterError (player.ts:117-121): 300 ms, generation-checked against track changes. */
    private fun skipAfterError(gen: Int) {
        if (!recovery.shouldSkip(cur, songs.size)) return
        scope.launch {
            delay(300)
            if (gen != playGen) return@launch
            next()
        }
    }

    // --- ops (UI contract) ----------------------------------------------------------------------------

    fun togglePlay() {
        ensureStarted()
        startEngine()
        when {
            cur < 0 && songs.isNotEmpty() -> playSong(0, 0)
            !engineReady || engine.state.value == EngineState.Idle -> playSong(cur.coerceAtLeast(0), startAtMs)
            _isPlaying.value -> pause()
            else -> resume()
        }
    }

    /** Session/notification play: re-resolve plugin songs (discard a URL resolved during a long pause). */
    fun resume() {
        ensureStarted()
        startEngine()
        val song = currentSong()
        when {
            song == null && songs.isNotEmpty() -> playSong(cur.coerceAtLeast(0), startAtMs)
            song == null -> Unit
            song.pluginId != null -> resolveAndLoad(song, if (PluginJson.isLive(song)) 0L else _position.value, ++playGen)
            engine.state.value == EngineState.Idle -> playSong(cur, startAtMs)
            else -> engine.play()
        }
        sync()
    }

    fun pause() {
        engine.pause()
        sync()
    }

    fun next() {
        if (playOrder.isEmpty()) return
        val pos = playOrder.indexOf(cur)
        if (pos >= 0 && pos + 1 < playOrder.size) { playSongAtOrder(pos + 1, 0); return }
        if (repeatMode != RepeatMode.OFF || shuffleOn) {
            if (shuffleOn && songs.size > 1) playOrder = playOrder.shuffled()
            playSongAtOrder(0, 0)
        }
    }

    fun previous() {
        if (playOrder.isEmpty()) return
        val song = currentSong()
        if (song != null && !PluginJson.isLive(song) && _position.value > 3_000) return seek(0)
        val pos = playOrder.indexOf(cur)
        val target = when {
            pos > 0 -> pos - 1
            repeatMode != RepeatMode.OFF || shuffleOn -> playOrder.lastIndex
            else -> 0
        }
        if (target >= 0) playSongAtOrder(target, 0)
    }

    fun seek(positionMs: Long) {
        val song = currentSong() ?: return
        if (PluginJson.isLive(song)) return // live streams have no timeline
        val ms = positionMs.coerceAtLeast(0)
        if (!engineReady || engine.state.value == EngineState.Idle) {
            startAtMs = ms
            _position.value = ms
            return
        }
        engine.seekMs(ms)
    }

    /** jumpTo: start the queue entry [index] (desktop playIndex). */
    fun select(index: Int) {
        if (index !in songs.indices) return
        ensureStarted()
        startEngine()
        playSong(index, 0)
    }

    fun enqueue(song: Song, next: Boolean = false) {
        ensureStarted()
        val insertAt = if (next && songs.isNotEmpty()) (cur + 1).coerceAtMost(songs.size) else songs.size
        songs = songs.toMutableList().apply { add(insertAt, song) }
        val newOrder = playOrder.map { if (it >= insertAt) it + 1 else it }.toMutableList()
        if (next && songs.isNotEmpty()) {
            val after = newOrder.indexOf(cur) + 1
            newOrder.add(after.coerceIn(0, newOrder.size), insertAt)
        } else {
            newOrder.add(insertAt)
        }
        playOrder = newOrder
        if (cur < 0) cur = 0
        updateQueueFlows()
        persist()
        sync()
    }

    fun changeQuality(song: Song, qualityId: String) {
        if (PluginJson.isLive(song)) { _error.value = "直播不支持音质选择"; return }
        val updated = PluginJson.withQuality(song, qualityId)
        val index = songs.indexOfFirst { it.id == song.id }
        if (index < 0) { play(listOf(updated)); return }
        songs = songs.toMutableList().apply { set(index, updated) }
        if (index == cur) {
            ensureStarted()
            startEngine()
            _quality.value = null
            playSong(cur, if (PluginJson.isLive(updated)) 0L else _position.value)
            return
        }
        updateQueueFlows()
        persist()
        sync()
    }

    fun remove(index: Int) {
        if (index !in songs.indices) return
        val wasCurrent = index == cur
        songs = songs.toMutableList().apply { removeAt(index) }
        playOrder = playOrder.filter { it != index }.map { if (it > index) it - 1 else it }
        if (index < cur) cur--
        else if (wasCurrent && cur >= songs.size) cur = songs.size - 1
        if (songs.isEmpty()) {
            cur = -1
            sourceLabel = null
            replaced = null
            _source.value = null
            if (engineReady) engine.stop()
            loaded = false
        } else if (wasCurrent && engineReady && engine.state.value != EngineState.Idle) {
            playSong(cur, 0) // replay whatever shifted into the current slot
            return
        }
        updateQueueFlows()
        persist()
        sync()
    }

    /** Updates the local mirror immediately so drag-to-reorder doesn't flicker while the controller round-trips. */
    fun move(from: Int, to: Int) {
        if (from == to || from !in songs.indices || to !in songs.indices) return
        songs = songs.toMutableList().apply { add(to, removeAt(from)) }
        // No shuffle ⇒ order is always the identity (rows follow list order); shuffle keeps the
        // playback sequence stable while rows move (move is disabled in the shuffle UI anyway).
        playOrder = if (shuffleOn) playOrder.map { o ->
            when {
                o == from -> to
                o > from -> o - 1 + if (o - 1 >= to) 1 else 0
                else -> o + if (o >= to) 1 else 0
            }
        } else songs.indices.toList()
        cur = when {
            cur == from -> to
            cur > from -> cur - 1 + if (cur - 1 >= to) 1 else 0
            cur >= 0 -> cur + if (cur >= to) 1 else 0
            else -> cur
        }
        replaced = null
        updateQueueFlows()
        persist()
        sync()
    }

    fun clear() {
        if (engineReady) engine.stop()
        loaded = false
        songs = emptyList()
        playOrder = emptyList()
        cur = -1
        sourceLabel = null
        startAtMs = 0
        replaced = null
        _source.value = null
        _quality.value = null
        _preview.value = false
        updateQueueFlows()
        persist()
        sync()
    }

    fun toggleShuffle() {
        shuffleOn = !shuffleOn
        playOrder = if (shuffleOn) {
            if (cur in songs.indices) shuffleKeep(songs.indices.toList(), cur) else songs.indices.toList().shuffled()
        } else songs.indices.toList()
        _shuffle.value = shuffleOn
        _order.value = playOrder
        persist()
        sync()
    }

    fun cycleRepeat() {
        repeatMode = (repeatMode + 1) % 3
        _repeat.value = repeatMode
        persist()
        sync()
    }

    fun clearError() { _error.value = null }

    /** Called by PlaybackService.onTaskRemoved/onDestroy (wait = lifecycle flush). */
    fun saveQueue(wait: Boolean = false) = persist(wait)

    fun release() {
        scope.cancel()
        runCatching { appContext.unbindService(binderConnection) }
        if (engineReady) engine.destroy()
        service = null
    }

    // --- helpers ------------------------------------------------------------------------------------

    private fun shuffleKeep(indices: List<Int>, selected: Int): List<Int> =
        listOf(selected) + indices.filter { it != selected }.shuffled()

    private fun sync() { service?.syncSession() }

    private fun persist(wait: Boolean = false) {
        val song = currentSong()
        val position = if (song != null && PluginJson.isLive(song)) 0L else _position.value
        container.queueStore.save(QueueSnapshot(songs, cur.coerceAtLeast(0), position, shuffleOn, playOrder, repeatMode), wait)
    }
}