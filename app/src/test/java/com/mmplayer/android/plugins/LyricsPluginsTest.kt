package com.mmplayer.android.plugins

import com.mmplayer.android.lyrics.LrcParser
import org.junit.Assert.*
import org.junit.Test

class LyricsPluginsTest {
    @Test fun qqUnwrapsJsonpAndDecodesNestedEntitiesWithoutEval() {
        assertEquals("0", PluginScriptHarness.evaluate("lyrics_qq.js", "qqParse('MusicJsonCallback({\"code\":0});').code"))
        assertEquals("[00:01]\nHello & \"world\"", PluginScriptHarness.evaluate("lyrics_qq.js", "qqEntities('[00&#58;01]&#10;Hello &amp; &quot;world&quot;')"))
        assertEquals("[00:01]", PluginScriptHarness.evaluate("lyrics_qq.js", "qqEntities('[00&amp;#58;01]')"))
        assertEquals("undefined", PluginScriptHarness.evaluate("lyrics_qq.js", "try{qqParse('cb({\"code\":0});hacked=true')}catch(e){};typeof hacked"))
    }
    @Test fun qqSearchFallsBackAnonymouslyAndLyricPairsTranslationWithBase64() {
        val candidates = PluginScriptHarness.evaluate("lyrics_qq.js", "JSON.stringify(plugin.searchLyrics({keyword:'歌曲 歌手'}))", """
            envData.cookie='uin=1';
            http.post=function(){return response({code:0,req:{code:2001,data:{}}});};
            http.get=function(url){if(url.indexOf('/client_search_cp')<0)throw new Error('expected fallback');return response({code:0,data:{song:{list:[{songmid:'mid123',songname:'歌曲',singer:[{name:'歌手'}],interval:60}]}}});};
        """.trimIndent())
        assertEquals("""[{"id":"mid123","title":"歌曲","artist":"歌手","durationMs":60000}]""", candidates)
        val translation = HostUtilities.base64Encode("[00:01]翻译")
        val text = PluginScriptHarness.evaluate("lyrics_qq.js", "plugin.getLyricById('mid123')", """
            http.get=function(url){if(url.indexOf('songmid=mid123')<0)throw new Error('wrong mid');return {status:200,body:'MusicJsonCallback('+JSON.stringify({code:0,lyric:'[00&#58;01]原文',trans:'$translation'})+');'};};
        """.trimIndent())
        val line = LrcParser.parse(text).single()
        assertEquals("原文", line.text)
        assertEquals("翻译", line.translation)
    }
    @Test fun kuwoToleratesQuotedJsonAndRejectsExecutableInput() {
        val literal = PluginJson.gson.toJson("""{'name':'Don\'t','title':'晴天','nested':[true,1,null]}""")
        assertEquals("Don't", PluginScriptHarness.evaluate("lyrics_kuwo.js", "kuwoParse($literal).name"))
        assertEquals("undefined", PluginScriptHarness.evaluate("lyrics_kuwo.js", "try{kuwoParse(\"{'ok':1};hacked=true\")}catch(e){};typeof hacked"))
        assertEquals("a\nb", PluginScriptHarness.evaluate("lyrics_kuwo.js", "kuwoParse(\"{unquoted:'a\\\\nb'}\").unquoted"))
    }
    @Test fun kuwoSearchStripsRidAndLyricConvertsLrcListFromOpenapi() {
        val candidates = PluginScriptHarness.evaluate("lyrics_kuwo.js", "JSON.stringify(plugin.searchLyrics({keyword:'歌曲'}))", """
            http.get=function(url){if(url.indexOf('/r.s?')<0)throw new Error('unexpected');return {status:200,body:"{'abslist':[{'MUSICRID':'MUSIC_123','SONGNAME':'歌曲','ARTIST':'歌手','DURATION':'60'}]}"};};
        """.trimIndent())
        assertEquals("""[{"id":"123","title":"歌曲","artist":"歌手","durationMs":60000}]""", candidates)
        val text = PluginScriptHarness.evaluate("lyrics_kuwo.js", "plugin.getLyricById('123')", """
            http.get=function(url){if(url.indexOf('kuwo.cn/openapi/v1/www/lyric/getlyric?musicId=123')<0)throw new Error('unexpected endpoint');return response({code:200,data:{lrclist:[{time:'1.234',lineLyric:'原文\n翻译'},{time:'2.5',lineLyric:'第二行 &amp; 字符'}]}});};
        """.trimIndent())
        val lines = LrcParser.parse(text)
        assertEquals(1234L, lines[0].timeMs)
        assertEquals("翻译", lines[0].translation)
        assertEquals(2500L, lines[1].timeMs)
        assertEquals("第二行 & 字符", lines[1].text)
    }
    @Test fun kuwoFailsClearlyWhenEveryLyricEndpointIsUnavailable() {
        val error = runCatching { PluginScriptHarness.evaluate("lyrics_kuwo.js", "kuwoGetLyric('123')", "http.get=function(){return response({status:301,data:null});};") }.exceptionOrNull()!!
        assertTrue(error.message.orEmpty().contains("当前接口不可用"))
    }
    @Test fun builtinsExposeOnlySearchAndFetch() {
        for (asset in listOf("lyrics_netease.js", "lyrics_qq.js", "lyrics_kuwo.js", "example_lyrics.js"))
            assertEquals(asset, "function|function|undefined", PluginScriptHarness.evaluate(asset, "[typeof plugin.searchLyrics,typeof plugin.getLyricById,typeof plugin.getLyric].join('|')"))
        // Matching lives in the host now; the shared script only parses.
        assertEquals("undefined|undefined", PluginScriptHarness.evaluate(null, "[typeof lyricTools.score,typeof lyricTools.best].join('|')"))
    }
    @Test fun builtinsExposeSearchAndFetchById() {
        val qq = PluginScriptHarness.evaluate("lyrics_qq.js", "JSON.stringify(plugin.searchLyrics({keyword:'晴天 周杰伦'}))", """
            http.get=function(url){if(url.indexOf('w='+encodeURIComponent('晴天 周杰伦'))<0)throw new Error('keyword not used');
              return response({code:0,data:{song:{list:[{songmid:'m1',songname:'晴天',singer:[{name:'周杰伦'}],interval:269},{songname:'无 id'}]}}});};
        """.trimIndent())
        assertEquals("""[{"id":"m1","title":"晴天","artist":"周杰伦","durationMs":269000}]""", qq)
        val kuwo = PluginScriptHarness.evaluate("lyrics_kuwo.js", "plugin.getLyricById('123')", """
            http.get=function(url){if(url.indexOf('getlyric?musicId=123')<0)throw new Error('bad url');return response({code:200,data:{lrclist:[{time:'1',lineLyric:'行'}]}});};
        """.trimIndent())
        assertEquals("行", LrcParser.parse(kuwo).single().text)
        val ids = PluginScriptHarness.evaluate("lyrics_netease.js", "typeof plugin.searchLyrics({keyword:'x'})[0].id", """
            http.post=function(){return response({code:200,result:{songs:[{id:186016,name:'晴天',ar:[{name:'周杰伦'}],dt:269000}]}});};
        """.trimIndent())
        assertEquals("string", ids) // ids always strings across the bridge
    }
    @Test fun mergingKeepsMainBeforeTranslationAndNormalizesPrecision() {
        val text = PluginScriptHarness.evaluate(null, "lyricTools.merge('[00:01.1]main\\n[00:02]next','[00:01.100]译文\\n[00:02.05]下一行')")
        val parsed = LrcParser.parse(text)
        assertEquals(listOf("main", "next"), parsed.map { it.text })
        assertEquals(listOf("译文", "下一行"), parsed.map { it.translation })
    }
}
