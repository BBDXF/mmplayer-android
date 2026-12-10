package com.mmplayer.android.lyrics

import org.junit.Assert.*
import org.junit.Test

class LyricMatcherTest {
    private fun c(title: String, artist: String, durationMs: Long = 60_000, plugin: String = "p", id: String = "$plugin:$title:$artist:$durationMs") =
        LyricCandidate(plugin, id, title, artist, durationMs = durationMs)

    @Test fun ranksExactArtistVersionAndDuration() {
        val target = LyricTarget("Song!", "甲 / 乙", "Song!", 60_000)
        val exact = LyricMatcher.score(target, c("song", "甲、乙"))
        assertTrue(exact > LyricMatcher.score(target, c("Song (Live)", "甲 & 乙")))
        assertTrue(exact > LyricMatcher.score(target, c("Song", "丙")))
        assertEquals(-1.0, LyricMatcher.score(target, c("Song", "甲/乙", 71_001)), 0.0)
    }

    @Test fun messyOriginalTitleMatchesByContainment() {
        // Uncleaned target, uploader as artist: only the containment rule can match.
        val raw = LyricTarget("周传雄 《黄昏》 完整版", "某UP主", "周传雄 《黄昏》 完整版", 345_000)
        assertTrue(LyricMatcher.score(raw, c("黄昏", "周传雄", 344_000)) >= 0.95)
        assertTrue(LyricMatcher.score(raw, c("黄昏", "某翻唱", 345_000)) < LyricMatcher.THRESHOLD)
        assertTrue(LyricMatcher.score(raw, c("昏", "周传雄", 345_000)) < LyricMatcher.THRESHOLD) // 1-char title never contained
        // Cleaned target from TitleCleaner: exact.
        val clean = LyricTarget.of("周传雄 《黄昏》 完整版", "某UP主", 345_000)
        assertEquals(LyricTarget("黄昏", "周传雄", "周传雄 《黄昏》 完整版", 345_000), clean)
        assertTrue(LyricMatcher.score(clean, c("黄昏(完整版)", "周传雄", 345_000)) > 0.95) // promo tag isn't a version
    }

    @Test fun missingDurationOrArtistIsNeutralNotZero() {
        val target = LyricTarget("夜曲", "", "夜曲", 0)
        assertTrue(LyricMatcher.score(target, c("夜曲", "周杰伦", 0)) >= LyricMatcher.THRESHOLD)
    }

    @Test fun bestAcrossSourcesWinsPriorityOnlyBreaksTies() {
        val target = LyricTarget("黄昏", "周传雄", "黄昏", 344_000)
        val weakFirst = c("黄昏 (Live)", "周传雄", 344_000, plugin = "first")
        val strongSecond = c("黄昏", "周传雄", 344_000, plugin = "second")
        val ranked = LyricMatcher.rank(target, listOf(weakFirst, strongSecond), listOf("first", "second"))
        assertEquals("second", ranked.first().candidate.pluginId)
        // Equal scores: the higher-priority plugin goes first.
        val tieA = c("黄昏", "周传雄", 344_000, plugin = "a"); val tieB = c("黄昏", "周传雄", 344_000, plugin = "b")
        assertEquals(listOf("b", "a"), LyricMatcher.rank(target, listOf(tieA, tieB), listOf("b", "a")).map { it.candidate.pluginId })
        // Below-threshold entries are kept by rank() (manual picker) but filtered by accepted().
        val all = LyricMatcher.rank(target, listOf(strongSecond, c("别的歌", "别人")), emptyList())
        assertEquals(2, all.size); assertEquals(1, LyricMatcher.accepted(all).size)
    }

    @Test fun keywordsSkipUnknownArtistAndEndWithRawTitle() {
        assertEquals(listOf("黄昏 周传雄", "黄昏", "周传雄 《黄昏》 完整版"), LyricMatcher.keywords(LyricTarget.of("周传雄 《黄昏》 完整版", "未知歌手", 0)))
        assertEquals(listOf("夜曲"), LyricMatcher.keywords(LyricTarget.of("夜曲", "未知歌手", 0)))
    }
}
