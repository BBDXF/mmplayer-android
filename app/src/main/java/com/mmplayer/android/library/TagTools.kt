package com.mmplayer.android.library

object TagTools {
    fun repairMojibake(text: String): String {
        if (text.isEmpty() || text.any { it.code > 255 } || text.none { it.code in 128..255 }) return text
        val repaired = text.toByteArray(Charsets.ISO_8859_1).toString(charset("GBK"))
        return if ('\uFFFD' in repaired) text else repaired
    }

    fun filenameTags(fileName: String): Pair<String, String> {
        val base = fileName.substringBeforeLast('.', fileName)
        val parts = base.split(" - ", limit = 2)
        return if (parts.size == 2 && parts.all { it.isNotBlank() }) {
            parts[0].trim() to parts[1].trim()
        } else "未知歌手" to base
    }

    fun splitArtists(artist: String): List<String> = artist
        .split(Regex("\\s*(?:/|、|&|;|feat\\.)\\s*", RegexOption.IGNORE_CASE))
        .map(String::trim).filter(String::isNotEmpty).distinct().ifEmpty { listOf("未知歌手") }
}
