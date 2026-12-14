package com.mmplayer.android.plugins

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

/** Executes the six music-dock sources (ccmixter/wikimedia/jamendo/fma/internetarchive/5sing)
 *  plus the netease-ex mirror variant in the Rhino harness. No network or JNI is used. */
class MusicDockPluginsTest {
    private fun js(asset: String, expression: String, fixture: String = "") = PluginScriptHarness.evaluate(asset, expression, fixture)

    // ---------- ccmixter ----------
    @Test fun ccmixterParsesSearchAndPrefersFlac() {
        val page = PluginJson.page("mm.music.ccmixter", js("music-ccmixter.js", "JSON.stringify(plugin.search('love',1))", """
            http.get=function(url){if(url.indexOf('/api/query?')<0)throw new Error('bad url');return response([{upload_id:1,upload_name:'A flac',user_name:'u1',files:[{download_url:'https://cdn/a.flac',file_format_info:{'default-ext':'flac'},file_rawsize:1000}]},{upload_id:2,upload_name:'B mp3',user_name:'u2',files:[{download_url:'https://cdn/b.mp3',file_format_info:{'default-ext':'mp3'},file_rawsize:900}]}]);};
        """.trimIndent()))
        assertEquals(2, page.items.size)
        assertEquals("A flac", page.items[0].title)
        val flacSource = PluginJson.source(js("music-ccmixter.js", "JSON.stringify(plugin.getMediaSource({extra:{files:[{url:'https://cdn/a.flac',ext:'flac'},{url:'https://cdn/b.mp3',ext:'mp3'}]}}))"))
        assertEquals("https://cdn/a.flac", flacSource.url)
        assertEquals("audio/flac", flacSource.mime)
    }

    // ---------- wikimedia ----------
    @Test fun wikimediaParsesMediaWikiAudioPages() {
        val page = PluginJson.page("mm.music.wikimedia", js("music-wikimedia.js", "JSON.stringify(plugin.search('piano',1))", """
            http.get=function(url){return response({query:{pages:{'95146216':{pageid:95146216,title:'File:12-to-the-light.ogg',index:1,imageinfo:[{url:'https://upload.wikimedia.org/wikipedia/commons/9/9e/12-to-the-light.ogg',mime:'audio/ogg',duration:227,extmetadata:{Artist:{value:'Some Artist'},LicenseShortName:{value:'CC BY 4.0'}}}]}}}});};
        """.trimIndent()))
        assertEquals(1, page.items.size)
        assertEquals("12-to-the-light", page.items.single().title)
        assertEquals("Some Artist", page.items.single().artist)
        val source = PluginJson.source(js("music-wikimedia.js", "JSON.stringify(plugin.getMediaSource({extra:{url:'https://upload.wikimedia.org/wikipedia/commons/9/9e/12-to-the-light.ogg',ext:'ogg'}}))"))
        assertEquals("audio/ogg", source.mime)
    }

    // ---------- jamendo (needs sha1 in harness) ----------
    @Test fun jamendoBuildsSignatureAndParsesStream() {
        val page = PluginJson.page("mm.music.jamendo", js("music-jamendo.js", "JSON.stringify(plugin.search('love',1))", """
            http.get=function(url,headers){if(url.indexOf('/api/search?')<0)throw new Error('bad url');if(typeof headers['x-jam-call']!=='string'||headers['x-jam-call'].indexOf('*')<0)throw new Error('missing signature header');return response([{id:1538710,name:'Love Recycle',duration:245,artist:{name:'ArtistA'},album:{name:'Al'},cover:{big:{size600:'https://c/a.jpg'}}}]);};
        """.trimIndent()))
        assertEquals(1, page.items.size)
        assertEquals("Love Recycle", page.items.single().title)
        val source = PluginJson.source(js("music-jamendo.js", "JSON.stringify(plugin.getMediaSource({id:'1538710'}))", """
            http.get=function(url){if(url.indexOf('/api/tracks?')<0)throw new Error('bad url');return response([{id:1538710,download:{mp3:'https://prod-1.storage.jamendo.com/download/track/1538710/mp32/'},stream:{mp3:'https://prod-1.storage.jamendo.com/stream/track/1538710/mp32/'}}]);};
        """.trimIndent()))
        assertTrue(source.url.startsWith("https://prod-1.storage.jamendo.com"))
        assertEquals("audio/mpeg", source.mime)
    }

    // ---------- fma (HTML scraping) ----------
    @Test fun fmaExtractsInlineJsonAndResolvesFileUrl() {
        val page = PluginJson.page("mm.music.fma", js("music-fma.js", "JSON.stringify(plugin.search('electro',1))",
            "http.get=function(){return {status:200,headers:{},body:'<div data-track-info=\\'{\\\"id\\\":\\\"1\\\",\\\"title\\\":\\\"<em>Electro</em>\\\",\\\"artistName\\\":\\\"Normal Love\\\",\\\"url\\\":\\\"https://freemusicarchive.org/music/Normal_Love/Survival/\\\"}\\'></div>'};};"))
        assertEquals(1, page.items.size)
        assertEquals("Electro", page.items.single().title)
        val source = PluginJson.source(js("music-fma.js", "JSON.stringify(plugin.getMediaSource({extra:{page:'https://freemusicarchive.org/music/Normal_Love/Survival/'}}))",
            "http.get=function(){return {status:200,headers:{},body:'<script>data-track-info=\\'{\\\"id\\\":\\\"1\\\",\\\"fileUrl\\\":\\\"https://files.freemusicarchive.org/storage/a.mp3\\\"}\\'</script>'};};"))
        assertEquals("https://files.freemusicarchive.org/storage/a.mp3", source.url)
        assertEquals("audio/mpeg", source.mime)
    }

