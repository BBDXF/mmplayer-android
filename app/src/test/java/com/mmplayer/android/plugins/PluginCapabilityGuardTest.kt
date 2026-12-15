package com.mmplayer.android.plugins

import org.junit.Assert.*
import org.junit.Test

/**
 * Pins the detection contract PluginManager's capability guards rely on, using the built-in
 * example_music.js fixture (a music plugin with only search/recommend/getMediaSource): the
 * metadata probe must classify those three as present and every optional method it lacks as
 * missing, and the guard's neutral page value must round-trip through PluginJson.page as an
 * empty page.
 */
class PluginCapabilityGuardTest {
    /** Same probe shape as PluginManager's METADATA_SCRIPT: a typeof check per optional method. */
    private fun metadataFromFixture(): PluginMetadata {
        val probe = PluginScriptHarness.evaluate("example_music.js", """
            JSON.stringify({id:plugin.id,name:plugin.name,version:plugin.version,type:plugin.type,
              searchTypes:plugin.searchTypes,userVariables:plugin.userVariables,
              search:typeof plugin.search==='function',getMediaSource:typeof plugin.getMediaSource==='function',
              recommend:typeof plugin.recommend==='function',getRecommendCategories:typeof plugin.getRecommendCategories==='function',
              getAlbumInfo:typeof plugin.getAlbumInfo==='function',resolveUrl:typeof plugin.resolveUrl==='function',
              getQualities:typeof plugin.getQualities==='function',getLyric:typeof plugin.getLyric==='function',
              searchLyrics:typeof plugin.searchLyrics==='function',getLyricById:typeof plugin.getLyricById==='function',
              getUserInfo:typeof plugin.getUserInfo==='function',onConfigChanged:typeof plugin.onConfigChanged==='function'})
        """.trimIndent())
        return PluginJson.metadata(probe)
    }

    @Test fun exampleMusicFixtureYieldsOnlySearchRecommendAndMediaSource() {
        val metadata = metadataFromFixture()
        assertEquals("example.music", metadata.id)
        assertEquals("music", metadata.type)
        val caps = metadata.capabilities
        assertTrue(caps.contains("search"))
        assertTrue(caps.contains("recommend"))
        assertTrue(caps.contains("getMediaSource"))
        assertFalse(caps.contains("getLyric")) // no own-source lyrics method
        assertFalse(caps.contains("getRecommendCategories"))
        assertFalse(caps.contains("getUserInfo"))
        assertFalse(caps.contains("getAlbumInfo"))
        assertFalse(caps.contains("getQualities"))
        assertEquals(setOf("search", "recommend", "getMediaSource"), caps) // the probe yields exactly the declared methods
    }

    @Test fun neutralEmptyPageRoundTripsThroughPluginJsonPage() {
        // The exact neutral value PluginManager.recommend yields when supports(id, "recommend") is false.
        val page = PluginJson.page("mm.music.audius", """{"items":[],"hasMore":false}""")
        assertEquals(PluginPage(emptyList(), false), page)
    }
}