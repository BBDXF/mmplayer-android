package com.mmplayer.android.plugins

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class PluginAuthScriptTest {
    @Test fun bilibiliEnvCookieEnablesFavoritesAndNeverLeaksCookieToCdnHeaders() {
        val result = PluginScriptHarness.evaluate("music-bilibili.js", "JSON.stringify({categories:plugin.getRecommendCategories(),user:plugin.getUserInfo(),favorites:plugin.recommend(1,'my_favorites'),cdn:biliHeaders(null)})", """
            envData.cookie='SESSDATA=session-secret; bili_jct=csrf-secret; DedeUserID=42';
            storage.get=function(k){return k==='buvid'?{b3:'public3',b4:'public4'}:null;};
            http.get=function(url,headers){
              if(headers.Cookie.indexOf('buvid3=public3')<0 || headers.Cookie.indexOf('SESSDATA=session-secret')<0)throw new Error('cookie merge');
              if(url.indexOf('/nav')>=0)return response({code:0,data:{isLogin:true,mid:42,uname:'测试用户',face:'https://image.example/a',vip:{status:1}}});
              if(url.indexOf('/fav/folder/created/list-all?up_mid=42')>=0)return response({code:0,data:{list:[{id:9,title:'收藏音乐',media_count:2}]}});
              throw new Error('unexpected fixture');
            };
        """.trimIndent())
        val value = JsonParser.parseString(result).asJsonObject
        assertTrue(value.getAsJsonArray("categories").any { it.asJsonObject.get("id").asString == "my_favorites" })
        assertEquals("测试用户", value.getAsJsonObject("user").get("name").asString)
        assertTrue(value.getAsJsonObject("user").get("vip").asBoolean)
        assertEquals("收藏音乐", value.getAsJsonObject("favorites").getAsJsonArray("albums").single().asJsonObject.get("title").asString)
        assertFalse(value.getAsJsonObject("cdn").has("Cookie"))
    }
}