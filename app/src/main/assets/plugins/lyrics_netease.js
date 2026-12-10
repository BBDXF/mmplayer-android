var NL_HEADERS={'User-Agent':'Mozilla/5.0',Referer:'https://music.163.com/','Content-Type':'application/x-www-form-urlencoded',Cookie:'os=pc; appver=2.9.7; NMTID=0'};
function nlRequest(path,form){var response=form?http.post('https://music.163.com'+path,Object.keys(form).map(function(k){return encodeURIComponent(k)+'='+encodeURIComponent(String(form[k]));}).join('&'),NL_HEADERS):http.get('https://music.163.com'+path,NL_HEADERS);if(response.status!==200)throw new Error('网易云歌词 HTTP '+response.status);var data=JSON.parse(response.body);if(data.code!==200)throw new Error('网易云歌词 '+data.code+'：'+(data.message||'接口不可用'));return data;}
function nlCandidates(query){var songs=(nlRequest('/api/search/get',{s:query,type:1,limit:20}).result||{}).songs||[];return songs.map(function(s){return {id:String(s.id),title:s.name,artist:(s.ar||s.artists||[]).map(function(a){return a.name;}).join('/'),durationMs:Number(s.dt||s.duration||0)};});}
function nlLyric(id){var data=nlRequest('/api/song/lyric?id='+encodeURIComponent(id)+'&lv=1&kv=1&tv=-1');return lyricTools.merge(data.lrc&&data.lrc.lyric,data.tlyric&&data.tlyric.lyric);}
var plugin={id:'builtin.lyrics.netease',name:'网易云歌词',version:'2.0.0',author:'AndyPlayer',type:'lyrics',
  searchLyrics:function(query){return nlCandidates(query.keyword);},
  getLyricById:function(id){return nlLyric(id);}
};