    // ---------- internetarchive ----------
    @Test fun internetArchiveExpandsItemIntoTrack() {
        val page = PluginJson.page("mm.music.internetarchive", js("music-internetarchive.js", "JSON.stringify(plugin.search('love',1))", """
            http.get=function(url){if(url.indexOf('advancedsearch.php')>=0)return response({response:{docs:[{identifier:'xyz1',title:'Great Album',creator:'Band'}]}});if(url.indexOf('/metadata/')>=0)return response({files:[{name:'01 Intro.flac',title:'01 Intro',format:'Flac',size:'10000000',length:'03:30'},{name:'02 Next.flac',title:'02 Next',format:'Flac',size:'11000000',length:'04:00'}],metadata:{title:'Great Album',creator:'Band'}});throw new Error('bad url '+url);};
        """.trimIndent()))
        assertEquals(2, page.items.size)
        assertEquals("Great Album · 01 Intro", page.items[0].title)
        val source = PluginJson.source(js("music-internetarchive.js", "JSON.stringify(plugin.getMediaSource({extra:{identifier:'xyz1',file:'01 Intro.flac'}}))"))
        assertEquals("https://archive.org/download/xyz1/01%20Intro.flac", source.url)
        assertEquals("audio/flac", source.mime)
    }

    // ---------- 5sing ----------
    @Test fun fiveSingStripsTagsAndReturnsSqUrl() {
        val page = PluginJson.page("mm.music.5sing", js("music-5sing.js", "JSON.stringify(plugin.search('周杰伦',1))", """
            http.get=function(url){if(url.indexOf('search.5sing.kugou.com/home/json?')<0)throw new Error('bad url');return response({list:[{songId:2104925,songName:'<em class="keyword">周杰伦</em>',singer:'<em class="keyword">傲艺</em>',typeEname:'yc',ext:'mp3',typeName:'原创'}]});};
        """.trimIndent()))
        assertEquals(1, page.items.size)
        assertEquals("周杰伦", page.items.single().title)
        assertEquals("傲艺", page.items.single().artist)
        val source = PluginJson.source(js("music-5sing.js", "JSON.stringify(plugin.getMediaSource({extra:{songId:'2104925',songType:'yc'}}))", """
            http.get=function(){return response({data:{squrl:'https://cdn.5sing.mp3',sqext:'mp3'}});};
        """.trimIndent()))
        assertEquals("https://cdn.5sing.mp3", source.url)
        assertEquals("audio/mpeg", source.mime)
    }

    // ---------- netease-ex: mirror-first lossless ----------
    @Test fun neteaseExTriesMirrorThenFallsBackToOfficial() {
        val mirrored = PluginJson.source(js("music-netease-ex.js", "JSON.stringify(plugin.getMediaSource({id:'5257138'},'lossless'))", """
            http.get=function(url){if(url.indexOf('music-api.gdstudio.xyz/api.php?')<0)throw new Error('expected mirror call');return {status:200,headers:{},body:'{"url":"https://m701.music.126.net/x.flac","br":1619,"size":64579972}'};};
        """.trimIndent()))
        assertEquals("https://m701.music.126.net/x.flac", mirrored.url)
        assertEquals("audio/flac", mirrored.mime)
        assertEquals("无损", mirrored.quality!!.label)

        val official = PluginJson.source(js("music-netease-ex.js", "JSON.stringify(plugin.getMediaSource({id:'5257138'},'lossless'))", """
            http.get=function(url){if(url.indexOf('gdstudio.xyz')>=0)return response({url:'',br:0,size:0});throw new Error('unexpected get '+url);};
            http.post=function(url,body){if(url.indexOf('/api/song/enhance/player/url/v1')>=0)return response({code:200,data:[{id:5257138,code:200,url:'https://music.163.com/play.mp3',level:'lossless',type:'flac'}]});throw new Error('bad post '+url);};
        """.trimIndent()))
        assertEquals("https://music.163.com/play.mp3", official.url)
        assertEquals("audio/flac", official.mime)
    }

