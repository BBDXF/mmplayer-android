package com.mmplayer.android.search

import java.text.Normalizer
import java.util.IdentityHashMap
import kotlin.math.abs

/**
 * Search matcher (UI-free), port of the desktop mmplayer/app/search.ts.
 *
 * Every whitespace-separated term must match (AND) in some field. Tiers (lower = better):
 *  0 prefix / 1 substring of the text; 2 full pinyin aligned to syllables (last may be a prefix, >=2 letters);
 *  3 initials (>=2 letters, contiguous, aligned to a character / word start); 4 mixed CJK + pinyin/initials aligned to characters;
 *  5 fuzzy (Latin text only, >=5 chars, one edit against a word). Pinyin is never fuzzy-matched.
 * Keys are built lazily and cached.
 */
data class SearchScore<T>(val item: T, val score: Double)

class SearchRanker {
    /** frequent second readings (matching either reading is accepted in the mixed walk) */
    private val altReadings: Map<String, String> = mapOf(
        "曾" to "zeng", "重" to "zhong", "长" to "zhang", "乐" to "yue", "行" to "hang",
        "单" to "dan", "都" to "dou", "调" to "tiao", "朝" to "chao", "还" to "huan",
        "的" to "di", "和" to "he", "干" to "gan", "传" to "zhuan", "区" to "ou",
        "解" to "xie", "查" to "zha", "仇" to "qiu", "种" to "zhong", "参" to "can",
        "藏" to "zang", "发" to "fa", "华" to "hua"
    )

    private val keys = HashMap<String, Key>()
    private val itemKeys = IdentityHashMap<Any, List<Key>>()

    private inner class Key(val raw: String) {
        val text: String = fold(raw)
        val cjk: Boolean = CJK.containsMatchIn(text)
        var built = false
            private set
        val chars = ArrayList<String>() // one unit per code point
        val syl = ArrayList<String>() // toneless syllable of CJK chars, "" otherwise
        val alt = ArrayList<String>() // frequent second reading, "" otherwise
        var ini: String = "" // initial of every CJK char + first letter of every Latin/digit word
            private set
        val words = ArrayList<String>() // Latin words (for fuzzy)

        fun build() {
            built = true
            var wordStart = true
            var w = StringBuilder()
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                i += if (cp > 0xFFFF) 2 else 1
                val ch = if (cp <= 0xFFFF) cp.toChar().toString() else String(Character.toChars(cp))
                val s = syllable(cp)
                chars.add(ch)
                syl.add(s)
                alt.add(if (s.isNotEmpty()) altReadings[ch] ?: "" else "")
                if (s.isNotEmpty()) {
                    iniBuilder.append(s[0])
                    wordStart = true
                    if (w.isNotEmpty()) { words.add(w.toString()); w = StringBuilder() }
                } else {
                    val alnum = ch.length == 1 && ch[0] in 'a'..'z' || ch.length == 1 && ch[0] in '0'..'9'
                    if (alnum) {
                        if (wordStart) iniBuilder.append(ch)
                        w.append(ch)
                    } else if (w.isNotEmpty()) {
                        words.add(w.toString()); w = StringBuilder()
                    }
                    wordStart = !alnum
                }
            }
            if (w.isNotEmpty()) words.add(w.toString())
            ini = iniBuilder.toString()
        }

