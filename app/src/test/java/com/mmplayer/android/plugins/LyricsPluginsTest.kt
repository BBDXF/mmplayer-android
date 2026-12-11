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
}