    // ---------- kuwo: recommendation (rank categories + rank songs) ----------
    @Test fun kuwoRecommendationBuildsCategoriesAndRankSongs() {
        val cats = PluginJson.categories(js("music-kuwo.js", "JSON.stringify(plugin.getRecommendCategories())", """
            http.get=function(url){if(url.indexOf('wapi.kuwo.cn/api/pc/bang/list')<0)throw new Error('bad url '+url);return response({child:[{id:489922,name:'官方',child:[{id:489927,sourceid:'16',name:'酷我热歌榜'},{id:489929,sourceid:'93',name:'酷我飙升榜'}]}]});};
        """.trimIndent()))
        assertEquals("官方", cats[0].name)
        assertEquals(2, cats[0].children.size)
        assertEquals("16", cats[0].children[0].id)
        assertEquals("酷我热歌榜", cats[0].children[0].name)

        val page = PluginJson.page("mm.music.kuwo", js("music-kuwo.js", "JSON.stringify(plugin.recommend(1,'16'))", """
            http.get=function(url){if(url.indexOf('kbangserver.kuwo.cn/ksong.s?')<0||url.indexOf('id=16')<0)throw new Error('bad url '+url);return {status:200,headers:{},body:'{"num":"300","musiclist":[{"id":"668801544","name":"慌啥子嘛","artist":"赵本山","album":"慌啥子嘛","song_duration":"204","pay":"16711935"},{"id":"567247828","name":"你有没有真的爱过我","artist":"阿图表妹","album":"你有没有真的爱过我","song_duration":"180","pay":"16711935"}]}'};};
        """.trimIndent()))
        assertEquals(2, page.items.size)
        assertEquals("慌啥子嘛", page.items[0].title)
        assertEquals("赵本山", page.items[0].artist)
        assertTrue(page.hasMore)
    }

    // ---------- qqmusic: recommendation (rank categories + rank songs) ----------
    @Test fun qqmusicRecommendationBuildsCategoriesAndRankSongs() {
        val cats = PluginJson.categories(js("music-qqmusic.js", "JSON.stringify(plugin.getRecommendCategories())", """
            http.post=function(url,body){var enc=encodeURIComponent(JSON.stringify(body));if(enc.indexOf('musicToplist.ToplistInfoServer')<0)throw new Error('bad module');return {status:200,headers:{},body:'{"code":0,"req_0":{"code":0,"data":{"group":[{"groupId":0,"groupName":"巅峰榜","toplist":[{"topId":62,"title":"飙升榜"},{"topId":26,"title":"热歌榜"}]}]}}}'};};
            http.get=function(url){if(url.indexOf('pf_song_detail_svr')<0)throw new Error('bad url '+url);return {status:200,headers:{},body:'{"code":0,"req_0":{"code":0,"data":{"track_info":{"mid":"000yg6pd41Ysc5","name":"一眼万年","singer":[{"name":"林俊杰"}],"album":{"mid":"000TuW8h0AH2n4","name":"一眼万年"},"interval":240,"file":{"media_mid":"002Leq512vuozp"}}}}}'};};
        """.trimIndent()))
        assertEquals("巅峰榜", cats[0].name)
        assertEquals(2, cats[0].children.size)
        assertEquals("62", cats[0].children[0].id)
        assertEquals("飙升榜", cats[0].children[0].name)

        val page = PluginJson.page("mm.music.qqmusic", js("music-qqmusic.js", "JSON.stringify(plugin.recommend(1,'62'))", """
            http.get=function(url){if(url.indexOf('ToplistInfoServer')>=0)return {status:200,headers:{},body:'{"code":0,"detail":{"code":0,"data":{"data":{"totalNum":100,"song":[{"songId":764256}]}}}}'};if(url.indexOf('pf_song_detail_svr')>=0)return {status:200,headers:{},body:'{"code":0,"req_0":{"code":0,"data":{"track_info":{"mid":"000yg6pd41Ysc5","name":"一眼万年","singer":[{"name":"林俊杰"}],"album":{"mid":"000TuW8h0AH2n4","name":"一眼万年"},"interval":240,"file":{"media_mid":"002Leq512vuozp"}}}}}'};throw new Error('bad url '+url);};
            http.post=function(url){throw new Error('no post expected');};
        """.trimIndent()))
        assertEquals(1, page.items.size)
        assertEquals("一眼万年", page.items[0].title)
        assertEquals("林俊杰", page.items[0].artist)
    }

    // ---------- All new plugins expose valid metadata ----------
    @Test fun allMusicDockPluginsHaveValidMetadata() {
        val assets = listOf("music-ccmixter.js", "music-wikimedia.js", "music-jamendo.js", "music-fma.js", "music-internetarchive.js", "music-5sing.js", "music-netease-ex.js")
        for (asset in assets) {
            val meta = PluginJson.metadata(js(asset, "JSON.stringify({id:plugin.id,name:plugin.name,version:plugin.version,author:plugin.author,description:plugin.description,type:plugin.type,searchTypes:plugin.searchTypes,userVariables:plugin.userVariables,login:plugin.login,recommend:typeof plugin.recommend==='function',search:typeof plugin.search==='function',getMediaSource:typeof plugin.getMediaSource==='function',getQualities:typeof plugin.getQualities==='function',getAlbumInfo:typeof plugin.getAlbumInfo==='function',getLyric:typeof plugin.getLyric==='function'})"))
            assertEquals(asset + " 应声明为 music", "music", meta.type)
            assertTrue(asset + " 缺 search", "search" in meta.capabilities)
            assertTrue(asset + " 缺 getMediaSource", "getMediaSource" in meta.capabilities)
        }
    }
}
