package com.mmplayer.android.plugins

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class PluginAuthScriptTest {
    @Test fun bilibiliEnvCookieEnablesFavoritesAndNeverAddsCookieToCdnHeaders() {
        val result = PluginScriptHarness.evaluate("bilibili.js", "JSON.stringify({categories:plugin.getRecommendCategories(),user:plugin.getUserInfo(),favorites:plugin.recommend(1,'my_favorites'),cdn:biliHeaders(null)})", """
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
    @Test fun neteaseEnvCookieEnablesDailyAndUserPlaylists() {
        val result = PluginScriptHarness.evaluate("netease.js", "JSON.stringify({categories:plugin.getRecommendCategories(),user:plugin.getUserInfo(),daily:plugin.recommend(1,'daily'),mine:plugin.recommend(1,'my_playlists')})", """
            envData.cookie='MUSIC_U=music-secret; __csrf=csrf-secret; os=custom';
            http.get=function(url,headers){
              if(headers.Cookie.indexOf('MUSIC_U=music-secret')<0 || headers.Cookie.indexOf('os=custom')<0 || headers.Cookie.indexOf('appver=2.9.7')<0)throw new Error('cookie merge');
              if(url.indexOf('/nuser/account/get')>=0)return response({code:200,account:{id:77},profile:{nickname:'网易用户',avatarUrl:'https://image.example/a',vipType:1}});
              if(url.indexOf('/v3/discovery/recommend/songs')>=0)return response({code:200,data:{dailySongs:[{id:1,name:'推荐歌曲',ar:[{name:'歌手'}],al:{}}]}});
              if(url.indexOf('/user/playlist?')>=0)return response({code:200,playlist:[{id:2,name:'我的歌单'}],more:false});
              throw new Error('unexpected fixture');
            };
        """.trimIndent())
        val obj = JsonParser.parseString(result).asJsonObject
        assertTrue(obj.getAsJsonArray("categories").any { it.asJsonObject.get("id").asString == "daily" })
        assertEquals("网易用户", obj.getAsJsonObject("user").get("name").asString)
        assertEquals("推荐歌曲", obj.getAsJsonObject("daily").getAsJsonArray("items").single().asJsonObject.get("title").asString)
        assertEquals("我的歌单", obj.getAsJsonObject("mine").getAsJsonArray("albums").single().asJsonObject.get("title").asString)
    }
    @Test fun configHookAndLiveEnvClearLoginWithoutRestart() {
        val result = PluginScriptHarness.evaluate("netease.js", """
            plugin.getUserInfo();envData={};plugin.onConfigChanged();
            JSON.stringify({info:plugin.getUserInfo(),categories:plugin.getRecommendCategories(),env:env.getAll()});
        """.trimIndent(), """
            envData.cookie='MUSIC_U=music-secret';
            http.get=function(url,headers){return headers.Cookie.indexOf('MUSIC_U=')>=0?response({code:200,account:{id:1},profile:{nickname:'登录用户'}}):response({code:200,account:null,profile:null});};
        """.trimIndent())
        val obj = JsonParser.parseString(result).asJsonObject
        assertTrue(obj.get("info").isJsonNull)
        assertFalse(obj.getAsJsonArray("categories").any { it.asJsonObject.get("id").asString == "daily" })
        assertEquals(0, obj.getAsJsonObject("env").size())
    }
    @Test fun qqUsesAuthenticatedSearchOnlyWhenCookieIsPresent() {
        val fixture = """
            var posts=0,gets=0;
            http.post=function(url,body,headers){posts++;if(headers.Cookie!=='qq-session=secret-token')throw new Error('missing cookie');return response({code:0,req:{code:0,data:{body:{song:{list:[]}}}}});};
            http.get=function(){gets++;return response({code:0,data:{song:{list:[]}}});};
        """.trimIndent()
        assertEquals("0:1", PluginScriptHarness.evaluate("lyrics_qq.js", "qqSearch('title');posts+':'+gets", fixture))
        assertEquals("1:0", PluginScriptHarness.evaluate("lyrics_qq.js", "envData.cookie='qq-session=secret-token';qqSearch('title');posts+':'+gets", fixture))
    }
}
