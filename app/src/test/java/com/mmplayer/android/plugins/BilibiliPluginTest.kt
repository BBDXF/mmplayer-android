package com.mmplayer.android.plugins

import org.junit.Assert.*
import org.junit.Test
import org.mozilla.javascript.*

/** Executes the actual bundled ES5 script in Rhino; no network or Android JNI is used. */
class BilibiliPluginTest {
    private fun js(expression: String): String {
        val context = Context.enter()
        try {
            context.languageVersion = Context.VERSION_ES6
            context.optimizationLevel = -1
            val scope = context.initStandardObjects()
            val crypto = context.newObject(scope)
            ScriptableObject.putProperty(crypto, "md5", object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any>): Any = HostCrypto.md5(Context.toString(args[0]))
            })
            ScriptableObject.putProperty(scope, "crypto", crypto)
            context.evaluateString(scope, "var console={log:function(){},warn:function(){},error:function(){}};var env={get:function(){return null;},getAll:function(){return {};}};", "host", 1, null)
            val cookieHelper = javaClass.classLoader!!.getResourceAsStream("plugins/config_common.js")!!.bufferedReader().use { it.readText() }
            context.evaluateString(scope, cookieHelper, "config_common.js", 1, null)
            val script = javaClass.classLoader!!.getResourceAsStream("plugins/bilibili.js")!!.bufferedReader().use { it.readText() }
            context.evaluateString(scope, script, "bilibili.js", 1, null)
            return Context.toString(context.evaluateString(scope, expression, "test", 1, null))
        } finally { Context.exit() }
    }
    private val img = "7cd084941338484aae1ad9425b84077c"
    private val sub = "4932caff0ff746eab6f01bf08b70ac45"
    @Test fun es5Md5FallbackVectors() {
        assertEquals(HostCrypto.md5(""), js("biliMd5('')"))
        assertEquals(HostCrypto.md5("abc"), js("biliMd5('abc')"))
        assertEquals(HostCrypto.md5("音乐🎵"), js("biliMd5('音乐🎵')"))
    }
    @Test fun knownWbiVectorWithHostMd5() {
        assertEquals("ea1db124af3c7062474693fa704f4ff8", js("biliMixin('$img','$sub')"))
        assertEquals("bar=514&baz=1919810&foo=114&wts=1702204169&w_rid=6149fdadf571698ca7e6a567265cd0ee",
            js("biliSign({foo:114,bar:514,baz:1919810},'$img','$sub',1702204169)"))
    }
    @Test fun signingDropsCallerSignatureAndSanitizesValues() {
        val query = "text=hello%20%E4%B8%96%E7%95%8C&wts=1702204169"
        assertEquals(query + "&w_rid=" + HostCrypto.md5(query + "ea1db124af3c7062474693fa704f4ff8"),
            js("biliSign({w_rid:'bad',wts:1,text:\"hello!'()* 世界\"},'$img','$sub',1702204169)"))
        assertEquals("1", js("var p={wts:1};biliSign(p,'$img','$sub',2);p.wts"))
    }
    @Test fun parsesBvFavoriteSeasonAndUpLinks() {
        assertEquals("BV1xx411c7mD", js("biliParseLink('https://www.bilibili.com/video/BV1xx411c7mD?p=2').bvid"))
        assertEquals("2", js("biliParseLink('BV1xx411c7mD?p=2').page"))
        assertEquals("123", js("biliParseLink('https://space.bilibili.com/99/favlist?fid=123').media_id"))
        assertEquals("456", js("biliParseLink('ml456').media_id"))
        assertEquals("567", js("biliParseLink('567').media_id"))
        assertEquals("88", js("biliParseLink('https://space.bilibili.com/99/channel/collectiondetail?sid=88').season_id"))
        assertEquals("88", js("biliParseLink('https://space.bilibili.com/99/lists/88?type=season').season_id"))
        assertEquals("up", js("biliParseLink('https://space.bilibili.com/99').kind"))
        assertTrue(runCatching { js("biliParseLink('not a bilibili link')") }.isFailure)
    }
    @Test fun normalizesTitlesImagesDurationsAndAlbumRefs() {
        assertEquals("62000", js("biliDuration('1:02')"))
        val song = PluginJson.song("builtin.bilibili", com.google.gson.JsonParser.parseString(js("JSON.stringify(biliVideoSong({bvid:'BV1xx411c7mD',title:'<em class=\"keyword\">音乐</em> &amp; 测试',pic:'//i0.hdslb.com/cover.jpg',duration:12,videos:2,owner:{name:'歌手'}}))")).asJsonObject)
        assertEquals("音乐 & 测试", song.title)
        assertEquals(12000L, song.durationMs)
        assertEquals("https://i0.hdslb.com/cover.jpg", PluginJson.artwork(song))
        assertEquals(2, PluginJson.albumRef(song)!!.count)
        assertEquals("undefined", js("biliVideoSong({bvid:'BV1xx411c7mD',title:'单 P',videos:1}).albumRef"))
    }
    @Test fun picksExactLowerOrHighestBySemanticQualityRank() {
        val rows = "[{id:30216},{id:30232},{id:30280},{id:30250},{id:30251}]"
        assertEquals("30251", js("biliChoose($rows,null).id"))
        assertEquals("30280", js("biliChoose($rows,'30280').id"))
        assertEquals("30250", js("biliChoose($rows.slice(0,4),'30251').id"))
        assertEquals("30280", js("biliChoose([{id:30280}],'30216').id"))
    }
    @Test fun riskRefreshesKeysAndBuvidOnceAndNeverLeaksCookieToCdn() {
        val result = js("""
            var calls={play:0,nav:0,spi:0}, saved={wbi:{img:'$img',sub:'$sub',time:Date.now()},buvid:{b3:'old3',b4:'old4'}};
            var storage={get:function(k){return saved[k]||null;},set:function(k,v){saved[k]=v;}};
            var http={get:function(url,headers){
              if(headers['User-Agent']!==BILI_UA || headers.Referer!=='https://www.bilibili.com/' || headers.Origin!=='https://www.bilibili.com')throw new Error('missing headers');
              if(url.indexOf('/finger/spi')>=0){calls.spi++;return {status:200,body:JSON.stringify({code:0,data:{b_3:'new3',b_4:'new4'}})};}
              if(url.indexOf('/nav')>=0){calls.nav++;return {status:200,body:JSON.stringify({code:-101,data:{wbi_img:{img_url:'https://x/$img.png',sub_url:'https://x/$sub.png'}}})};}
              if(url.indexOf('/playurl')>=0){calls.play++;if(!headers.Cookie)throw new Error('missing API cookie');if(calls.play===1)return {status:200,body:'{"code":-352,"message":"risk"}'};
                return {status:200,body:JSON.stringify({code:0,data:{dash:{audio:[{id:30280,baseUrl:'https://cdn.example/audio.m4a',backupUrl:['https://backup.example/audio.m4a']}]}}})};}
              throw new Error('unexpected mocked URL');
            }};
            var source=plugin.getMediaSource({extra:{bvid:'BV1xx411c7mD',cid:1}},'30280');
            JSON.stringify({calls:calls,source:source});
        """.trimIndent())
        val obj = com.google.gson.JsonParser.parseString(result).asJsonObject
        assertEquals(2, obj.getAsJsonObject("calls").get("play").asInt)
        assertEquals(1, obj.getAsJsonObject("calls").get("nav").asInt)
        assertEquals(1, obj.getAsJsonObject("calls").get("spi").asInt)
        val source = PluginJson.source(obj.get("source").toString())
        assertEquals("192K", source.quality!!.label)
        assertFalse(source.headers.containsKey("Cookie"))
        assertEquals(listOf("https://backup.example/audio.m4a"), source.backupUrls)
    }
}
