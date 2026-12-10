package com.mmplayer.android.library

import org.junit.Assert.*
import org.junit.Test

class TagToolsTest {
    @Test fun filenameFallback() {
        assertEquals("周杰伦" to "晴天", TagTools.filenameTags("周杰伦 - 晴天.flac"))
        assertEquals("未知歌手" to "夜曲", TagTools.filenameTags("夜曲.mp3"))
        assertEquals("歌手" to "歌曲 - Live", TagTools.filenameTags("歌手 - 歌曲 - Live.m4a"))
        assertEquals("未知歌手" to "无扩展名", TagTools.filenameTags("无扩展名"))
    }
    @Test fun artistSeparatorsAndDeduplication() {
        assertEquals(listOf("甲", "乙", "丙", "丁", "戊", "己"), TagTools.splitArtists("甲 / 乙、丙 & 丁;戊 feat. 己/甲"))
        assertEquals(listOf("A", "B"), TagTools.splitArtists("A FeAt. B"))
        assertEquals(listOf("未知歌手"), TagTools.splitArtists(" / & "))
    }
    @Test fun latin1GbkRepairAndUnchangedNormalText() {
        val broken = "周杰伦".toByteArray(charset("GBK")).toString(Charsets.ISO_8859_1)
        assertEquals("周杰伦", TagTools.repairMojibake(broken))
        assertEquals("周杰伦", TagTools.repairMojibake("周杰伦"))
        assertEquals("Artist", TagTools.repairMojibake("Artist"))
        assertEquals("Beyoncé", TagTools.repairMojibake("Beyoncé"))
    }
}