        private val iniBuilder = StringBuilder()
    }

    private fun keyOf(raw: String): Key {
        keys[raw]?.let { return it }
        val k = Key(raw)
        if (keys.size > 200_000) keys.clear()
        keys[raw] = k
        return k
    }

    private fun fieldKeysOf(it: Any, fields: () -> List<String>): List<Key> {
        itemKeys[it]?.let { return it }
        val ks = fields().map(::keyOf)
        if (itemKeys.size > 200_000) itemKeys.clear()
        itemKeys[it] = ks
        return ks
    }

    /**
     * items matching every term of q, relevance-ordered (stable, lowest score first).
     * Empty q returns items untouched.
     */
    fun <T> rankScored(q: String, items: List<T>, fields: (T) -> List<String>): List<SearchScore<T>> {
        val terms = fold(q).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (terms.isEmpty()) return items.map { SearchScore(it, 0.0) }
        // [mixed CJK+Latin, pure Latin]
        val info = terms.map { t -> Pair(CJK.containsMatchIn(t) && LATIN_TERM.containsMatchIn(t), LATIN_TERM.matches(t)) }
        val hits = ArrayList<T>()
        val scores = ArrayList<Double>()
        for (it in items) {
            val ks = fieldKeysOf(it as Any) { fields(it) }
            var total = 0.0
            var missed = false
            for (x in terms.indices) {
                var best = Double.POSITIVE_INFINITY
                for (f in ks.indices) {
                    val s = termScore(ks[f], terms[x], info[x].first, info[x].second)
                    if (s >= 0 && s + FIELD_PENALTY[minOf(f, 3)] < best) best = s + FIELD_PENALTY[minOf(f, 3)]
                }
                if (best == Double.POSITIVE_INFINITY) { missed = true; break }
                total += best
            }
            if (!missed) { hits.add(it); scores.add(total) }
        }
        val idx = hits.indices.sortedWith(compareBy({ scores[it] }, { it }))
        return idx.map { SearchScore(hits[it], scores[it]) }
    }

    /** relevance of one term in one string: 0 prefix, 1 substring, 2 pinyin, 3 initials, 4 mixed, 5 fuzzy; -1 none */
    private fun termScore(k: Key, t: String, tCjk: Boolean, latin: Boolean): Int {
        val i = k.text.indexOf(t)
        if (i == 0) return 0
        if (i > 0) return 1
        if (!k.built) k.build()
        if (k.cjk) {
            if (latin && t.length >= 2) {
                val b = intArrayOf(0)
                for (a in k.chars.indices) {
                    val s = k.syl[a]
                    val alt = k.alt[a]
                    if (s.isNotEmpty() && (s[0] == t[0] || (alt.isNotEmpty() && alt[0] == t[0])) && walk(k, a, t, 0, false, b)) return 2
                }
                if (k.ini.contains(t)) return 3 // initials of the characters
            }
            if (tCjk) {
                val b = intArrayOf(0)
                for (a in k.chars.indices) {
                    if (k.syl[a].isNotEmpty() && walk(k, a, t, 0, true, b)) return 4
                }
            }
            return -1
        }
        if (latin && t.length >= 2 && k.ini.contains(t)) return 3
        if (latin && t.length >= 5) {
            for (w in k.words) {
                if (near(t, w) || (w.length > t.length && near(t, w.substring(0, t.length)))) return 5
            }
        }
        return -1
    }

    /** matches term (from offset j) against units from i; pinyin: units match as a whole syllable (last may be a prefix), mixed: also own char / initial */
    private fun walk(k: Key, i: Int, t: String, j: Int, mixed: Boolean, b: IntArray): Boolean {
        if (j >= t.length) return true
        if (i >= k.chars.size || ++b[0] > 4000) return false
        val c = k.chars[i]
        val s = k.syl[i]
        if (s.isEmpty()) return t.startsWith(c, j) && walk(k, i + 1, t, j + c.length, mixed, b)
        if (mixed && t.startsWith(c, j) && walk(k, i + 1, t, j + c.length, mixed, b)) return true
        for (v in arrayOf(s, k.alt[i])) {
            if (v.isEmpty()) continue
            if (t.startsWith(v, j) && walk(k, i + 1, t, j + v.length, mixed, b)) return true
            if (t.length - j < v.length && v.startsWith(t.substring(j))) return true // syllable prefix, last part of the term
            if (mixed && t[j] == v[0] && walk(k, i + 1, t, j + 1, mixed, b)) return true
        }
        return false
    }

    /** Levenshtein distance <= 1 */
    private fun near(a: String, b: String): Boolean {
        if (abs(a.length - b.length) > 1) return false
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        if (i == a.length || i == b.length) return true
        val x = a.substring(i + 1)
        val y = b.substring(i + 1)
        return x == y || a.substring(i) == y || x == b.substring(i)
    }

    companion object {
        private val ASCII = Regex("^[\u0000-\u007f]*$")
        private val CJK = Regex("[\u3400-\u9fff]")
        private val LATIN_TERM = Regex("[a-z0-9]+")
        private val FIELD_PENALTY = doubleArrayOf(0.0, 0.1, 0.2, 0.3)

        internal fun fold(s: String): String =
            if (ASCII.matches(s)) s.lowercase() else Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase()

        private fun syllable(cp: Int): String {
            if (cp < PinyinData.PY_LO || cp >= PinyinData.PY_LO + PinyinData.PY_DATA.length) return ""
            val idx = PinyinData.PY_DATA[cp - PinyinData.PY_LO].code - 0x101
            return if (idx in PinyinData.PY_SYL.indices) PinyinData.PY_SYL[idx] else ""
        }
    }
}