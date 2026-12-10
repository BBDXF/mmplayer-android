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
    @Test fun yuntingSignatureUsesRawSortedParamsAndNoLeadingAmpersand() {
        assertEquals("E405C40F5D22CDFA3CA62B6ED4F0DC22", js("ytSign({provinceCode:110000,categoryId:0},'1700000000000')"))
        val raw = "name=中 文&timestamp=1700000000000&key=f0fc4c668392f9f9a447e48584c214ee"
        assertEquals(HostCrypto.md5(raw).uppercase(), js("ytSign({name:'中 文'},'1700000000000')"))
        assertEquals(HostCrypto.md5("timestamp=1700000000000&key=f0fc4c668392f9f9a447e48584c214ee").uppercase(), js("ytSign({},'1700000000000')"))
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
    @Test fun groupsSourcesAndUsesProvinceIdsForQingtingCategoryEndpoint() {
        val fixture = """
            http.get=function(url,headers,options){
              if(options.timeoutMs>2500)throw new Error('unbounded catalogue timeout');
              if(url.indexOf('rapi.qtfm.cn/regions')>=0)return response({Success:'ok',Data:[{id:3,title:'北京'}]});
              if(url.indexOf('rapi.qtfm.cn/categories?')>=0)return response({Success:'ok',Data:[{id:442,title:'音乐台'}]});
              if(url.indexOf('/v5/homepage')>=0)return response({ret:0,data:{categories:[{id:1,name:'资讯'}]}});
              if(url.indexOf('/appProvince/')>=0)return response({code:0,data:[{provinceCode:110000,provinceName:'北京'}]});
              if(url.indexOf('/appCategory/')>=0)return response({code:0,data:[{id:2,categoryName:'音乐'}]});
              if(url.indexOf('/categories/3/channels?')>=0)return response({Success:'ok',Data:{items:[{content_id:339,title:'北京广播'}],total:31}});
              throw new Error('unexpected URL');
            };
        """.trimIndent()
        val cats = PluginJson.categories(js("JSON.stringify(plugin.getRecommendCategories())", fixture))
        assertEquals(4, cats.size)
        assertEquals("qt:cid:442", cats.first().firstLeaf().id)
        assertTrue(cats.first().contains("qt:cid:3"))
        assertEquals(31, cats[1].children.count { it.id.startsWith("xm:province:") })
        val page = PluginJson.page("builtin.radio.cn", js("JSON.stringify(plugin.recommend(1,'qt:cid:3'))", fixture))
        assertEquals("北京广播", page.items.single().title)
        assertTrue(page.hasMore)
    }
    @Test fun yuntingRefetchesAtPlayTimeAndChoosesHighLowMultiInOrder() {
        val result = js("""
            nowMs=function(){return 1700000000000;};
            var listed=plugin.recommend(1,'yt:province:0');
            var source=plugin.getMediaSource(listed.items[0]);
            JSON.stringify({calls:calls,source:source});
        """.trimIndent(), """
            var calls=0,cache={};storage.get=function(key){return cache[key]||null;};storage.set=function(key,value){cache[key]=value;};
            http.get=function(url,headers){calls++;if(headers.platformCode!=='WEB'||headers.equipmentId!=='0000'||headers.timestamp!=='1700000000000')throw new Error('signature headers');
              return response({code:0,data:[{contentId:1,title:'中国之声',playUrlHigh:'https://cdn.example/high?key='+calls,playUrlLow:'https://cdn.example/low',playUrlMulti:'https://cdn.example/multi'}]});};
        """.trimIndent())
        val obj = JsonParser.parseString(result).asJsonObject
        assertEquals(2, obj.get("calls").asInt)
        val source = PluginJson.source(obj.get("source").toString())
        assertEquals("https://cdn.example/high?key=2", source.url)
        assertEquals(listOf("https://cdn.example/low", "https://cdn.example/multi", "https://ngcdn001.cnr.cn/live/zgzs/index.m3u8"), source.backupUrls)
    }
    @Test fun unavailableYuntingFallsBackOnlyForOfficialNationalSeeds() {
        val fixture = "http.get=function(){return {status:503,body:'{}'};};"
        val page = PluginJson.page("builtin.radio.cn", js("JSON.stringify(plugin.recommend(1,'yt:province:0'))", fixture))
        assertEquals(listOf("中国之声", "经济之声"), page.items.map { it.title })
        val source = PluginJson.source(js("JSON.stringify(plugin.getMediaSource({title:'经济之声',extra:{source:'yt',stationId:'2',provinceCode:'0'}}))", fixture))
        assertEquals("https://ngcdn002.cnr.cn/live/jjzs/index.m3u8", source.url)
        assertTrue(runCatching { js("plugin.recommend(1,'yt:province:110000')", fixture) }.isFailure)
    }
    @Test fun searchRetriesMirrorsFiltersInvalidRowsAndMergesLocalCache() {
        val fixture = """
            var called=[];
            storage.get=function(key){return key==='radio.local'?[{id:'xm:9',title:'北京音乐',artist:'喜马拉雅 · 北京',album:'节目',live:true,extra:{source:'xm'}}]:null;};
            http.get=function(url,headers){called.push(url);if(headers['User-Agent']!=='AndyPlayer/1.0')throw new Error('UA');
              if(url.indexOf('search.qingting.fm')>=0)return response({errcode:0,data:{data:{docs:[{id:339,title:'北京新闻',cover:'//pic.qtfm.cn/a.jpg',type:'channel_live'}],numFound:31}}});
              if(url.indexOf('de1.api.radio-browser.info')>=0)return {status:503,body:'{}'};
              if(url.indexOf('fi1.api.radio-browser.info')>=0)return response([{stationuuid:'a',name:'北京FM',state:'北京',url_resolved:'https://cdn.example/fm',codec:'AAC'},{stationuuid:'b',name:' ',url:'https://bad.example/'},{stationuuid:'c',name:'电视',url:'https://tv.example/',codec:'H264'}]);
              throw new Error('unexpected URL');
            };
        """.trimIndent()
        val page = PluginJson.page("builtin.radio.cn", js("JSON.stringify(plugin.search('北京',1))", fixture))
        assertEquals(3, page.items.size)
        assertTrue(page.items.all(PluginJson::isLive))
        assertTrue(page.hasMore)
        assertEquals("true", js("plugin.search('北京',1);called[1].indexOf('de1.')>=0&&called[2].indexOf('fi1.')>=0", fixture))
    }
    @Test fun rawHttpStreamIsLiveAndNoDownloadOrQualityCapabilityIsDeclared() {
        val obj = JsonParser.parseString(js("JSON.stringify(plugin.resolveUrl('https://stream.example/live.m3u8'))")).asJsonObject
        val song = PluginJson.song("builtin.radio.cn", obj.getAsJsonObject("song"))
        assertTrue(PluginJson.isLive(song))
        assertEquals("https://stream.example/live.m3u8", PluginJson.source(js("JSON.stringify(plugin.getMediaSource(plugin.resolveUrl('https://stream.example/live.m3u8').song))")).url)
        assertEquals("undefined", js("typeof plugin.getQualities"))
        assertEquals("undefined", js("typeof plugin.getLyric"))
        assertTrue(runCatching { js("plugin.resolveUrl('file:///private/audio.mp3')") }.isFailure)
    }
}
