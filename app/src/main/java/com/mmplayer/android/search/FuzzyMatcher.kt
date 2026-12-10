package com.mmplayer.android.search

data class FuzzyMatch(val score: Int, val positions: List<Int>)

/** fzf-v1 style greedy subsequence: forward match, backward contraction, then bonuses. */
object FuzzyMatcher {
    fun match(query: String, text: String): FuzzyMatch? {
        val terms = query.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        if (terms.isEmpty()) return FuzzyMatch(0, emptyList())
        var score = 0
        val positions = sortedSetOf<Int>()
        for (term in terms) {
            val result = matchTerm(term, text) ?: return null
            score += result.score
            positions.addAll(result.positions)
        }
        return FuzzyMatch(score, positions.toList())
    }

    private fun matchTerm(term: String, text: String): FuzzyMatch? {
        val sensitive = term.any(Char::isUpperCase)
        fun same(a: Char, b: Char) = if (sensitive) a == b else a.lowercaseChar() == b.lowercaseChar()
        var at = 0
        var end = -1
        for (i in text.indices) {
            if (same(term[at], text[i])) {
                at++
                if (at == term.length) { end = i; break }
            }
        }
        if (end < 0) return null
        val matched = IntArray(term.length)
        at = term.lastIndex
        for (i in end downTo 0) {
            if (same(term[at], text[i])) {
                matched[at--] = i
                if (at < 0) break
            }
        }
        var score = 0
        var previous = -1
        var runBonus = 0
        for ((index, pos) in matched.withIndex()) {
            val boundary = when {
                pos == 0 || !text[pos - 1].isLetterOrDigit() -> 8
                text[pos - 1].isLowerCase() && text[pos].isUpperCase() -> 7
                text[pos - 1].isLetter() && text[pos].isDigit() -> 7
                else -> 0
            }
            val consecutive = previous >= 0 && pos == previous + 1
            if (!consecutive) runBonus = boundary else runBonus = maxOf(runBonus, boundary, 4)
            score += 16 + (if (consecutive) maxOf(boundary, runBonus) else boundary) * (if (index == 0) 2 else 1)
            if (previous >= 0 && !consecutive) score -= 3 + (pos - previous - 2)
            previous = pos
        }
        // Prefer an earlier equally good match; trailing text does not break subsequences.
        score -= matched.first().coerceAtMost(20)
        return FuzzyMatch(score, matched.toList())
    }
}
