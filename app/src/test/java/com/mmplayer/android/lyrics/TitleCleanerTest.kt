package com.mmplayer.android.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class TitleCleanerTest {
    private fun clean(title: String, artist: String = "未知歌手") = TitleCleaner.clean(title, artist)

    @Test fun bookTitleMarksGiveTitleAndRemainderIsArtist() {
        assertEquals(LyricQuery("黄昏", "周传雄"), clean("周传雄 《黄昏》 完整版"))
        assertEquals(LyricQuery("晴天", "周杰伦"), clean("周杰伦「晴天」MV"))
        assertEquals(LyricQuery("黄昏", "周传雄"), clean("周传雄《黄昏》【无损音质】"))
    }

    @Test fun separatorsWithoutTagsFollowArtistDashTitle() {
        assertEquals(LyricQuery("黄昏", "周传雄"), clean("【无损】周传雄-黄昏"))
        assertEquals(LyricQuery("黄昏", "周传雄"), clean("周传雄 - 黄昏 (完整版)"))
        assertEquals(LyricQuery("黄昏", "周传雄"), clean("周传雄｜黄昏 高音质"))
        assertEquals(LyricQuery("Yesterday", "The Beatles"), clean("Yesterday by The Beatles"))
    }
}