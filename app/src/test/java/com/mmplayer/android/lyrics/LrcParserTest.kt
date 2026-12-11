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
    @Test fun multipleTimestampsAndSortedFractions() {
        val parsed = LrcParser.parse("[01:02.123]第三句\n[00:02.50][00:01]第一句\n[ar:歌手]\n无时间")
        assertEquals(listOf(1000L, 2500L, 62123L), parsed.map { it.timeMs })
        assertEquals(listOf("第一句", "第一句", "第三句"), parsed.map { it.text })
    }
}