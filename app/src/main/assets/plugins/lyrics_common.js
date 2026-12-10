// Shared ES5 parsing helpers injected by AndyPlayer before each plugin; no network at initialization.
// Candidate matching/scoring is done by the host (LyricMatcher.kt), not here.
var lyricTools = (function() {
  function entities(value) {
    var text=String(value||''), named={amp:'&',quot:'"',apos:"'",lt:'<',gt:'>',nbsp:' '};
    for(var pass=0;pass<2;pass++)text=text.replace(/&(#x[0-9a-f]+|#\d+|amp|quot|apos|lt|gt|nbsp);/gi,function(all,key){
      if(key.charAt(0)==='#'){var n=key.charAt(1).toLowerCase()==='x'?parseInt(key.slice(2),16):parseInt(key.slice(1),10);if(!isFinite(n)||n<0||n>1114111)return all;if(n<=65535)return String.fromCharCode(n);n-=65536;return String.fromCharCode(55296+(n>>10),56320+(n&1023));}
      return named[key.toLowerCase()];
    });
    return text;
  }
  function parseJson(value) {
    var text=String(value||'').replace(/^\uFEFF/,'').trim();
    if(text.charAt(0)!=='{'&&text.charAt(0)!=='['){var match=text.match(/^[\w.$]+\s*\(\s*([\s\S]*)\s*\)\s*;?$/);if(!match)throw new Error('非 JSON/JSONP 响应');text=match[1];}
    return JSON.parse(text);
  }
  function stamp(ms) {
    ms=Math.max(0,Math.round(ms));var minutes=Math.floor(ms/60000),seconds=Math.floor(ms/1000)%60,fraction=ms%1000;
    return '['+('0'+minutes).slice(-Math.max(2,String(minutes).length))+':'+('0'+seconds).slice(-2)+'.'+('00'+fraction).slice(-3)+']';
  }
  function parseLrc(text) {
    var offset=0, all=String(text||''), offsetRe=/\[offset:([+-]?\d+)\]/gi, offsetMatch;
    while((offsetMatch=offsetRe.exec(all)))offset=Number(offsetMatch[1]);
    var records=[];
    all.split(/\r?\n/).forEach(function(line){
      var re=/\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?\]/g, match, times=[],end=0;
      while((match=re.exec(line))){if(Number(match[2])>=60)continue;var fraction=String(match[3]||'');while(fraction.length<3)fraction+='0';times.push(Math.max(0,Number(match[1])*60000+Number(match[2])*1000+Number(fraction)+offset));end=re.lastIndex;}
      var content=line.slice(end).trim();times.forEach(function(time){records.push({time:time,text:content});});
    });
    return records.sort(function(a,b){return a.time-b.time;});
  }
  function merge(main,translation) {
    var originals=parseLrc(entities(main)), translated=parseLrc(entities(translation));
    if(!originals.length)return null;
    var used={}, lines=[];
    originals.forEach(function(line){
      lines.push(stamp(line.time)+line.text);
      var nearest=-1,diff=251;
      translated.forEach(function(t,index){var delta=Math.abs(t.time-line.time);if(!used[index]&&t.text&&delta<diff){nearest=index;diff=delta;}});
      if(nearest>=0){used[nearest]=true;if(translated[nearest].text!==line.text)lines.push(stamp(line.time)+translated[nearest].text);}
    });
    return lines.join('\n');
  }
  function pseudoJson(value) {
    var text=String(value||'').trim(), output='',i=0;
    while(i<text.length){
      var quote=text.charAt(i);
      if(quote==='\''||quote==='"'){
        i++;var str='',closed=false;
        while(i<text.length){var c=text.charAt(i++);if(c===quote){closed=true;break;}if(c==='\\'){
          if(i>=text.length)throw new Error('不完整的转义');var escaped=text.charAt(i++), map={n:'\n',r:'\r',t:'\t',b:'\b',f:'\f'};
          if(escaped==='u'){var hex=text.slice(i,i+4);if(!/^[0-9a-f]{4}$/i.test(hex))throw new Error('无效 Unicode 转义');str+=String.fromCharCode(parseInt(hex,16));i+=4;}else str+=Object.prototype.hasOwnProperty.call(map,escaped)?map[escaped]:escaped;
        }else str+=c;}
        if(!closed)throw new Error('不完整的字符串');output+=JSON.stringify(str);
      }else {
        var bare=text.slice(i).match(/^([A-Za-z_][A-Za-z0-9_]*)\s*:/);
        if(bare){output+=JSON.stringify(bare[1])+':';i+=bare[0].length;}else {output+=quote;i++;}
      }
    }
    return JSON.parse(output);
  }
  function kuwoLrc(list) {
    return (list||[]).map(function(line){var seconds=Number(line.time);if(!isFinite(seconds)||seconds<0)return '';return entities(line.lineLyric||line.line_lyric||line.text||'').split(/\r?\n/).map(function(part){return stamp(seconds*1000)+part;}).join('\n');}).filter(function(line){return !!line;}).join('\n');
  }
  return {entities:entities,parseJson:parseJson,pseudoJson:pseudoJson,stamp:stamp,parseLrc:parseLrc,merge:merge,kuwoLrc:kuwoLrc};
})();
