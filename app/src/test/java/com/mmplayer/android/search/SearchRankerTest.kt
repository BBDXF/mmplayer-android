package com.mmplayer.android.search

import org.junit.Assert.*
import org.junit.Test

class SearchRankerTest {
    private data class TestSong(val title: String, val artist: String, val album: String, val file: String)

    private val chou = TestSong("周杰伦", "周杰伦", "范特西", "jay_chou_qing_tian.mp3")
    private val qing = TestSong("晴天", "周杰伦", "范特西", "jay_chou_qing_tian.mp3")
    private val adele = TestSong("Hello", "Adele", "25", "hello.mp3")
    private val fields = { s: TestSong -> listOf(s.title, s.artist, s.album, s.file) }

    /** best score of the top-ranked item; fails when nothing matches */
    private fun score(q: String, vararg items: TestSong): Double =
        SearchRanker().rankScored(q, items.toList(), fields).first().score

    private fun matches(q: String, vararg items: TestSong): Boolean =
        SearchRanker().rankScored(q, items.toList(), fields).isNotEmpty()

    @Test fun prefixBeatsSubstringBeatsPinyin() {
        // 周杰: title prefix (tier 0) on 周杰伦 beats artist prefix (tier 0 + field penalty 0.1) on 晴天
        val ranked = SearchRanker().rankScored("周杰", listOf(chou, qing), fields)
        assertEquals(listOf(chou, qing), ranked.map { it.item })
        assertEquals(0.0, ranked[0].score, 1e-9)
        assertEquals(0.1, ranked[1].score, 1e-9)
        // 伦: substring (tier 1), not pinyin
        assertEquals(1.0, score("伦", chou), 1e-9)
        // zhoujielun: full pinyin (tier 2)
        assertEquals(2.0, score("zhoujielun", chou), 1e-9)
    }

    @Test fun fullPinyinTier2() {
        assertEquals(2.0, score("zhoujielun", chou), 1e-9)
        assertEquals(2.0, score("qingtian", qing), 1e-9)
        // syllable prefix allowed only for the last part of the term
        assertEquals(2.0, score("zhoujiel", chou), 1e-9)
    }

    @Test fun initialsTier3() {
        assertEquals(3.0, score("zjl", chou), 1e-9) // 周杰伦 initials
        // Latin text initials too: jay_chou_qing_tian -> jcqt, in the file field (penalty 0.3)
        assertEquals(3.3, score("jcq", chou), 1e-9)
    }

    @Test fun mixedCjkLatinTier4() {
        assertEquals(4.0, score("周杰lun", chou), 1e-9)
    }

    @Test fun altReadingAccepted() {
        val music = TestSong("音乐", "x", "y", "z.mp3") // 乐: le, alt yue
        assertEquals(2.0, score("yue", music), 1e-9)
        assertEquals(2.0, score("le", music), 1e-9)
        // no alt reading anywhere -> no match
        assertFalse(matches("yue", TestSong("歌", "a", "b", "c.mp3")))
    }

    @Test fun fieldPenaltyOrdersFields() {
        // same tier in title (field 0) and artist (field 1): field order breaks the tie
        val same = TestSong("周杰伦", "周杰伦", "", "")
        assertEquals(0.0, score("周杰", same), 1e-9) // title prefix wins
        val artistOnly = TestSong("", "周杰伦", "", "")
        assertEquals(0.1, score("周杰", artistOnly), 1e-9) // artist prefix = 0 + 0.1
    }

    @Test fun spaceTermsAreAnd() {
        val ranked = SearchRanker().rankScored("zhou qing", listOf(chou, qing, adele), fields)
        assertEquals(listOf(chou, qing), ranked.map { it.item })
        // 3.3 = zhou tier 2 in title (2.0) + qing substring in file (1 + 0.3)
        assertEquals(3.3, ranked[0].score, 1e-9)
        // one term misses -> nothing
        assertFalse(matches("zhou ye", chou, qing, adele))
    }

    @Test fun fuzzyTier5LatinOnly() {
        assertEquals(5.0, score("helloo", adele), 1e-9) // one deletion vs "hello"
        assertFalse(matches("helo", adele)) // <5 chars, never fuzzy
    }

    @Test fun emptyQueryReturnsAll() {
        val ranked = SearchRanker().rankScored("   ", listOf(chou, qing, adele), fields)
        assertEquals(listOf(chou, qing, adele), ranked.map { it.item })
        assertTrue(ranked.all { it.score == 0.0 })
    }

    @Test fun equalScoresKeepSourceOrder() {
        val x = TestSong("周杰伦", "a", "b", "x.mp3")
        val y = TestSong("周杰伦", "a", "b", "y.mp3")
        val ranked = SearchRanker().rankScored("zhou", listOf(x, y), fields)
        assertEquals(listOf(x, y), ranked.map { it.item })
        assertEquals(2.0, ranked[0].score, 1e-9)
        assertEquals(2.0, ranked[1].score, 1e-9)
    }

    @Test fun noMatch() {
        assertFalse(matches("zzzzz", chou, qing, adele))
    }
}