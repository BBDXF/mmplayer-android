package com.mmplayer.android.plugins

import com.google.gson.JsonParser
import com.mmplayer.android.lyrics.LrcParser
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
    @Test fun parsesDesktopHashMobileAndPathLinks() {
        for (url in listOf("https://music.163.com/#/song?id=123", "https://y.music.163.com/m/song?id=123", "https://music.163.com/song/123")) {
            assertEquals("song:123", js("var p=neParseUrl(${PluginJson.gson.toJson(url)});p.kind+':'+p.id"))
        }
        assertEquals("playlist:456", js("var p=neParseUrl('https://music.163.com/#/playlist?id=456');p.kind+':'+p.id"))
        assertEquals("album:789", js("var p=neParseUrl('https://y.music.163.com/m/album?id=789');p.kind+':'+p.id"))
        assertTrue(runCatching { js("neParseUrl('bad link')") }.isFailure)
    }
    @Test fun playlistHydrationPreservesRequestedOrderAndPaginates100() {
        val fixture = """
            var detailBatch=[];
            http.post=function(url,body,headers){var p=form(body);if(headers.Cookie!=='os=pc; appver=2.9.7; NMTID=0')throw new Error('headers');
              if(url.indexOf('/playlist/detail')>=0){var ids=[];for(var i=101;i>=1;i--)ids.push({id:i});return response({code:200,playlist:{id:9,name:'歌单',trackIds:ids}});}
              if(url.indexOf('/song/detail')>=0){detailBatch=JSON.parse(p.c);return response({code:200,songs:detailBatch.slice().reverse().map(function(t){return {id:t.id,name:'歌曲'+t.id,ar:[],al:{},dt:1000};})});}
              throw new Error('unexpected fixture');
            };
        """.trimIndent()
        val first = PluginJson.albumPage("builtin.netease", js("JSON.stringify(plugin.getAlbumInfo({extra:{kind:'playlist',id:'9'}},1))", fixture))
        assertEquals(100, first.items.size)
        assertEquals("歌曲101", first.items.first().title)
        assertEquals("歌曲2", first.items.last().title)
        assertTrue(first.hasMore)
        assertEquals(101, first.album.count)
        val second = PluginJson.albumPage("builtin.netease", js("JSON.stringify(plugin.getAlbumInfo({extra:{kind:'playlist',id:'9'}},2))", fixture))
        assertEquals("歌曲1", second.items.single().title)
        assertFalse(second.hasMore)
    }
    @Test fun recommendsAlbumsAndSupportsPlaylistSearch() {
        val fixture = """
            http.get=function(){return response({code:200,result:[{id:7,name:'推荐歌单',picUrl:'https://cover.example/7',trackCount:42}]});};
            http.post=function(url,body){if(form(body).type!=='1000')throw new Error('wrong type');return response({code:200,result:{playlists:[{id:9,name:'搜索歌单',trackCount:5}],playlistCount:31}});};
        """.trimIndent()
        val recommended = PluginJson.page("builtin.netease", js("JSON.stringify(plugin.recommend(1,'personalized'))", fixture))
        assertTrue(recommended.items.isEmpty())
        assertEquals("推荐歌单", recommended.albums.single().title)
        assertEquals(42, recommended.albums.single().count)
        val search = PluginJson.albumSearch(js("JSON.stringify(plugin.search('歌手',1,'playlist'))", fixture))
        assertEquals("playlist:9", search.items.single().id)
        assertTrue(search.hasMore)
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
    @Test fun resolvesShortRedirectWithoutFollowingAndOwnLyricsUseId() {
        val fixture = """
            http.get=function(url,headers,options){
              if(url.indexOf('163cn.tv')>=0){if(options.followRedirects!==false)throw new Error('redirect option');return {status:302,headers:{location:'https://music.163.com/#/song?id=123'},body:''};}
              if(url.indexOf('/song/lyric?id=123')>=0)return response({code:200,lrc:{lyric:'[00:01]Hello'},tlyric:{lyric:'[00:01]你好'}});
              throw new Error('unexpected fixture URL');
            };
            http.post=function(){return response({code:200,songs:[{id:123,name:'歌曲',ar:[],al:{}}]});};
        """.trimIndent()
        assertEquals("123", js("plugin.resolveUrl('https://163cn.tv/example').song.id", fixture))
        val lines = LrcParser.parse(js("plugin.getLyric({id:'123',title:'歌曲'})", fixture))
        assertEquals("Hello", lines.single().text)
        assertEquals("你好", lines.single().translation)
    }
    @Test fun lyricsPluginSearchesByKeywordAndFetchesById() {
        val candidates = PluginScriptHarness.evaluate("lyrics_netease.js", "JSON.stringify(plugin.searchLyrics({keyword:'歌曲 歌手'}))", """
            http.post=function(url,body){if(form(body).s!=='歌曲 歌手')throw new Error('keyword not used');return response({code:200,result:{songs:[{id:1,name:'歌曲',artists:[{name:'歌手'}],duration:60000}]}});};
        """.trimIndent())
        assertEquals("""[{"id":"1","title":"歌曲","artist":"歌手","durationMs":60000}]""", candidates)
        val output = PluginScriptHarness.evaluate("lyrics_netease.js", "plugin.getLyricById('1')", """
            http.get=function(url){if(url.indexOf('id=1&')<0)throw new Error('wrong id');return response({code:200,lrc:{lyric:'[00:01]原文'},tlyric:{lyric:'[00:01]翻译'}});};
        """.trimIndent())
        assertEquals("翻译", LrcParser.parse(output).single().translation)
    }
}
