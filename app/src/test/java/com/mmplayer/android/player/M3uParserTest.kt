package com.mmplayer.android.player

import org.junit.Assert.*
import org.junit.Test

class M3uParserTest {
    @Test fun extinfAndPlainUrls() {
        val parsed = M3uParser.parse("\uFEFF#EXTM3U\r\n#EXTINF:123,歌手 - 歌名\r\nhttps://example.com/a.mp3\n#EXTINF:-1,电台\nhttp://radio.example/live\nhttps://example.com/b.mp3")
        assertEquals(3, parsed.size)
        assertEquals(StreamEntry("https://example.com/a.mp3", "歌手 - 歌名", 123), parsed[0])
        assertEquals(-1L, parsed[1].durationSeconds)
        assertEquals("b.mp3", parsed[2].title)
    }
    @Test fun relativeUrlsAndRejectedSchemes() {
        val parsed = M3uParser.parse("#EXTM3U\n#comment\n../one.mp3\n/two.mp3\nfile:///etc/passwd\njavascript:alert(1)", "https://example.com/music/list.m3u")
        assertEquals(listOf("https://example.com/one.mp3", "https://example.com/two.mp3"), parsed.map { it.url })
        assertTrue(M3uParser.parse("\n# only comments\ninvalid url").isEmpty())
    }
    @Test fun malformedDurationAndCommaInTitle() {
        val entry = M3uParser.parse("#EXTINF:no,Artist, Song\nhttps://a.example/stream").single()
        assertEquals("Artist, Song", entry.title)
        assertEquals(-1L, entry.durationSeconds)
    }
}
