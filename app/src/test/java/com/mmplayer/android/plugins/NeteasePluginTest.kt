package com.mmplayer.android.plugins

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class NeteasePluginTest {
    private fun js(code: String, fixture: String = "") = PluginScriptHarness.evaluate("netease.js", code, fixture)
    @Test fun mapsCurrentAndLegacySongFields() {
        val song = PluginJson.song("builtin.netease", JsonParser.parseString(js("JSON.stringify(neSong({id:123,name:'歌曲',ar:[{name:'甲'},{name:'乙'}],al:{id:4,name:'专辑',picUrl:'https://cover.example/a.jpg'},dt:123456,fee:8}))")).asJsonObject)
        assertEquals("甲/乙", song.artist)
        assertEquals(123456L, song.durationMs)
        assertEquals("album:4", PluginJson.albumRef(song)!!.id)
        assertEquals(8, PluginJson.pluginArgument(song).asJsonObject.getAsJsonObject("extra").get("fee").asInt)
        assertEquals("歌手", js("neSong({id:1,name:'歌',artists:[{name:'歌手'}],album:{name:'旧专辑'},duration:5000}).artist"))
        assertEquals("未知歌手", js("neSong({id:1,name:'歌'}).artist"))
    }
    @Test fun flagsPreviewUsesActualQualityAndRejectsUnavailableUrl() {
        val source = PluginJson.source(js("JSON.stringify(plugin.getMediaSource({id:'123'},'hires'))", """
            http.post=function(url,body){if(form(body).level!=='hires')throw new Error('quality');return response({code:200,data:[{id:99,code:200,url:'https://wrong.example/a'},{id:123,code:200,url:'https://audio.example/a.flac',level:'lossless',type:'flac',freeTrialInfo:{start:0,end:30}}]});};
        """.trimIndent()))
        assertTrue(source.preview)
        assertEquals("无损", source.quality!!.label)
        assertEquals("audio/flac", source.mime)
        val error = runCatching { js("plugin.getMediaSource({id:'123'})", "http.post=function(){return response({code:200,data:[{id:123,code:404,url:null}]});};") }.exceptionOrNull()!!
        assertTrue(error.message.orEmpty().contains("无版权或需要VIP"))
    }
}