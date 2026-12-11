package com.mmplayer.android.player

import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Event model exposed by MpvPlayer (docs/JNI_CONTRACT.md). One instance per event JSON
 * line produced by the bridge's mpv_wait_event loop.
 */
sealed interface MpvEvent {
    data class PropertyChange(val name: String, val value: JsonElement) : MpvEvent
    data class EndFile(val reason: Int, val error: String?) : MpvEvent
    data object FileLoaded : MpvEvent
    data object StartFile : MpvEvent
    data object Idle : MpvEvent
    data object Shutdown : MpvEvent
    /**
     * Fires on every file load and after every seek (mpv reset_playback_state) — a
     * start signal, not a failure/recovery signal. Desktop player.ts has no handler.
     * Do NOT re-resolve here: a P0 bug did exactly that for plugin songs and looped
     * loadfile → playback-restart → loadfile forever (continuous crackle + duration
     * flicker). Recovery lives in the EndFile path (tryRecover/onPlayError).
     */
    data class PlaybackRestart(val reason: Int) : MpvEvent
    data object Seek : MpvEvent
    data class Log(val prefix: String, val level: String, val text: String) : MpvEvent
}

/**
 * mpv_event_end_file.reason values, raw data1 passthrough (matches mpv/client.h that the
 * bridge compiles against).
 */
object MpvEndFileReason {
    const val EOF = 0
    const val STOP = 2
    const val QUIT = 3
    const val ERROR = 4
    const val REDIRECT = 5
}

/** Parses one event JSON line from nativeWaitEvent. Unknown/malformed → null. */
fun parseMpvEvent(json: String): MpvEvent? {
    val obj = runCatching { JsonParser.parseString(json) }.getOrNull() as? JsonObject ?: return null
    return when (obj.get("event")?.asString) {
        "property-change" -> {
            val name = obj.get("name")?.asString ?: return null
            MpvEvent.PropertyChange(name, obj.get("value") ?: JsonNull.INSTANCE)
        }
        "end-file" -> MpvEvent.EndFile(
            reason = obj.get("reason")?.asInt ?: -1,
            error = obj.get("error")?.takeIf { !it.isJsonNull }?.asString,
        )
        "playback-restart" -> MpvEvent.PlaybackRestart(obj.get("reason")?.asInt ?: 0)
        "log" -> MpvEvent.Log(
            prefix = obj.get("prefix")?.asString.orEmpty(),
            level = obj.get("level")?.asString.orEmpty(),
            text = obj.get("text")?.asString.orEmpty(),
        )
        "file-loaded" -> MpvEvent.FileLoaded
        "start-file" -> MpvEvent.StartFile
        "idle" -> MpvEvent.Idle
        "shutdown" -> MpvEvent.Shutdown
        "seek" -> MpvEvent.Seek
        else -> null
    }
}