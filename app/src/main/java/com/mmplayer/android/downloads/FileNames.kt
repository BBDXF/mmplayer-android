package com.mmplayer.android.downloads

object FileNames {
    fun sanitize(value: String): String {
        val cleaned = value.replace(Regex("[\\p{Cntrl}<>:\"/\\\\|?*]"), "_").replace(Regex("\\s+"), " ").trim().trimEnd('.', ' ')
        val limited = buildString {
            var bytes = 0
            var i = 0
            while (i < cleaned.length) {
                val codePoint = cleaned.codePointAt(i)
                val char = String(Character.toChars(codePoint))
                i += char.length
                val count = char.toByteArray(Charsets.UTF_8).size
                if (bytes + count > 100 || length + char.length > 90) break
                append(char); bytes += count
            }
        }.trimEnd('.', ' ').ifBlank { "未知" }
        return if (limited.uppercase() in setOf("CON", "PRN", "AUX", "NUL") || limited.matches(Regex("(?i)(COM|LPT)[1-9]"))) "_$limited" else limited
    }

    fun extension(contentType: String?, url: String): String {
        val type = contentType?.substringBefore(';')?.lowercase()
        val mapped = mapOf("audio/mpeg" to "mp3", "audio/mp3" to "mp3", "audio/flac" to "flac", "audio/x-flac" to "flac",
            "audio/mp4" to "m4a", "video/mp4" to "m4a", "application/mp4" to "m4a", "audio/aac" to "aac", "audio/aacp" to "aac", "audio/ogg" to "ogg", "application/ogg" to "ogg",
            "audio/opus" to "opus", "audio/wav" to "wav", "audio/x-wav" to "wav", "audio/ec-3" to "eac3", "audio/eac3" to "eac3")
        mapped[type]?.let { return it }
        val ext = runCatching { java.net.URI(url).path.substringAfterLast('.').lowercase() }.getOrNull()
        if (ext == "m4s") return "m4a"
        return ext?.takeIf { it in setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "ape", "eac3") } ?: "mp3"
    }
    fun name(artist: String, title: String, extension: String) = "${sanitize(artist)} - ${sanitize(title)}.$extension"
}
