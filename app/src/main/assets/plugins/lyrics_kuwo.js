var KL_HEADERS={'User-Agent':'Mozilla/5.0',Referer:'https://www.kuwo.cn/'};
function kuwoParse(value){return lyricTools.pseudoJson(value);}
function kuwoCandidates(query){
  var url='https://search.kuwo.cn/r.s?client=kt&all='+encodeURIComponent(query)+'&pn=0&rn=20&vipver=1&newver=1&ft=music&cluster=0&strategy=2012&encoding=utf8&rformat=json&mobi=1';
  var response=http.get(url,KL_HEADERS);if(response.status!==200)throw new Error('酷我搜索 HTTP '+response.status);var data=kuwoParse(response.body);
  return (data.abslist||[]).map(function(s){return {id:String(s.MUSICRID||s.DC_TARGETID||'').replace(/^MUSIC_/,''),title:lyricTools.entities(s.SONGNAME||s.NAME),artist:lyricTools.entities(s.ARTIST),durationMs:Number(s.DURATION||0)*1000};});
}
function kuwoLrc(list){return lyricTools.kuwoLrc(list);}
function kuwoGetLyric(id){
  // Live-verified 2026-10-31: openapi returns code=200 + data.lrclist; newh5 returns status=301.
  var urls=['https://kuwo.cn/openapi/v1/www/lyric/getlyric?musicId=','https://www.kuwo.cn/openapi/v1/www/lyric/getlyric?musicId=','https://m.kuwo.cn/newh5/singles/songinfoandlrc?musicId='];
  var last='';
  for(var i=0;i<urls.length;i++)try{
    var response=http.get(urls[i]+encodeURIComponent(id),KL_HEADERS);if(response.status!==200)throw new Error('HTTP '+response.status);var value=lyricTools.parseJson(response.body);
    var code=value.code===undefined?value.status:value.code;if(Number(code)!==200)throw new Error('接口状态 '+code);
    var data=value.data||{}, text=typeof data.lyric==='string'?lyricTools.entities(data.lyric):kuwoLrc(data.lrclist||[]);
    if(lyricTools.parseLrc(text).length)return text;
    if(data.lrclist&&data.lrclist.length===0)return null;
    throw new Error('没有可识别的歌词数据');
  }catch(error){last=String(error);console.warn('酷我歌词接口失败',last);}
  throw new Error('酷我歌词当前接口不可用：'+last);
}
var plugin={id:'builtin.lyrics.kuwo',name:'酷我歌词',version:'2.0.0',author:'AndyPlayer',type:'lyrics',
  searchLyrics:function(query){return kuwoCandidates(query.keyword).filter(function(c){return !!c.id;});},
  getLyricById:function(id){return kuwoGetLyric(id);}
};
