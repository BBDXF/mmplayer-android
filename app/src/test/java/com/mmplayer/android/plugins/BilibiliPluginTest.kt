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
            val script = javaClass.classLoader!!.getResourceAsStream("plugins/music-bilibili.js")!!.bufferedReader().use { it.readText() }
            context.evaluateString(scope, script, "music-bilibili.js", 1, null)
            return Context.toString(context.evaluateString(scope, expression, "test", 1, null))
        } finally { Context.exit() }
    }
    private val img = "7cd084941338484aae1ad9425b84077c"
    private val sub = "4932caff0ff746eab6f01bf08b70ac45"
    @Test fun knownWbiVectorWithHostMd5() {
        assertEquals("ea1db124af3c7062474693fa704f4ff8", js("biliMixin('$img','$sub')"))
        assertEquals("bar=514&baz=1919810&foo=114&wts=1702204169&w_rid=6149fdadf571698ca7e6a567265cd0ee",
            js("biliSign({foo:114,bar:514,baz:1919810},'$img','$sub',1702204169)"))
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