package com.mmplayer.android.player

import com.mmplayer.android.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

class StreamRepository {
    suspend fun open(input: String): List<Song> = withContext(Dispatchers.IO) {
        val url = input.trim()
        val parsed = URI(url)
        require(parsed.scheme?.lowercase() in setOf("http", "https") && !parsed.host.isNullOrBlank()) { "请输入有效的 HTTP/HTTPS 地址" }
        val path = parsed.path.orEmpty().lowercase()
        val entries = if (path.endsWith(".m3u") || path.endsWith(".m3u8")) {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 12_000
            connection.readTimeout = 12_000
            try {
                require(connection.responseCode in 200..299) { "网络请求失败：${connection.responseCode}" }
                val bytes = connection.inputStream.use { stream ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (output.size() <= 2 * 1024 * 1024) {
                        val count = stream.read(buffer, 0, minOf(buffer.size, 2 * 1024 * 1024 + 1 - output.size()))
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
                require(bytes.size <= 2 * 1024 * 1024) { "播放列表超过 2 MB" }
                val text = bytes.toString(Charsets.UTF_8)
                // HLS segment manifests must be handled by ExoPlayer, not expanded into songs.
                if (text.contains("#EXT-X-")) listOf(StreamEntry(url, "HLS 网络流"))
                else M3uParser.parse(text, connection.url.toString()).also { require(it.isNotEmpty()) { "播放列表中没有可播放的 HTTP 地址" } }
            } finally { connection.disconnect() }
        } else listOf(StreamEntry(url, parsed.path?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "网络流"))
        entries.map { Song(id = it.url, uri = it.url, title = it.title, artist = "网络流", durationMs = (it.durationSeconds * 1000).coerceAtLeast(0), isOnline = true) }
    }
}
