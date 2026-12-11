package com.mmplayer.android.plugins

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class RadioPluginTest {
    private fun js(code: String, fixture: String = "") = PluginScriptHarness.evaluate("radio_cn.js", code, fixture)
    @Test fun qingtingFixedTimeExactHmacUrlAndBackup() {
        val value = PluginJson.source(js("nowMs=function(){return 1700000000000;};JSON.stringify(qtLiveSource('339'))"))
        assertEquals("https://lhttp.qtfm.cn/live/339/64k.mp3?app_id=web&ts=6553ff10&sign=e81ea865c3707ad713e38fd714fd11a0", value.url)
        assertEquals(value.url.replace("lhttp.qtfm.cn", "lhttp.qingting.fm"), value.backupUrls.single())
        assertEquals("audio/mpeg", value.mime)
        assertTrue(runCatching { js("qtLiveSource('../invalid')") }.isFailure)
    }
    @Test fun mapsStationsArtworkProgramsAndStableReturnedUrls() {
        val qt = PluginJson.song("builtin.radio.cn", JsonParser.parseString(js("JSON.stringify(qtMap({content_id:339,title:'北京新闻广播',cover:'//pic.qtfm.cn/a.jpg',region:{title:'北京'},nowplaying:{title:'夜间新闻'}}))")).asJsonObject)
        assertTrue(PluginJson.isLive(qt))
        assertEquals("蜻蜓 · 北京", qt.artist)
        assertEquals("夜间新闻", qt.album)
        assertEquals("https://pic.qtfm.cn/a.jpg", PluginJson.artwork(qt))
        val result = PluginJson.source(js("JSON.stringify(plugin.getMediaSource(xmMap({id:1534,name:'国家台',playUrl:{aac64:'http://live.ximalaya.com/live/1635/a.m3u8',ts64:'http://live.ximalaya.com/live/1635/a.m3u8?transcode=ts',aac24:'http://live.ximalaya.com/live/1635/24.m3u8'}},'国家台')))"))
        assertEquals("https://live.ximalaya.com/live/1635/a.m3u8", result.url)
        assertEquals("https://live.ximalaya.com/live/1635/a.m3u8?transcode=ts", result.backupUrls[0])
        assertTrue(result.backupUrls[1].endsWith("24.m3u8"))
    }
}