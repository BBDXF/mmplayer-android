package com.mmplayer.android.plugins

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class PluginJsonTest {
    private val music = """{"id":"demo.music","name":"音乐示例","version":"1.0","type":"music","recommend":true,"search":true,"getMediaSource":true}"""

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
    @Test fun validatesMediaSourceAndHeaders() {
        val source = PluginJson.source("""{"url":"https://example.com/stream.m3u8","headers":{"Authorization":"Bearer token","Referer":"https://example.com"}}""")
        assertEquals("Bearer token", source.headers["Authorization"])
        assertTrue(runCatching { PluginJson.source("""{"url":"file:///private/file"}""") }.isFailure)
        assertTrue(runCatching { PluginJson.source("""{"url":"https:///missing-host"}""") }.isFailure)
    }
}