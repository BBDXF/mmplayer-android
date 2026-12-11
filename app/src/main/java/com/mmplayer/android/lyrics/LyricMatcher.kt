package com.mmplayer.android.lyrics

/** One search hit returned by a lyrics plugin's `searchLyrics`. */
data class LyricCandidate(val pluginId: String, val id: String, val title: String, val artist: String, val album: String = "", val durationMs: Long = 0)

/** What we're looking lyrics up for: cleaned title/artist plus the original title for containment checks. */
data class LyricTarget(val title: String, val artist: String, val rawTitle: String, val durationMs: Long) {
    companion object {
        fun of(title: String, artist: String, durationMs: Long): LyricTarget {
            val clean = TitleCleaner.clean(title, artist)
            return LyricTarget(clean.title, clean.artist, title, durationMs)
        }
    }
}

data class ScoredCandidate(val candidate: LyricCandidate, val score: Double)

/**
 * Host-side lyric matching: plugins only return raw candidates, every source is scored with the same rules,
 * and the best one across all plugins wins (plugin priority only breaks near-ties).
 */
object LyricMatcher {
    const val THRESHOLD = 0.72
    /** Scores this close are treated as equal and ordered by plugin priority. */
    private const val TIE = 0.02
    private const val MAX_DURATION_DIFF_MS = 10_000L
    private const val UNKNOWN_ARTIST = "未知歌手"

    private val brackets = Regex("\\([^)]*\\)|\\[[^\\]]*]|（[^）]*）|【[^】]*】")
    private val punctuation = Regex("[\\s\\x21-\\x2f\\x3a-\\x40\\x5b-\\x60\\x7b-\\x7e，。！？；：、·…“”‘’《》〈〉「」『』—–]")
    private val bracketChars = Regex("[()\\[\\]（）【】\\s]")
    private val versionNoise = Regex("(?i)^(完整版|高音质|超高音质|高品质|无损|无损音质|官方版?|正式版|动态歌词版?|歌词版|带歌词|高清|mv|官方mv|hq|sq|hi-?res|lyrics?|officialvideo|officialaudio|audio)$")
    private val artistSeparator = Regex("\\s*(?:[,，、/;&；])\\s*|\\s+(?:feat\\.?|ft\\.?|and|x)\\s+|\\s{2,}", RegexOption.IGNORE_CASE)

    private data class Normalized(val text: String, val versions: List<String>)

    private fun normalize(value: String): Normalized {
        val versions = mutableListOf<String>()
        val text = brackets.replace(value.lowercase()) { m ->
            val v = bracketChars.replace(m.value, "")
            if (v.isNotEmpty() && !versionNoise.matches(v)) versions += v
            ""
        }
        return Normalized(punctuation.replace(text, ""), versions)
    }

    private fun artists(value: String): List<String> = value.split(artistSeparator)
        .map { normalize(it).text }.filter { it.isNotEmpty() && it != UNKNOWN_ARTIST }

    /** 1 − normalized Levenshtein distance (first 220 chars). */
    fun similarity(a0: String, b0: String): Double {
        if (a0 == b0) return if (a0.isEmpty()) 0.0 else 1.0
        if (a0.isEmpty() || b0.isEmpty()) return 0.0
        val a = a0.take(220); val b = b0.take(220)
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1); current[0] = i
            for (j in 1..b.length) current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            previous = current
        }
        return 1.0 - previous[b.length].toDouble() / maxOf(a.length, b.length)
    }

    /** Score in roughly [−0.2, 1]; −1 means rejected outright (duration mismatch). */
    fun score(target: LyricTarget, candidate: LyricCandidate): Double {
        val a = normalize(target.title); val b = normalize(candidate.title)
        val wanted = artists(target.artist); val found = artists(candidate.artist)
        var duration = 0.5
        if (target.durationMs > 0 && candidate.durationMs > 0) {
            val diff = kotlin.math.abs(target.durationMs - candidate.durationMs)
            if (diff > MAX_DURATION_DIFF_MS) return -1.0
            duration = 1.0 - diff.toDouble() / MAX_DURATION_DIFF_MS
        }
        val overlap = if (wanted.isEmpty() || found.isEmpty()) 0.5 else wanted.count { it in found }.toDouble() / maxOf(wanted.size, found.size)
        var result = 0.6 * similarity(a.text, b.text) + 0.3 * overlap + 0.1 * duration
        // Messy original titles ("周传雄《黄昏》完整版", B站 names): candidate title AND artist both appear verbatim.
        val raw = normalize(target.rawTitle).text
        if (b.text.length >= 2 && raw.contains(b.text) && found.any { it.length >= 2 && raw.contains(it) }) result = maxOf(result, 0.9 + 0.1 * duration)
        // Version mismatch (Live vs studio, 伴奏, …) is penalized on every path, including containment.
        if (a.versions != b.versions) result -= 0.2
        return result
    }

    /**
     * All candidates scored and sorted best-first (deduplicated per plugin+id). [priority] = lyrics plugin order;
     * lower index wins near-ties. Candidates below [THRESHOLD] are kept (the manual picker shows them) — use [accepted].
     */
    fun rank(target: LyricTarget, candidates: List<LyricCandidate>, priority: List<String> = emptyList()): List<ScoredCandidate> {
        fun rankOf(id: String) = priority.indexOf(id).let { if (it < 0) Int.MAX_VALUE else it }
        val scored = candidates.distinctBy { it.pluginId to it.id }.map { ScoredCandidate(it, score(target, it)) }
        return scored.sortedWith { x, y ->
            if (kotlin.math.abs(x.score - y.score) > TIE) y.score.compareTo(x.score)
            else rankOf(x.candidate.pluginId).compareTo(rankOf(y.candidate.pluginId)).takeIf { it != 0 } ?: y.score.compareTo(x.score)
        }
    }

    fun accepted(ranked: List<ScoredCandidate>) = ranked.filter { it.score >= THRESHOLD }

    /** Search keywords, most specific first; the untouched original title is the last resort. */
    fun keywords(target: LyricTarget): List<String> {
        val list = LinkedHashSet<String>()
        fun add(q: String) { q.replace(Regex("\\s+"), " ").trim().takeIf { it.isNotEmpty() }?.let(list::add) }
        if (artists(target.artist).isNotEmpty()) add("${target.title} ${target.artist}")
        add(target.title)
        if (normalize(target.rawTitle).text != normalize(target.title).text) add(target.rawTitle)
        return list.toList()
    }
}
