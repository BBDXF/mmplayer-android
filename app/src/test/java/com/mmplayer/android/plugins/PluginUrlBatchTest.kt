package com.mmplayer.android.plugins

import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for the batch URL import helpers on [PluginManager]'s companion. */
class PluginUrlBatchTest {
    @Test
    fun parsePluginUrlsSplitsTrimsAndDedupes() {
        val text = "  https://example.com/a.js  \r\n\r\nhttps://example.com/b.js\nhttps://example.com/a.js\n   \n\t \nhttps://example.com/c.js\n"
        assertEquals(listOf("https://example.com/a.js", "https://example.com/b.js", "https://example.com/c.js"), PluginManager.parsePluginUrls(text))
    }

    @Test
    fun rawPluginUrlRewritesGitHubBlobUrls() {
        assertEquals("https://raw.githubusercontent.com/o/r/main/plugins/music-bilibili.js",
            PluginManager.rawPluginUrl("https://github.com/o/r/blob/main/plugins/music-bilibili.js"))
        val raw = "https://raw.githubusercontent.com/o/r/main/plugins/music-bilibili.js"
        assertEquals(raw, PluginManager.rawPluginUrl(raw))
        val other = "https://example.com/plugins/music-bilibili.js"
        assertEquals(other, PluginManager.rawPluginUrl(other))
    }
}