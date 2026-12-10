package com.mmplayer.android.lyrics

data class LrcLine(val timeMs: Long, val text: String, val translation: String? = null)

object LrcParser {
    private val timestamp = Regex("\\[(\\d+):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val offset = Regex("\\[offset:([+-]?\\d+)]", RegexOption.IGNORE_CASE)
    fun parse(text: String): List<LrcLine> {
        val shift = offset.findAll(text).lastOrNull()?.groupValues?.get(1)?.toLongOrNull() ?: 0
        return text.lineSequence().flatMap { line ->
            val matches = timestamp.findAll(line).toList()
            val content = if (matches.isEmpty()) "" else line.substring(matches.last().range.last + 1).trim()
            matches.asSequence().mapNotNull { match ->
                val minutes = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val seconds = match.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                if (seconds >= 60) return@mapNotNull null
                val fraction = match.groupValues[3].padEnd(3, '0').toLongOrNull() ?: 0
                LrcLine((minutes * 60_000 + seconds * 1000 + fraction + shift).coerceAtLeast(0), content)
            }
        }.sortedBy { it.timeMs }.groupBy { it.timeMs }.map { (time, lines) ->
            val texts = lines.map { it.text }.distinct()
            val main = texts.firstOrNull() ?: ""
            val translation = texts.filter { it.isNotBlank() && it != main }.joinToString("\n").takeIf { it.isNotBlank() }
            LrcLine(time, main, translation)
        }
    }
    fun currentIndex(lines: List<LrcLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.size
        while (low < high) {
            val middle = (low + high) / 2
            if (lines[middle].timeMs <= positionMs) low = middle + 1 else high = middle
        }
        return low - 1
    }
}
