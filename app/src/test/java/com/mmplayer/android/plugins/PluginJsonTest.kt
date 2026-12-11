package com.mmplayer.android.plugins

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class PluginJsonTest {
    @Test fun validatesLiveAndNestedCategoriesWhileKeepingLegacyCompatible() {
        val live = PluginJson.song("radio", JsonParser.parseString("""{"id":"1","title":"FM","live":true}""").asJsonObject)
        assertTrue(PluginJson.isLive(PluginJson.decodeSong(PluginJson.songJson(live))))
        assertTrue(runCatching { PluginJson.song("radio", JsonParser.parseString("""{"id":"1","title":"FM","live":"yes"}""").asJsonObject) }.isFailure)
        val cats = PluginJson.categories("""[{"id":"source","name":"来源","children":[{"id":"province","name":"北京"}]}]""")
        assertEquals("province", cats.single().firstLeaf().id)
        assertTrue(cats.single().contains("province"))
        assertTrue(PluginJson.categories("""[{"id":"old","name":"推荐"}]""").single().children.isEmpty())
        assertTrue(runCatching { PluginJson.categories("""[{"id":"a","name":"a","children":[{"id":"a","name":"duplicate"}]}]""") }.isFailure)
    }
    @Test fun validatesVariableDeclarationsAndPlannedLoginMetadata() {
        val base = """{"id":"configurable","name":"插件","version":"1","type":"music","recommend":true,"search":true,"getMediaSource":true,"getUserInfo":true,"onConfigChanged":true,"userVariables":[{"key":"cookie","name":"Cookie","secret":true,"multiline":true}],"login":{"type":"webview","url":"https://example.com/login","cookieDomains":["example.com"]}}"""
        val meta = PluginJson.metadata(base)
        assertTrue(meta.userVariables.single().secret)
        assertTrue(meta.capabilities.contains("onConfigChanged"))
        assertEquals("webview", meta.login!!.type)
        assertTrue(runCatching { PluginJson.metadata(base.replace("\"secret\":true", "\"secret\":\"true\"")) }.isFailure)
        assertTrue(runCatching { PluginJson.metadata(base.replace("\"secret\":true", "\"secret\":true,\"hint\":123")) }.isFailure)
        assertTrue(runCatching { PluginJson.metadata(base.replace("\"key\":\"cookie\"", "\"key\":\"bad/key\"")) }.isFailure)
        assertTrue(runCatching { PluginJson.metadata(base.replace("https://example.com/login", "javascript:alert(1)")) }.isFailure)
        assertTrue(runCatching { PluginJson.metadata(base.replace("\"multiline\":true}", "\"multiline\":true},{\"key\":\"cookie\",\"name\":\"Duplicate\"}")) }.isFailure)
    }
    @Test fun supportsAlbumOnlyRecommendPlaylistTypesAndPreviewMime() {
        val page = PluginJson.page("ne", """{"albums":[{"id":"playlist:1","title":"歌单"}],"hasMore":false}""")
        assertTrue(page.items.isEmpty())
        assertEquals("歌单", page.albums.single().title)
        val metadata = PluginJson.metadata("""{"id":"ne","name":"网易云","version":"1","type":"music","recommend":true,"search":true,"getMediaSource":true,"getAlbumInfo":true,"searchTypes":["song","album","playlist"]}""")
        assertEquals(listOf("song", "album", "playlist"), metadata.searchTypes)
        val source = PluginJson.source("""{"url":"https://audio.example/a","mime":"audio/flac","preview":true}""")
        assertTrue(source.preview)
        assertEquals("audio/flac", source.mime)
    }
    @Test fun derivesOptionalCapabilitiesAndMapsAlbums() {
        val metadata = PluginJson.metadata("""{"id":"new","name":"新插件","version":"1","type":"music","recommend":true,"search":true,"getMediaSource":true,"getAlbumInfo":true,"resolveUrl":true,"getQualities":true,"capabilities":["fake"]}""")
        assertTrue(metadata.capabilities.containsAll(listOf("getAlbumInfo", "resolveUrl", "getQualities")))
        assertFalse(metadata.capabilities.contains("fake"))
        val page = PluginJson.albumPage("new", """{"album":{"id":"a","title":"专辑","count":2,"extra":{"kind":"video"}},"items":[{"id":"p1","title":"第一首","albumRef":{"id":"a","title":"专辑"}}],"hasMore":true}""")
        assertEquals("专辑", page.album.title)
        assertTrue(page.hasMore)
        assertEquals("a", PluginJson.albumRef(page.items.single())!!.id)
        assertTrue(page.albums.isEmpty())
    }
    @Test fun carriesQualityOverrideWithoutPassingHostFieldsToPlugin() {
        val song = PluginJson.song("demo", JsonParser.parseString("""{"id":"1","title":"歌曲","extra":{"bvid":"BV1xx411c7mD"}}""").asJsonObject)
        val changed = PluginJson.withQuality(song, "30280")
        assertEquals("30280", PluginJson.qualityOverride(changed))
        assertEquals(song.id, changed.id)
        assertFalse(PluginJson.pluginArgument(changed).asJsonObject.has("_mmQualityId"))
        assertEquals(changed, PluginJson.decodeSong(PluginJson.songJson(changed)))
        assertTrue(runCatching { PluginJson.source("""{"url":"https://good.example/a","backupUrls":["file:///private"]}""") }.isFailure)
    }
    private val music = """{"id":"demo.music","name":"音乐示例","version":"1.0","type":"music","recommend":true,"search":true,"getMediaSource":true}"""
    @Test fun musicNeedsOnlySearchAndGetMediaSourceAndDescriptionIsOptional() {
        // dev-plugin music plugins without recommend (audius/kuwo/...) must validate; getMediaSource is still required.
        val noRecommend = PluginJson.metadata("""{"id":"m2","name":"无推荐","version":"1","type":"music","search":true,"getMediaSource":true}""")
        assertEquals("m2", noRecommend.id)
        assertTrue(runCatching { PluginJson.metadata("""{"id":"m3","name":"缺链","version":"1","type":"music","search":true}""") }.isFailure)
        assertNull(noRecommend.description)
        assertEquals("描述文本", PluginJson.metadata(music.replace("\"recommend\":true", "\"recommend\":true,\"description\":\"描述文本\"")).description)
        assertEquals("trimmed", PluginJson.metadata(music.replace("\"recommend\":true", "\"recommend\":true,\"description\":\"  trimmed  \"")).description)
        assertNull(PluginJson.metadata(music.replace("\"recommend\":true", "\"recommend\":true,\"description\":\"   \"")).description)
        assertNull(PluginJson.metadata(music.replace("\"recommend\":true", "\"recommend\":true,\"description\":123")).description)
        assertNull(PluginJson.metadata(music.replace("\"recommend\":true", "\"recommend\":true,\"description\":null")).description)
    }
    @Test fun validatesMetadataAndLyrics() {
        assertEquals("demo.music", PluginJson.metadata(music).id)
        // Lyrics plugins must provide exactly searchLyrics + getLyricById; getLyric alone is rejected.
        assertTrue(runCatching { PluginJson.metadata("""{"id":"lyric","name":"歌词","version":"1","type":"lyrics","getLyric":true}""") }.isFailure)
        val ranked = PluginJson.metadata("""{"id":"lyric2","name":"歌词","version":"1","type":"lyrics","searchLyrics":true,"getLyricById":true}""")
        assertEquals(setOf("searchLyrics", "getLyricById"), ranked.capabilities)
        assertTrue(runCatching { PluginJson.metadata("""{"id":"lyric3","name":"歌词","version":"1","type":"lyrics","searchLyrics":true}""") }.isFailure)
        listOf(music.replace("demo.music", "../escape"), music.replace("\"music\"", "\"invalid\""), music.replace("\"search\":true", "\"search\":false"), music.replace("音乐示例", "")).forEach { invalid ->
            assertTrue(runCatching { PluginJson.metadata(invalid) }.isFailure)
        }
    }
    @Test fun mapsSongsAndPreservesExtraWithStableIdentity() {
        val json = """{"id":"远端/42","title":"歌曲","artist":"甲 & 乙","album":"专辑","duration":12345,"artwork":"https://example.com/cover.jpg","extra":{"token":"old","nested":[1,true]}}"""
        val song = PluginJson.song("demo.music", JsonParser.parseString(json).asJsonObject)
        assertTrue(song.isOnline)
        assertEquals("demo.music", song.pluginId)
        assertEquals(12345L, song.durationMs)
        assertEquals(JsonParser.parseString(json), JsonParser.parseString(song.sourceJson))
        assertEquals(song, PluginJson.decodeSong(PluginJson.songJson(song)))
        val refreshed = PluginJson.song("demo.music", JsonParser.parseString(json.replace("old", "new")).asJsonObject)
        assertEquals(song.id, refreshed.id)
        assertNotEquals(song.id, PluginJson.song("other", JsonParser.parseString(json).asJsonObject).id)
        assertEquals("https://example.com/cover.jpg", PluginJson.artwork(song))
    }
    @Test fun defaultsAndPageMapping() {
        val page = PluginJson.page("demo", """{"items":[{"id":"1","title":"一","artist":""}],"hasMore":true}""")
        assertTrue(page.hasMore)
        assertEquals("未知歌手", page.items.single().artist)
        assertEquals(0L, page.items.single().durationMs)
        assertTrue(runCatching { PluginJson.page("demo", """{"items":[{"id":"1"}]}""") }.isFailure)
    }
    @Test fun validatesMediaSourceAndHeaders() {
        val source = PluginJson.source("""{"url":"https://example.com/stream.m3u8","headers":{"Authorization":"Bearer token","Referer":"https://example.com"}}""")
        assertEquals("Bearer token", source.headers["Authorization"])
        assertTrue(runCatching { PluginJson.source("""{"url":"file:///private/file"}""") }.isFailure)
        assertTrue(runCatching { PluginJson.source("""{"url":"https:///missing-host"}""") }.isFailure)
    }
}
