package com.mmplayer.android.lyrics

/** Search input for lyric plugins, derived from a possibly messy title/artist. */
data class LyricQuery(val title: String, val artist: String)

/**
 * Turns names such as "周传雄 《黄昏》 完整版", "【无损】周传雄-黄昏" or B站 video titles (whose "artist" is the
 * uploader) into a clean song title + artist before searching lyrics.
 *
 * Promo/quality words are dropped; version words (Live, 伴奏, Remix, 翻唱, …版) are kept so the matcher can still
 * tell recordings apart.
 */
object TitleCleaner {
    private const val UNKNOWN = "未知歌手"
    private val latinNoise = "mv|hq|sq|hi-?res|flac|ape|320k|4k|1080p|lyrics?|official(?: music)? video|official audio|audio"
    private val noise = Regex(
        "(?i)超高音质|高音质|高品质|无损音质|无损|完整版|官方正式版|官方版|官方|正式版|动态歌词版?|歌词版|带歌词|字幕版|高清|超清|" +
            "(?<![a-z0-9])(?:$latinNoise)(?![a-z0-9])",
    )
    private val version = Regex("(?i)live|现场|伴奏|纯音乐|instrumental|karaoke|remix|翻唱|cover|acoustic|demo|(?<![a-z])dj(?![a-z])|版$")
    private val bracket = Regex("[(（\\[【]([^()（）\\[\\]【】]*)[)）\\]】]")
    private val bookTitle = Regex("[《「『]([^》」』]+)[》」』]")
    private val separator = Regex("\\s+[-—–－|｜]\\s+|\\s*[—–－｜|：]\\s*|(?<=\\p{IsHan})-(?=\\p{IsHan})")
    private val by = Regex("(?i)\\s+by\\s+")
    private val edge = Regex("^[\\s\\-—–－_·|｜:：,，.。、~～/]+|[\\s\\-—–－_·|｜:：,，.。、~～/]+$")

    fun clean(title: String, artist: String): LyricQuery {
        val raw = title.trim()
        val known = artist.trim().takeUnless { it.isEmpty() || it == UNKNOWN }
        var text = bracket.replace(raw) { m ->
            val inner = noise.replace(m.groupValues[1], "").trim()
            val square = m.value.first() == '[' || m.value.first() == '【'
            when {
                inner.isEmpty() -> " "
                square && !version.containsMatchIn(inner) -> " " // 【热门推荐】-style promo
                else -> m.value
            }
        }
        text = noise.replace(text, " ")
        var songTitle = text
        var inferred: String? = null
        val book = bookTitle.find(text)
        if (book != null && book.groupValues[1].isNotBlank()) {
            songTitle = book.groupValues[1]
            inferred = text.removeRange(book.range)
        } else {
            val parts = separator.split(text, 2).map { tidy(it) }
            val byParts = by.split(text, 2).map { tidy(it) }
            when {
                parts.size == 2 && parts.all { it.isNotEmpty() } -> when {
                    known != null && parts[1].contains(known, ignoreCase = true) -> { songTitle = parts[0]; inferred = parts[1] }
                    known != null && parts[0].contains(known, ignoreCase = true) -> { songTitle = parts[1]; inferred = parts[0] }
                    known == null -> { songTitle = parts[1]; inferred = parts[0] } // filename convention: 歌手 - 歌名
                }
                byParts.size == 2 && byParts.all { it.isNotEmpty() } -> { songTitle = byParts[0]; inferred = byParts[1] }
            }
        }
        val cleanTitle = tidy(songTitle).ifEmpty { tidy(text) }.ifEmpty { raw }
        val guess = inferred?.let(::tidy)?.takeIf { it.isNotEmpty() && it != cleanTitle }
        // An inferred artist beats a "known" one that isn't part of the title (e.g. a B站 uploader name).
        val finalArtist = if (guess != null && (known == null || !raw.contains(known, ignoreCase = true))) guess else known ?: guess ?: ""
        return LyricQuery(cleanTitle, finalArtist)
    }

    private fun tidy(value: String) = edge.replace(value.replace(Regex("\\s+"), " "), "").trim()
}
