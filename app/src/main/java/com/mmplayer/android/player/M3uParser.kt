package com.mmplayer.android.player

import java.net.URI

data class StreamEntry(val url: String, val title: String, val durationSeconds: Long = -1)

object M3uParser {
    fun parse(text: String, baseUrl: String? = null): List<StreamEntry> {
        val entries = mutableListOf<StreamEntry>()
        var title: String? = null
        var duration = -1L
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    duration = line.substringAfter(':').substringBefore(',').toDoubleOrNull()?.toLong() ?: -1
                    title = line.substringAfter(',', "").takeIf { it.isNotBlank() }
                }
                line.isEmpty() || line.startsWith('#') -> Unit
                else -> {
                    val resolved = runCatching { baseUrl?.let { URI(it).resolve(line).toString() } ?: URI(line).toString() }.getOrNull()
                    if (resolved != null && (resolved.startsWith("https://", true) || resolved.startsWith("http://", true))) {
                        entries += StreamEntry(resolved, title ?: line.substringAfterLast('/').ifEmpty { "网络流" }, duration)
                    }
                    title = null
                    duration = -1
                }
            }
        }
        return entries
    }
}
