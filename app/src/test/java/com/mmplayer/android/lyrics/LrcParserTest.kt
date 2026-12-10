package com.mmplayer.android.lyrics

import org.junit.Assert.*
import org.junit.Test

class LrcParserTest {
    @Test fun pairsTranslationByTimestampInStableOrder() {
        val lines = LrcParser.parse("[00:01.10]main\n[00:02]next\n[00:01.100]译文\n[00:02.000]翻译")
        assertEquals(2, lines.size)
        assertEquals("main", lines[0].text)
        assertEquals("译文", lines[0].translation)
        assertEquals("翻译", lines[1].translation)
        assertEquals(0, LrcParser.currentIndex(lines, 1500))
    }
    @Test fun deduplicatesSameTextAndKeepsExtraTranslations() {
        val line = LrcParser.parse("[00:01]main\n[00:01]main\n[00:01]译文\n[00:01]另一译文").single()
        assertEquals("译文\n另一译文", line.translation)
        assertNull(LrcParser.parse("[00:01]main\n[00:01]main").single().translation)
    }
    @Test fun multipleTimestampsAndSortedFractions() {
        val parsed = LrcParser.parse("[01:02.123]第三句\n[00:02.50][00:01]第一句\n[ar:歌手]\n无时间")
        assertEquals(listOf(1000L, 2500L, 62123L), parsed.map { it.timeMs })
        assertEquals(listOf("第一句", "第一句", "第三句"), parsed.map { it.text })
    }
    @Test fun offsetAppliesGloballyAndClamps() {
        assertEquals(listOf(0L, 950L), LrcParser.parse("[00:00.1]开头\n[00:01.2]下一句\n[offset:-250]").map { it.timeMs })
        assertEquals(1300L, LrcParser.parse("[offset:+300]\n[00:01]行").single().timeMs)
    }
    @Test fun activeLineHandlesBoundaries() {
        val lines = LrcParser.parse("[00:01]一\n[00:02]二\n[00:03]三")
        assertEquals(-1, LrcParser.currentIndex(lines, 999))
        assertEquals(0, LrcParser.currentIndex(lines, 1000))
        assertEquals(1, LrcParser.currentIndex(lines, 2999))
        assertEquals(2, LrcParser.currentIndex(lines, 5000))
        assertEquals(-1, LrcParser.currentIndex(emptyList(), 5000))
    }
    @Test fun malformedMetadataAndBlankLyrics() {
        assertTrue(LrcParser.parse("[ti:标题]\n[00:99]坏时间\n[not:lrc]").isEmpty())
        assertEquals("", LrcParser.parse("[00:01]").single().text)
        assertEquals(1230L, LrcParser.parse("[00:01.23]行").single().timeMs)
    }
}
