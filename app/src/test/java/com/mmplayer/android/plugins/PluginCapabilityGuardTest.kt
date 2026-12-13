package com.mmplayer.android.plugins

import org.junit.Assert.*
import org.junit.Test

/**
 * Pins the detection contract PluginManager's capability guards rely on, using the real
 * mm.music.audius fixture (a music plugin without `recommend`): the metadata probe must classify
 * search/getMediaSource as present and recommend as missing, and the guard's neutral page
 * value must round-trip through PluginJson.page as an empty page.
 */
class PluginCapabilityGuardTest {
    /** Same probe shape as PluginManager's METADATA_SCRIPT: a typeof check per optional method. */
    private fun metadataFromFixture(): PluginMetadata {
        val probe = PluginScriptHarness.evaluate("music-audius.js", """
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

    @Test fun audiusFixtureYieldsSearchAndMediaSourceButNoRecommend() {
        val caps = metadataFromFixture().capabilities
        assertTrue(caps.contains("search"))
        assertTrue(caps.contains("getMediaSource"))
        assertTrue(caps.contains("getLyric")) // audius does provide its own-source lyrics
        assertFalse(caps.contains("recommend")) // the missing method that crashed the recommend tab
        assertFalse(caps.contains("getRecommendCategories"))
        assertFalse(caps.contains("getUserInfo"))
    }

    @Test fun neutralEmptyPageRoundTripsThroughPluginJsonPage() {
        // The exact neutral value PluginManager.recommend yields when supports(id, "recommend") is false.
        val page = PluginJson.page("mm.music.audius", """{"items":[],"hasMore":false}""")
        assertEquals(PluginPage(emptyList(), false), page)
    }
}