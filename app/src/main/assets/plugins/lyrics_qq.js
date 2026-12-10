var QL_HEADERS={'User-Agent':'Mozilla/5.0',Referer:'https://y.qq.com/','Content-Type':'application/json'};
function qqHeaders(){var headers={};Object.keys(QL_HEADERS).forEach(function(k){headers[k]=QL_HEADERS[k];});var cookie=configTools.mergeCookies('',env.get('cookie'));if(cookie)headers.Cookie=cookie;return headers;}
function qqParse(value){return lyricTools.parseJson(value);}
function qqEntities(value){return lyricTools.entities(value);}
function qqLyricText(value){var text=qqEntities(value);if(!/\[\d+:\d/.test(text)&&/^[A-Za-z0-9+/=\r\n]+$/.test(text))try{text=util.base64Decode(text);}catch(ignore){}return text;}
function qqCandidates(list){return (list||[]).map(function(s){return {id:String(s.mid||s.songmid||''),title:qqEntities(s.name||s.songname),artist:(s.singer||[]).map(function(a){return a.name;}).join('/'),durationMs:Number(s.interval||0)*1000};});}
function qqSearch(query){
  if(env.get('cookie'))try{var response=http.post('https://u.y.qq.com/cgi-bin/musicu.fcg',{comm:{ct:'19',cv:'1859',uin:'0'},req:{module:'music.search.SearchCgiService',method:'DoSearchForQQMusicDesktop',param:{grp:1,num_per_page:20,page_num:1,query:query,search_type:0}}},qqHeaders());
    if(response.status!==200)throw new Error('HTTP '+response.status);var data=qqParse(response.body);if(data.code!==0||!data.req||data.req.code!==0)throw new Error('QQ 搜索接口错误');var body=data.req.data&&data.req.data.body;return qqCandidates(body&&body.song&&body.song.list);
  }catch(error){console.warn('QQ 搜索降级',String(error));}
  var fallback=http.get('https://c.y.qq.com/soso/fcgi-bin/client_search_cp?w='+encodeURIComponent(query)+'&p=1&n=20&format=json',qqHeaders());if(fallback.status!==200)throw new Error('QQ 歌词搜索 HTTP '+fallback.status);var value=qqParse(fallback.body);if(value.code!==0)throw new Error('QQ 歌词搜索接口不可用');return qqCandidates(value.data&&value.data.song&&value.data.song.list);
}
function qqLyric(mid){
  var response=http.get('https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid='+encodeURIComponent(mid)+'&format=json&nobase64=1&g_tk=5381&inCharset=utf8&outCharset=utf-8',qqHeaders());
  if(response.status!==200)throw new Error('QQ 歌词 HTTP '+response.status);var data=qqParse(response.body);if(data.code!==0)throw new Error('QQ 歌词接口 '+data.code);return lyricTools.merge(qqLyricText(data.lyric),qqLyricText(data.trans));
}
var plugin={id:'builtin.lyrics.qq',name:'QQ 音乐歌词',version:'2.0.0',author:'AndyPlayer',type:'lyrics',userVariables:[{key:'cookie',name:'QQ 音乐 Cookie',hint:'粘贴浏览器 Cookie（用于 musicu 登录搜索）',secret:true,multiline:true}],onConfigChanged:function(){},
  searchLyrics:function(query){return qqSearch(query.keyword).filter(function(c){return !!c.id;});},
  getLyricById:function(id){return qqLyric(id);}
};
