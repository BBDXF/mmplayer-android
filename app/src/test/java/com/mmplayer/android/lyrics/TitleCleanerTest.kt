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

    @Test fun inferredArtistReplacesUploaderButNotARealArtist() {
        // B站: "artist" is the uploader, who isn't part of the title.
        assertEquals(LyricQuery("黄昏", "周传雄"), clean("周传雄 《黄昏》 完整版", "某某音乐台"))
        // Real tag artist that appears in the title is kept.
        assertEquals(LyricQuery("黄昏", "周传雄"), clean("周传雄 《黄昏》", "周传雄"))
    }

    @Test fun separatorsWithoutTagsFollowArtistDashTitle() {
        assertEquals(LyricQuery("黄昏", "周传雄"), clean("【无损】周传雄-黄昏"))
        assertEquals(LyricQuery("黄昏", "周传雄"), clean("周传雄 - 黄昏 (完整版)"))
        assertEquals(LyricQuery("黄昏", "周传雄"), clean("周传雄｜黄昏 高音质"))
        assertEquals(LyricQuery("Yesterday", "The Beatles"), clean("Yesterday by The Beatles"))
    }

    @Test fun knownArtistDecidesWhichSideIsTheTitle() {
        assertEquals(LyricQuery("黄昏", "周传雄"), clean("黄昏 - 周传雄", "周传雄"))
        // Separator but no artist on either side: it's part of the title, don't split.
        assertEquals(LyricQuery("歌曲 - Live", "歌手"), clean("歌曲 - Live", "歌手"))
    }

    @Test fun versionWordsAreKeptPromoWordsDropped() {
        assertEquals(LyricQuery("黄昏 (Live)", "周传雄"), clean("黄昏 (Live) - 周传雄", "周传雄"))
        assertEquals(LyricQuery("黄昏 (粤语版)", ""), clean("黄昏 (粤语版) 官方MV"))
        assertEquals(LyricQuery("黄昏", ""), clean("黄昏【热门推荐】"))
        assertEquals(LyricQuery("黄昏 [伴奏]", ""), clean("黄昏 [伴奏]"))
    }

    @Test fun cleanTitlesPassThroughUnchanged() {
        assertEquals(LyricQuery("晴天", "周杰伦"), clean("晴天", "周杰伦"))
        assertEquals(LyricQuery("夜曲", ""), clean("夜曲"))
        assertEquals(LyricQuery("Re-Make", "ONE OK ROCK"), clean("Re-Make", "ONE OK ROCK"))
        assertEquals(LyricQuery("MVP", ""), clean("MVP"))
        // Never return an empty title.
        assertEquals(LyricQuery("完整版", ""), clean("完整版"))
    }
}
