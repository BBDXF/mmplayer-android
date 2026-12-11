# mmplayer-android 插件 API

插件契约继承 andyplayer 插件格式，宿主对齐桌面 mmplayer：音乐/歌词来源脚本在 QuickJS 沙箱里运行，主机负责验证、调用、评分与加密配置。

## 格式与安装

插件是 UTF-8 编码的单个 `.js` 文件（最大 1 MB），定义全局 `plugin` 对象。两条安装路径：设置 →「导入 .js 插件」（SAF 选择文件）与设置 → 网络 →「安装插件」（粘贴 URL）。导入前宿主在临时独立上下文执行一次脚本，验证元数据及所需方法——music 需 `search` + `getMediaSource`，lyrics 需 `searchLyrics` + `getLyricById`——再复制到应用私有 `filesDir/plugins/<id>.js`，默认启用。同 id 导入会替换旧版本；删除后歌单中的来源数据保留，重新安装相同 id 可继续解析。

URL 安装（`installFromUrl`）只接受 HTTP/HTTPS：`github.com/<owner>/<repo>/blob/<ref>/<path>` 链接自动改写为 `raw.githubusercontent.com` 直链，raw/gist 链接原样通过；下载 30 秒超时、同样限 1 MB、去 BOM，之后走与 SAF 导入完全相同的验证与落盘。

APK 不再捆绑任何插件脚本——宿主是纯求值器，`assets/plugins/` 目录整体移除，连两个公共库（`lyrics_common.js`/`config_common.js`）也只作为 JVM 测试 fixture 存在（桌面策略：发行版不带插件），参考源是 mmplayer 仓库的 `dev-plugin` 分支（`plugins/<name>.js`），由用户手动导入。导入路径两条：SAF 选择 `.js` 文件（如上），或「安装插件」对话框粘贴 URL——每行一个地址即可批量安装，逐个安装并汇总成功/失败。仓库内 `src/test/resources/plugins/` 保留一套脚本（含 example_music.js / example_lyrics.js 示例与两个公共库），仅供 JVM Rhino 测试，不打包进 APK。

旧版遗留：v0.1.1-pre.2 及更早的安装以 `builtin.*` 条目（哔哩哔哩、网易云、国内电台、三个歌词来源）播种，其 filesDir 副本由旧宿主写入、依赖宿主的 JS 注入；更新后脚本仍能求值（对公共库的引用都在函数体内），但搜索/播放/取歌词时抛 ReferenceError、错误进插件日志；条目留在注册表中显示「内置」标记、和其他插件一样可删除——删除后从 dev-plugin 分支重新导入对应的 `mm.*` 脚本即可，无自动迁移。（`builtin.radio.cn` 不引用公共库，继续工作。）

```js
var plugin = {
  id: 'my.music',       // 必填：字母/数字开头，其余可用 . _ -，最长 80；禁止路径分隔符
  name: '我的音乐',     // 必填：非空，最长 100
  version: '1.0.0',     // 必填：非空，最长 40，不强制 semver
  author: '作者',       // 可选
  description: '一段说明', // 可选：来源是什么、怎么配置 Cookie 等；宿主 trim 后非空才保留，插件详情页展示
  type: 'music',        // 必填：music 或 lyrics
  // 对应类型的方法见下文
};
```

注册表另存 `metadata_schema` 版本号（当前 5）。启动时低于 5 的旧导入会对已启用插件重新执行元数据脚本，刷新 capabilities、searchTypes、userVariables、description 等（不执行已禁用插件的脚本），然后升到 5。

运行引擎：`wang.harlon.quickjs:wrapper-android:3.2.3`。每个插件有独立 QuickJS 上下文与专属单线程执行器。所有 Java↔JS 主机调用只跨桥传 JSON 字符串；主机包装函数把字符串还原为普通 JS 对象。插件可保留上下文内状态，跨进程状态请用 `storage`。

**所有 API 都是同步调用，不支持 Promise、async/await、定时器或异步回调。** 返回值必须可 JSON 序列化，不得返回 undefined、循环对象、原生对象。单次调用包括执行器排队、脚本初始化和 HTTP 等待，最多 15 秒；单结果最多 3 MB；JS 堆限制 32 MB、栈 1 MB、列表单页最多 500 项。错误显示在界面并写入插件日志。

## 音乐插件

### 歌曲结构

```js
{
  id: 'provider-song-id',  // 必填，非空字符串，最长 500，插件内稳定唯一
  title: '歌曲名称',        // 必填，非空字符串，最长 500
  artist: '歌手',           // 缺失/空白回退为「未知歌手」
  album: '专辑',            // 可选，默认空字符串
  artwork: 'https://...',   // 可选，供媒体元数据/系统媒体界面使用
  duration: 123456,         // 可选，单位毫秒，未知为 0
  extra: { any: 'JSON' }    // 可选，任意 JSON，用于解析/下载，如远端 id、播放线路信息
}
```

主机将完整原始歌曲 JSON 存入 `Song.sourceJson`，并设置 `Song.isOnline=true`、`pluginId=<插件 id>`；数据库 id 由插件 id 和远端歌曲 id 组合，不以临时 URL 作为身份。歌单、持久队列均保存来源，不把首次解析 URL 固定下来。不要在 `extra` 放置长期密码；私有应用数据及来源 JSON 并非加密保险箱。

### `recommend(page)`

页码从 **1** 开始，返回：

```js
{ items: [/* 歌曲对象 */], hasMore: true }
```

`hasMore` 为 false 时在线页不再显示加载更多；主机按稳定歌曲 id 去重。

### `search(keyword, page)`

参数为关键词字符串与从 1 开始的页码，返回同上。在线页关键词留空调用推荐，否则调用搜索。

### `getMediaSource(song)`

接收上面完整的原始歌曲对象（含 `extra`），返回：

```js
{ url: 'https://example.org/audio.mp3', headers: { Referer: 'https://example.org/', Authorization: 'Bearer ...' } }
```

仅接受 HTTP/HTTPS URL。插件应在每次调用时获取有效地址，不要缓存已失效的签名 URL。

播放器使用延迟 `MediaSource`：准备当前/将播放的在线媒体项时解析，再根据最终 URL 选择普通音频或 HLS。每个歌曲拥有自己的 OkHttp DataSource 工厂，headers 应用于其清单和 HLS 分段，不会混到另一首歌。暂停后从 UI、系统通知或系统控制器恢复播放会重建当前在线项并再次解析，保留播放位置。首次恢复持久队列需要准备媒体，因此暂停状态恢复也可能进行网络解析。

### 完整最小音乐示例

```js
var songs = [{
  id: 'test', title: '公开测试音频', artist: '测试媒体',
  extra: { url: 'https://storage.googleapis.com/exoplayer-test-media-0/play.mp3' }
}];
var plugin = {
  id: 'my.test.music', name: '测试音乐', version: '1.0', type: 'music',
  recommend: function(page) { return {items: page === 1 ? songs : [], hasMore: false}; },
  search: function(keyword, page) {
    return {items: page === 1 ? songs.filter(function(s) {
      return (s.title + ' ' + s.artist).indexOf(keyword) >= 0;
    }) : [], hasMore: false};
  },
  getMediaSource: function(song) { return {url: song.extra.url, headers: {}}; }
};
```

示例脚本 `example_music.js` 与 `example_lyrics.js` 在 `src/test/resources/plugins/`，仅供 JVM 测试（不随 APK 分发，需要时可手动导入）。公开测试地址由第三方维护，可随时失效；示例仅供验证，不是音乐版权授权服务。

## 可选扩展：分类、专辑与音质

以下新增函数全部可选，旧插件的双参数 `search`、单参数 `getMediaSource` 等仍可使用（JS 会忽略额外参数）。主机按实际存在的函数生成 `plugin.capabilities` 字符串数组，不信任脚本自行声明的能力。例如：

```js
// 主机派生的只读约定值（插件不要修改）
['recommend', 'search', 'getRecommendCategories', 'getAlbumInfo', 'resolveUrl',
 'getQualities', 'getMediaSource', 'getLyric', 'searchLyrics', 'getLyricById',
 'getUserInfo', 'onConfigChanged']
```

在线页的推荐/搜索/打开链接按对应函数显示；搜索切换依据可选 searchTypes（song/album/playlist），未声明的旧插件在具有 getAlbumInfo 时默认为 song/album，否则为 song。函数如下：

```js
getRecommendCategories() // -> [{id:'music', name:'音乐排行'}, ...]
recommend(page, categoryId) // -> {items:[song], hasMore:false}；没有分类函数时 categoryId 可空
search(keyword, page, type) // type: 'song'（默认）、'album' 或 'playlist'
// song: {items:[song],hasMore}; album/playlist: {items:[album],hasMore}

getAlbumInfo(album, page) // -> {album:更新后的专辑, items:[song], hasMore:false}
resolveUrl(text)         // -> {kind:'song',song:{...}} 或 {kind:'album',album:{...}}
getQualities(song)      // -> [{id:'30280',label:'192K'}, ...]
getMediaSource(song, qualityId) // qualityId 缺省/null 表示最高可用
// -> {url,headers?,quality:{id,label}?,backupUrls:['https://备用地址',...]?}
```

推荐分类必须有非空 id/name。所有页码从 1 开始，返回 album 的 id/title 必须非空。

### 专辑对象

```js
{
  id: 'video:BV1xx411c7mD', // 插件内稳定 id，必填
  title: '视频分 P 专辑',   // 必填
  artist: 'UP 主',         // 可选
  artwork: 'https://...',  // 可选
  description: '说明',     // 可选
  count: 20,              // 可选，0 表示未知
  extra: {kind:'video',bvid:'BV1xx411c7mD'} // 可选，任意 JSON，详情函数会原样收到
}
```

歌曲可附带 `albumRef: album`，统一歌曲菜单提供「打开专辑」。例如 multi-P 视频的每个 P 为歌曲，albumRef 指向父视频；已知单 P 视频仍是普通歌曲。专辑详情支持封面/名称/作者/数量、分页及「播放全部 / 添加全部到歌单 / 下载全部」，批量操作先读取剩余页再执行，错误时不悄悄只操作已加载的一部分。

为支持 UP 主页的「合集目录」，详情结果还允许可选 `albums:[album]` 子目录，同时 `items` 可为空；主机显示子专辑入口，此时需先打开具体合集才可批量处理歌曲。这是可忽略的向后兼容扩展。

### 音质与备用地址

音质 id 是字符串，label 是用户可读名称。`getQualities` 应返回当前账户/地区/歌曲真正可用的音质；不要把会员专属音质伪装成可用。请求音质不可用时由插件选择合适降级并在结果 quality 中返回实际音质。

主机每个插件保存默认音质（初始「最高可用」）。设置页可从已查询列表选择或输入音质 id；在线歌曲/播放器的音质菜单可逐项选择，并可勾选「设为此插件默认音质」。getMediaSource 的音质参数按 **显式选择 > 歌曲 `_mmQualityId` 覆盖 > 插件默认** 解析；`highest` 或空表示插件默认，此时不带第二参数，菜单首项即清除偏好。当前歌曲切换时保留当前位置、播放/暂停状态、随机实际顺序和循环模式；非当前歌曲选择音质后播放。队列中的逐项选择记录在主机保留字段 `_mmQualityId`，随持久队列保存，传给插件前会移除该字段。不会在调用接口参数中篡改插件原有 extra。

播放器显示 getMediaSource 返回的实际 quality.label，而不是仅显示用户请求值。每次准备/重新开始播放都会获得新地址；从已缓冲的长暂停状态恢复也会重新解析。HTTP DataSource 在主媒体 URL 返回 403/404 时按序尝试最多 8 个 backupUrls，保留 Range/偏移和本歌曲的 headers；其他网络错误按 Media3 常规错误流程处理，不无限重试。此机制针对主音频 URL/HLS 主清单，不承诺重写任意 HLS 分段路径。

下载使用**插件默认音质**，而不是临时逐项覆盖；下载 HTTP 403/404 同样尝试备用地址。音频 MP4（及 CDN 标为 video/mp4 的音频 MP4）保存为 `.m4a`，FLAC 为 `.flac`，raw `audio/ec-3` 为 `.eac3`。`.m4s` 音频资源按 MP4 容器命名 `.m4a`。DURL 降级资源可能含视频轨，主机不做本地分离/转码。

## 内置哔哩哔哩插件

哔哩哔哩不再随 APK 捆绑：脚本经 mmplayer `dev-plugin` 分支（`plugins/bilibili.js`，id `mm.bilibili`）分发，由用户按 URL（单个或批量，设置 → 插件）或 SAF 文件导入；仓库内 `src/test/resources/plugins/bilibili.js` 副本仅供 JVM Rhino 测试。旧安装保留的内置条目 id 为 `builtin.bilibili`，留在私有插件目录并显示「内置」标记，但其脚本副本依赖旧宿主注入的 `configTools`，更新后搜索/播放时报未定义——删除并重新导入 `mm.bilibili`（见「格式与安装」）。接口实现参考 [AprDeci/bili-music](https://github.com/AprDeci/bili-music) 的公开接口流程，采用本项目独立 ES5 实现。

- 推荐：「音乐排行」先请求 ranking/v2（rid=1003），失败降级旧 region（rid=3），再次失败降级热门；「热门」使用 popular，分页 20 项。
- 单曲/视频专辑搜索：WBI search/type，order=totalrank；移除标题 HTML 高亮、补全协议相对封面、识别秒数/分秒时长。专辑搜索中输入 `mid:数字` 或 UP 主页 URL 可以列出 UP 合集。
- 打开链接：完整 BV 号/视频 URL、收藏夹数字 media_id、`ml123`、favlist?fid=123、`space.bilibili.com/{mid}/channel/collectiondetail?sid=X`、`.../lists/X?type=season`、UP 主页。暂不支持 b23 短链和需要登录的私密收藏夹。
- Multi-P 视频详情使用 view/pages；UP 合集目录使用 WBI seasons_series_list，具体合集使用 WBI seasons_archives_list；收藏夹使用 fav/resource/list，仅保留 type==2 的有效视频。
- 播放使用 view 查缺失 cid 后调用 WBI player/playurl（fnval=4048、fnver=0、fourk=1）。支持普通 DASH 音频、FLAC、Dolby，缺省最高可用；按语义音质等级选择准确值或不高于请求的最高可用值，再回退到最高。没有 DASH 时用首个 durl。
- 音质：30216=64K、30232=132K、30280=192K、30250=杜比全景声、30251=Hi-Res无损。无登录/大会员时高级音质通常不可用；杜比解码也依赖设备。
- API 使用固定 Chrome 131 桌面 UA + Referer + Origin 和持久 buvid3/buvid4。SPI 从 data.b_3/b_4 获取；API Cookie 不发送给 CDN。CDN 保留 UA/Referer/Origin。
- WBI 密钥来自 nav 的 wbi_img 文件名；nav code=-101 但含有效 wbi_img 仍接受。密钥缓存 6 小时。签名加入秒级 wts、丢弃输入 wts/w_rid、排序、剔除 `[!'()*]` 后编码，以 mixinKey 的前 32 字符 MD5。-352/-403 或 HTTP 403 刷新 buvid/WBI 并仅重试一次。
- 正常使用主机 `crypto.md5`；脚本保留独立 ES5 MD5 回退，以便其他兼容主机使用。

这些是第三方非稳定公开接口，可能遇到 412/403/-352 风控、验证码、地区/版权限制、API 字段变动和资源下架。插件不会绕过会员、登录或版权权限；错误会显示在界面/插件日志。频繁翻页、批量解析或下载可能触发限制，请适度使用。

## 主机加密工具

`crypto` 全家 11 个函数，全部同步、UTF-8 输入，镜像桌面宿主（mod_plugin.cpp 的 js_md5 / js_sha / js_hmac_sha / js_aes / js_rsa / js_rand_hex）：

```js
crypto.md5('abc')        // 小写 32 位 hex：900150983cd24fb0d6963f7d28e17f72
crypto.hmacMd5('Jefe', 'what do ya want for nothing?') // RFC2202 向量
crypto.sha1(text, enc?)      crypto.sha256(text, enc?)      crypto.sha512(text, enc?)
crypto.hmacSha1(key, message, enc?)   crypto.hmacSha256(key, message, enc?)
// enc 只接受 'hex'（缺省）或 'base64'，其他值抛错；HMAC 空 key 按一个零字节处理
crypto.aesEncrypt(data, key, opts?)   crypto.aesDecrypt(data, key, opts?)
crypto.rsaNoPadEncrypt(dataHex, modulusHex, exponentHex)
crypto.randomHex(nBytes)   // SecureRandom，1..1024 字节 → 小写 hex
```

- **AES**：key 字节数决定 128/192/256 位（必须 16/24/32）。`opts`：`mode` `'cbc'`（缺省，需 16 字节 `iv`）或 `'ecb'`；`padding` `'pkcs7'`（缺省）或 `'none'`（输入须为 16 的倍数）；`inEnc`/`keyEnc`/`ivEnc` `'utf8'`（缺省）/`'hex'`/`'base64'`；`outEnc` `'hex'`/`'base64'`（加密缺省 base64，解密缺省 utf8 字符串）。坏 key/iv/填充抛错，错误消息与桌面 C++ 一致。
- **RSA**：教科书式 `data^e mod n`，无填充，输入全 hex（可带 `0x` 前缀）；modulus ≤ 4096 位且大于 data，输出左补零到 modulus 字节长度。
- MD5 / HMAC-MD5 用于公开 API 签名兼容，不适用于安全密码存储。JVM 测试用 Rhino 执行实际插件脚本（`src/test/resources/plugins/`）验证这些实现（见「共享脚本与测试宿主」）。

## 歌词插件

`type: 'lyrics'` 只需提供两个方法：插件负责搜索和取词，**评分与选择由主机统一完成**（跨来源择优）。

```js
searchLyrics({keyword, title, artist, durationMs}) // -> [{id, title, artist, album?, durationMs?}]，原样返回候选，不要自行过滤或排序
getLyricById(id)                                   // -> 标准 LRC 字符串（可含译文行）或 null
```

- `keyword` 由主机生成，依次为「歌名 歌手」「歌名」「原始标题」；`title`/`artist` 是**清洗后**的值（去掉「完整版 / 无损 / MV」等宣传词，从「周传雄 《黄昏》」这类标题拆出歌名和歌手），仅供参考。
- `id` 一律按字符串处理（数字会被转换）；每次最多取前 50 个候选，缺少 id 的条目被忽略。
- 网络或接口错误请直接抛出：主机据此区分「出错」与「确实没有歌词」（后者才会记录未命中）。

**查找顺序**：用户在播放页手动指定的歌词（或「不显示歌词」）→ 本地同名 `.lrc` → 内嵌 USLT/ULT 标签（含 FLAC VORBIS_COMMENT 层）→ 在线来源音乐插件自己的 getLyric（按歌曲 id，如网易云，独立缓存文件）→ 通用缓存 → 歌词插件。直播歌曲不查歌词。「重新自动匹配」绕过 .lrc、内嵌与缓存。对歌词插件：

1. 按关键词顺序，**并行**调用所有启用歌词插件的 `searchLyrics`；
2. 所有候选合并后由主机统一评分（见下文「匹配与翻译」），分数相差 0.02 以内按设置中的歌词优先级排序；
3. 本轮有达标候选即停止换关键词，按分数从高到低调用 `getLyricById`，最多尝试 3 个，取第一份有效歌词。

缓存基名为 SHA-256(title + 分隔符 + artist)，来源专用缓存增加 pluginId 哈希后缀。所有来源都正常返回「无歌词」时记录 3 天的未命中标记；有来源出错时不记录。「重新自动匹配」会取消手动指定并绕过缓存与未命中标记，在线仍无结果时回退显示本地 `.lrc`。调优先级或启停不自动删除已有缓存。后台歌词调用失败只写日志，不弹出提示。

```js
var plugin = {
  id: 'my.lyrics', name: '我的歌词', version: '1.0', type: 'lyrics',
  searchLyrics: function(query) {
    var r = http.get('https://your-api.example/search?q=' + encodeURIComponent(query.keyword));
    if (r.status !== 200) throw new Error('搜索 HTTP ' + r.status);
    return JSON.parse(r.body).songs.map(function(s) {
      return {id: String(s.id), title: s.name, artist: s.singer, durationMs: s.seconds * 1000};
    });
  },
  getLyricById: function(id) {
    var r = http.get('https://your-api.example/lyric?id=' + encodeURIComponent(id));
    if (r.status !== 200) throw new Error('歌词 HTTP ' + r.status);
    var result = JSON.parse(r.body);
    return typeof result.lrc === 'string' ? result.lrc : null;
  }
};
```

捆绑示例使用 `https://example.com/api/lyrics` 占位地址，失败返回 null；它不提供真实歌词服务。可在自行修改的插件中通过 `storage.set('endpoint', 'https://你的接口')` 配置。

## 主机 API

### HTTP（OkHttp，同步，插件线程）

```js
var response = http.get('https://example.org/api', {'Accept':'application/json'});
var posted = http.post('https://example.org/api', {query:'关键词'}, {'Content-Type':'application/json'});
// response/posted:
// {status: 200, headers: {'content-type':'application/json', ...}, body:'正文字符串'}
```

`headers` 可省略。POST body 为字符串则原样发送，否则 JSON.stringify；默认 Content-Type 为 application/json; charset=utf-8。响应 headers 的多值以逗号连接，body 按响应 charset 解码（缺省 UTF-8）。HTTP 4xx/5xx 正常返回状态；网络/URL错误抛异常。HTTP 单请求最长 12 秒、响应最多 3 MB，仍受整个插件调用 15 秒限制。仅提供 HTTP/HTTPS，不暴露主机任意文件读写或 Java 类反射 API；请自行处理服务限流与分页。`options`（timeoutMs/followRedirects）只有 `http.get` 接收；`http.post(url, body, headers)` 固定 12 秒、跟随重定向。

**代理**：设置 → 网络 →「代理」是显式 config 层——空 = 跟随系统默认，`none` = 强制直连，其他为代理串（`http://host:port`、`host:port` 或 `socks5://…`）。宿主 OkHttp 的 ProxySelector 每次请求重读配置，插件 http、音频播放与下载共用；mpv 侧按 loadfile 传 `http-proxy`（无 scheme 时补 `http://`）。OkHttp 侧端口缺省 1080（curl 约定）。没有系统/PAC 探测层，改了立即生效、不重建客户端。

### 日志

```js
console.log('页码', 1);
console.warn('接口限流', {status:429});
console.error('解析失败');
```

输出到 Logcat `插件:<id>`，并保存在进程内 500 条全局环形缓冲中，单条截断到 4000 字符。设置可查看单插件或全部日志。进程重启后日志不保留；切勿记录密码、Authorization 或其他敏感数据。

### 存储

```js
var saved = storage.get('settings');  // 不存在返回 null
storage.set('settings', {line:'default', enabled:true});
storage.set('counter', (storage.get('counter') || 0) + 1);
storage.remove('counter');             // 删除单个键；再 get 返回 null
```

值可以是任意可序列化 JSON，按插件 id 在私有 SharedPreferences 中同步持久化；`set` 收到 undefined 时存 null。禁用或升级不清空，删除插件会清空。键建议短且稳定（最多 200 字符），单个序列化值最多约 1 MB。不要在脚本顶层执行网络、写入持久配置等副作用：导入验证会在临时独立上下文执行脚本一次，正常调用再在正式上下文执行。

### 共享脚本与测试宿主

宿主是纯求值器（对齐桌面 `mod_plugin.cpp`）：每个 QuickJS 上下文只执行插件文件本身，主机仅安装原生全局（env/crypto/util/http/storage/console/log），不再注入任何 JS 库。因此插件脚本必须完全自包含——内联自己的 `lyricTools`/`configTools` 辅助（dev-plugin 分支约定）——同一文件在桌面与 Android 上都能运行。`lyrics_common.js`（歌词/LRC 解析与译文合并工具）与 `config_common.js`（内部 Cookie 工具，不是可导入插件）只作为 JVM 测试 fixture 保留在 `src/test/resources/plugins/`，由 Rhino harness 注入测试上下文（模拟宿主提供的辅助）。`configTools.mergeCookies(base, user)` 按分号 cookie-pair 合并：容忍 `Cookie:` 前缀与换行，用户同名键覆盖基础键，键序保留首次出现顺序，键区分大小写、值中 `=` 保留。插件用它把用户粘贴的登录 Cookie 与自身基础 Cookie（buvid3/buvid4、os/appver/NMTID 等）合并后再发请求。

JVM 测试用 Rhino 经 `PluginScriptHarness` 执行实际插件脚本（`src/test/resources/plugins/`）：安全 scope（无 Java 包、无网络），注入与宿主同实现的 `util`（4 个）与 `crypto`（11 个）、内存 `storage`、`envData`/`env`、收集到数组的 `console`、默认抛 `Unmocked HTTP` 的 `http.get/post`，以及 `form()`/`response()` 辅助；同样预载 lyrics_common.js 与 config_common.js。参数语义对齐桌面 C++：字符串参数一律 str() 化，可选参数仅 undefined 视为缺省（显式 null 变 `"null"`）。Rhino 不进 APK。

## 在线歌曲下载

在线歌曲更多菜单 →「下载」：首次要求选择可写 SAF 文件夹，设置中可以更换。授权持久保存，目录自动加入音乐库。来源歌曲先存 Room，WorkManager 仅传稳定 id（避免 Data 的 10 KB 限制），后台 CoroutineWorker 在下载时重新解析媒体 URL 并携带 headers。

- OkHttp 流式写入 SAF，下载通知约每秒更新进度，可取消；设置展示任务进度及失败信息。
- 文件名 `Artist - Title.ext`：替换路径分隔符、控制字符及 Windows 保留字符，处理保留名称；限制 UTF-8 字节数，避免长中文文件名超过常见 255-byte 文件系统上限。
- 扩展名优先取 MIME，其次 URL，未知回退 mp3。下载完成验证字节数，直接把本地 Song 插入音乐库。失败/取消尽力删除新建的不完整文件。
- 不覆盖已存在文件，命名冲突由 SAF 提供程序处理，入库记录实际文件名。
- **暂不支持 HLS 清单/直播离线合并、DRM、递归列表或自适应视频下载**；它们可在线播放，下载会明确失败。不把 M3U8 文本误当音频保存。

## 安全与当前边界

插件可以发起任意 HTTP 请求，且是本机执行的第三方 JS；仅安装可信插件。这里是 API 隔离，不是经过安全审计的强进程沙箱。不要把版权受限资源、账户密码或未经允许的服务接口当作示例。

QuickJS wrapper 3.2.3 没有可用的原生中断回调：15 秒后主机立即报告超时、取消 Future 并隔离上下文，阻止继续调用该 id。HTTP 会超时/响应中断，但纯 JS 无限循环可能仍占用隔离线程，不能安全跨线程销毁它；最多允许 4 个超时上下文后要求重启应用。这一限制应在后续通过支持中断的引擎/独立插件进程解决。禁用/删除正常上下文的销毁仍严格排在其专属线程。

没有在本次 JVM 构建验证中执行 Android 原生 QuickJS；需要实机/模拟器检验导入、线程/超时、HLS headers、SAF 下载与后台通知。DLNA 明确推迟。

## 网易云与歌词扩展

### 推荐和搜索

```js
plugin.searchTypes = ['song','album','playlist']; // 可选，非空，UI 按声明显示
recommend(page, categoryId); // -> {items:[song]?,albums:[album]?,hasMore:false}
search(keyword,page,'playlist'); // -> {items:[album],hasMore:false}
```

推荐必须至少提供 items 或 albums，缺省数组按空数组处理，二者各限 500 项；旧 items-only 插件不受影响。playlist 与 album 使用同一结构/详情页，通过 extra.kind 区分。声明 album/playlist 搜索需要 getAlbumInfo。

音乐插件可提供 getLyric(song)，收到其原始歌曲 JSON（远端 id/extra，补充 durationMs）；独立 lyrics 插件只收到歌名/歌手/时长等公开信息（见「歌词插件」），不会获得其他插件的私有来源数据。

### HTTP、Base64/hex 与试听

```js
http.get(url, headers, {followRedirects:false});
// 默认跟随既有 OkHttp 设置（本应用 true）。false 同时禁止跨协议跳转。
// response.headers 使用小写键，可读取 response.headers.location。
util.base64Encode('音乐'); // UTF-8 -> 标准 Base64
util.base64Decode('6Z+z5LmQ'); // Base64 -> UTF-8，接受空白换行，非法编码抛错
util.hexEncode('音乐');   // UTF-8 -> 小写 hex
util.hexDecode('e99f...'); // hex（大小写均可，偶数长度）-> UTF-8；奇数长度或非法字符抛错
// getMediaSource 新增可选字段：
{url:'https://...',mime:'audio/mpeg',quality:{id:'standard',label:'标准'},preview:true}
```

新桥仍用 JSON 字符串传参/返回。mime 用于媒体项与下载扩展名；preview 表示仅试听，主机在前台 Toast/日志提示「仅试听片段」，播放器显示标记，下载文件名/入库标题明确标为试听。没有 URL 时应抛可读错误，不绕过版权/VIP。酷我 openapi 可直接返回歌词，本次未加入不必要的 inflate/XOR 工具。

### 内置网易云音乐

网易云音乐不再随 APK 捆绑：脚本经 mmplayer `dev-plugin` 分支（`plugins/netease.js`，id `mm.netease`）分发，按 URL（单个或批量）或 SAF 文件导入；仓库内 `src/test/resources/plugins/netease.js` 副本仅供 JVM Rhino 测试。旧安装保留的内置条目 id 为 `builtin.netease`，留在私有插件目录并显示「内置」标记，但其脚本副本依赖旧宿主注入的公共库，更新后搜索/播放/歌词时报未定义——删除并重新导入 `mm.netease`（见「格式与安装」）。使用 music.163.com 公开未加密 API，UA Mozilla/5.0、网易云 Referer、form-urlencoded、基础 Cookie `os=pc; appver=2.9.7; NMTID=0`；可手动粘贴登录 Cookie，但不提供网页登录或解锁。

- 推荐歌单/排行榜返回 albums，搜索 type 1/10/1000 对应 song/album/playlist。
- 歌单详情获取 trackIds，每页 100 首用 song/detail 补全，再按原 trackIds 顺序排列；专辑按 album/{id} 返回的 songs 分页。
- ar/artists 用 `/` 连接；al/album、picUrl、dt、fee、albumId 和所属 albumRef 保留。
- standard/higher/exhigh/lossless/hires；默认请求 hires，显示服务端返回的实际 level。freeTrialInfo 非 null 时 preview=true，无 URL 抛「无版权或需要VIP」。
- 支持 music.163.com / y.music.163.com hash、/m/、/song/{id} 链接；163cn.tv 尝试最多 5 次读取 Location。浏览器 JS 分享页无法识别时请粘贴完整链接。
- 自带 getLyric 直接按歌曲 id 请求 song/lyric，合并 lrc/tlyric。

### 内置歌词来源、匹配与翻译

歌词来源同样是可导入插件（`dev-plugin` 分支 `lyrics-netease.js` / `lyrics-qq.js` / `lyrics-kuwo.js`，id `mm.lyrics.netease` / `mm.lyrics.qq` / `mm.lyrics.kuwo`）。默认优先级为 builtin.lyrics.netease → builtin.lyrics.qq → builtin.lyrics.kuwo（旧安装的内置条目，legacy id 在前）其后 mm.lyrics.*（新导入），均启用。设置可上移/下移/启停，顺序持久保存；导入的插件可自由调整。旧安装的三个 `builtin.lyrics.*` 条目依赖旧宿主注入的 `lyricTools`，更新后取歌词时报未定义——删除并重新导入 `mm.lyrics.*` 版本（见「格式与安装」）。lyrics_common.js 不再是主机库：它与 config_common.js 只作为 JVM 测试 fixture 保留，各歌词插件内联自己的 `lyricTools` 副本（dev-plugin 约定），都不是单独的可导入插件。

评分在主机（`lyrics/LyricMatcher.kt`）统一进行；lyrics_common.js 脚本只提供 JSON/LRC 解析与译文合并等工具。小写/标点标准化，括号中的 Live、伴奏等版本单独记录（「完整版 / 无损 / MV」等宣传词不算版本）。评分：0.6 标题编辑距离相似度 + 0.3 多歌手交集比例 + 0.1 时长相似度；任一方缺歌手或时长时该项按中性 0.5 计；已知时长差超过 10 秒直接拒绝。候选的歌名和歌手（均至少 2 字）都原样出现在原始标题中时，至少计 0.9 + 0.1×时长分（用于「周传雄《黄昏》完整版」、B 站标题）。版本不同在所有情况下扣 0.2，接受阈值 0.72。它是启发式，仍可能误匹配翻唱/重名版本。

- 网易云：search/get 候选 → song/lyric 原文/译文。
- QQ：musicu 搜索检查 req.code，失败降级 client_search_cp；JSONP 仅截取/JSON.parse，不 eval；解码 HTML entities 和未遵守 nobase64=1 的 Base64 返回。
- 酷我：无 eval 的单/双引号和简单裸键 pseudo-JSON 解析；MUSICRID 去 MUSIC_；使用实测成功 openapi，备用 www 域名，再尝试旧 newh5。全部失败明确记录「当前接口不可用」。

原文/译文合并到同一时间戳（容忍 250 ms 精度差，归到原文时间）。LrcParser 输出 LrcLine(timeMs,text,translation)，重复文本去重，额外译文保留换行。UI 在原文下面用小字号显示翻译，两者点击跳转同一位置。「显示翻译」只影响展示，不修改缓存。

curl 的逐接口成功/失败结果见 [NETEASE_LYRICS_LIVE_CHECK.md](NETEASE_LYRICS_LIVE_CHECK.md)。JVM/Rhino 测试全部为离线 fixture/mock HTTP。

## 用户配置 / 手动认证（第一阶段）

### 声明变量与 env

```js
var plugin = {
  // 原有 id/name/type 以及业务函数略
  userVariables: [
    {key:'cookie',name:'登录 Cookie',hint:'MUSIC_U=...; __csrf=...',secret:true,multiline:true},
    {key:'endpoint',name:'接口地址',hint:'可选',secret:false}
  ],
  onConfigChanged:function(){ cachedAccount=null; }, // 可选，同步钩子
  getUserInfo:function(){ return null; } // 可选 -> {name:'用户名',avatar:'https://...',vip:true} 或 null
};
var cookie = env.get('cookie'); // 字符串或 null，只读，实时读取本插件已保存值
var all = env.getAll();         // 新 JSON 对象，只含本插件声明的变量，不含请求头规则
```

userVariables 可省略；最多 30 项，key 必须 `[A-Za-z_][A-Za-z0-9_]{0,79}` 且唯一，name 非空/最长 100，hint 可选字符串（主机截断到 1000 字符），secret/multiline 必须是真正布尔值。导入和启用时检查声明。空表单值视为未设置，env.get 返回 null，未知/未声明 key 也为 null。所有值均按字符串传递，最多 65536 字符/值。

设置 → 插件「配置 / 登录」打开独立详情页，按声明生成表单。secret 默认密码显示，可手动显示；multiline 允许粘贴多行。保存/清除立即更新 env 和网络规则，不需要重启；已启用插件的 onConfigChanged 在保存完成后于其专属线程调用，让插件清掉自己的缓存。钩子失败/超时不会回滚已加密保存的配置，界面会明确提示。禁用插件不执行钩子，重新启用的新上下文会读取当前值。

详情页可刷新 getUserInfo，非 null 显示姓名/头像/VIP，null 为「未登录」，没有此方法则注明未提供账户状态。插件不要在 metadata、song.extra、日志或原有明文 storage 中复制用户配置；env 的明文只为受信任插件业务调用提供。

### 域名级自定义请求头

用户在同一详情页编辑：

```json
{"domainPattern":"*.bilibili.com","headerName":"Cookie","value":"SESSDATA=..."}
```

- 精确域名只匹配该主机；`*.example.com` 只匹配子域，不含 example.com 根域。大小写不敏感，支持 IDN；不接受协议、端口、路径或任意 regex。一个插件最多 32 条规则。
- 规则按列表顺序应用，后项优先。请求头名称不分大小写，用户值覆盖插件值；Cookie 按分号 cookie-pairs 合并，用户同名键覆盖，cookie 键本身区分大小写，值中的 `=` 保留。
- 适用于本插件所有 http.get/post、它的音频播放（含备用 URL/HLS 分段）和下载请求，**每个实际网络主机/重定向跳转重新匹配**，不会把前一个域名注入的 Cookie/Authorization/自定义 token 直接传到另一个域名。跨主机重定向先移除原认证头，再应用目标域规则。
- 请求头值必须是合法 ASCII（允许 Tab），最多 32768 字符；禁止换行/控制字符和 Host、Content-Length、Transfer-Encoding、Connection 等受保护传输头。不要随意覆盖 Range/Content-Type，以免影响跳转、seek 或请求格式。
- env 变量不会自动作为请求头；插件自行使用 env 构造其受信任业务请求。自动域名规则不阻止恶意插件手工把 env 数据发送到外部服务，因此仍须信任插件。Coil 的公共封面/头像请求不属于插件 http API。

### 存储与日志安全

本阶段使用自实现 Android Keystore AES-256/GCM，不使用已弃用的 EncryptedSharedPreferences。所有用户变量（包括非 secret 项）与请求头值在私有 prefs 中只保存 version/随机 IV/Base64 密文；每次保存随机 IV，pluginId 作为 AAD 防止跨插件搬移密文。AES 密钥在 Keystore，不存入 prefs。存储抽象为 SecretStore，JVM 测试使用 fake；设备不支持/密钥失效时没有明文降级，提示清除后重新填写。

secret 只控制 UI/脱敏策略，不控制是否加密。表单内容不进入导航参数或 rememberSaveable；在 Activity 可用时详情页设置 FLAG_SECURE 防止普通截图/最近任务预览。应用本身关闭备份；任何导出都不包含用户变量、请求头或加密配置。当前不提供配置导出功能。

写入 Logcat/插件环形缓冲之前，替换已知 secret 变量和所有头值（长度至少 6）的原文/JSON 转义/URL 编码形式为 `***`，并遮蔽 Cookie/Authorization 整个头。Cookie pair/Bearer 的长值也单独遮蔽；跨插件错误与 UI 错误使用同一脱敏。旧值在进程内暂存用于清除配置后仍可能发生的旧缓存日志脱敏，重启后不保留。不会打印主机请求头。

短值、插件故意拆分/加密/编码后的任意输出无法保证检测；明文也需要在受信任 JS 和进程内短暂使用，root/恶意插件/系统级监控不在此保护范围。请勿把配置再写入原有 storage、返回歌单来源或发到第三方，清除本地配置也不等同于网站注销/撤销会话。

### 内置适配

- 哔哩哔哩 cookie 变量提示 `SESSDATA=...; bili_jct=...; DedeUserID=...`。与 buvid3/buvid4 按键合并用于 API，**不自动发送给音频 CDN**。nav 判断 isLogin/mid，展示用户与大会员状态；登录后增加「我的收藏夹」（created/list-all）和「我的合集」（本人 UP seasons，不含订阅）。会员音质由实际 playurl 响应决定，不绕过权限。
- 网易云 cookie 提示 `MUSIC_U=...; __csrf=...`，与 os/appver/NMTID 合并。account/get 提供 uid/昵称；登录后增加「每日推荐」v3（v1 降级）与「我的歌单」user/playlist。匿名 curl：v3 code=200/30 首通用推荐，v1 空，account/profile null；因此显示个人分类仍依赖账号校验。详见 [PLUGIN_AUTH_LIVE_CHECK.md](PLUGIN_AUTH_LIVE_CHECK.md)。
- QQ 歌词声明 cookie，存在时先带 Cookie 请求 musicu 搜索，失败降级；没有 cookie 时直接旧搜索。其他内置歌词插件不声明变量，但仍可配置域名头规则。
- 内置插件 onConfigChanged 清除账户缓存；用户信息显式刷新会重新查询。自动请求头规则同样可认证，不要求把 Header Cookie 再暴露给 env。

### 未来网页登录 seam（未实现）

```js
plugin.login = {type:'webview',url:'https://music.163.com/',cookieDomains:['music.163.com','y.music.163.com']};
```

只验证/保存此声明，host **忽略它，不加载 URL、不创建 WebView、不采集 Cookie**。UI 显示禁用的「网页登录（即将支持）」。未来可在用户确认后按 cookieDomains 捕获并写入同一个 SecretStore；本阶段只支持手动粘贴，不续期 Cookie，不登录未知域。

## FM / live 与两级推荐分类

### HMAC-MD5 主机工具

```js
crypto.hmacMd5('Jefe','what do ya want for nothing?');
// 750c783e6ab0b503eaa86e310a5db738（RFC2202）
```

key/message 都使用 UTF-8 字节，返回小写 32 位十六进制。不是 MD5(message+key)，可用于蜻蜓公开流签名；HMAC-MD5 不作为新安全协议的推荐算法。crypto 完整清单见「主机加密工具」。

### live 歌曲字段

```js
{id:'qt:339',title:'北京新闻广播',artist:'蜻蜓 · 北京',artwork:'https://...',
 album:'当前节目',duration:0,live:true,extra:{source:'qt',stationId:'339'}}
```

live 可省略/默认为 false，只接受布尔值。完整来源 JSON 保存此字段，不需要破坏性 Room 迁移。host 对 live 项隐藏下载/音质菜单，并在 controller、服务自定义音质命令和下载 worker 再次防御；不读取本地/缓存/插件歌词。播放器显示「直播」徽标，不显示 seek/duration，迷你播放器也不显示进度。

持久队列仍保存直播项目、索引、随机实际顺序和循环，但直播当前项的位置归零；恢复使用 Media3 TIME_UNSET/默认 Live position 而非历史位置。已缓冲直播暂停后重连重新解析，并跳到默认 live edge。持续流没有 EOF 不等同于故障；不能把直播当完整文件离线下载。

### 推荐分类 groups（兼容旧列表）

```js
getRecommendCategories() // ->
[
 {id:'source.qt',name:'蜻蜓FM',children:[{id:'qt:cid:442',name:'音乐台'},{id:'qt:cid:3',name:'北京'}]},
 {id:'source.yt',name:'云听',children:[{id:'yt:province:0',name:'国家台'}]}
]
```

最多两级，id 全树唯一、name 非空，每组最多 200 子项；旧 `{id,name}` 列表无变化。在线页用「来源 → 分类/省份」两级 chips，选择分组默认首个叶子；recommend(page, categoryId) 收到叶子 id，不把 group id 当 API 请求参数。

多源目录可能部分不可达，新增可选 `http.get(url,headers,{timeoutMs:2000})`：请求总超时/连接/读取限制在 100–12000 ms，默认仍为 12 秒，整个插件调用仍受 15 秒限制。国内电台目录各请求约 2 秒、站点列表约 2.5 秒，以便失败后能在期限内返回静态分类/镜像降级。

### 内置国内电台 builtin.radio.cn

不再随 APK 捆绑：脚本经 `dev-plugin` 分支（`plugins/radio-cn.js`，id `mm.radio-cn`；旧安装的内置条目为 `builtin.radio.cn`）分发，按 URL 或 SAF 文件导入，可禁用也可删除；searchTypes 只为 song，没有音质/歌词函数。来源如下：

- **蜻蜓**：regions 与 channel categories；省份/分类 id 都调用 `/categories/{id}/channels`，不是 GB/T 省份代码。列表分页 30、使用 Data.total，Success 必须为 ok；搜索包含 channel_live。getMediaSource 动态生成 `/live/{id}/64k.mp3`，ts 为当前 Unix 秒+3600 的小写 hex，message=`app_id=web&path=`+encodeURIComponent(path)+`&ts=`+ts，用 `Lwrpu$K5oP` 的 HMAC-MD5，主 lhttp.qtfm.cn / 备用 lhttp.qingting.fm。只保存 stationId，不永久保存签名 URL。
- **喜马拉雅**：homepage categories、national/network/category/province，分页 30，ret=0；打包 31 省份 GB/T 2260 代码。保存返回 playUrl（不要根据 stationId 编造地址），HTTP 升级 HTTPS，依次 aac64→ts64→aac24→ts24；搜索只过滤浏览过的本地缓存。
- **云听**：appProvince/appCategory/appBroadcast；provinceCode=0 是国家台而非所有省份。签名为排序原始 k=v 后拼接 timestamp（毫秒）及公开 key，MD5 大写；设备/platform/sign 头按研究协议。浏览列表缓存 5 分钟，getMediaSource 强制刷新省份/分类列表按 contentId 找台；刷新失败最多使用尚未过期的短缓存，中国之声/经济之声可降级官方 ngcdn 静态 HLS。不会合成播放 key/time。
- **Radio Browser CN**：de1/fi1/nl1 镜像失败重试，UA MmPlayer/1.0，countrycode=CN/hidebroken/clickcount 分页 30。过滤空名、空地址和明确视频 codec，使用 url_resolved/url；播放时尝试目录的 url lookup（失败保留原地址），hls 标志帮助无扩展名的 HLS。目录仍可能过时/误分类，不保证每个流可播放。
- 搜索合并蜻蜓远端、Radio Browser name 搜索，以及已浏览的云听/喜马拉雅缓存；不会假装提供未验证的喜马拉雅远端搜索。缓存最多约 500 项，节目名来自目录快照，非持续节目轮询。
- resolveUrl 接受 HTTP/HTTPS 流地址，返回 live 歌曲；不能刷新用户手输的未知来源签名地址，过期时需换链接。某些社区 PLS/无扩展名播放列表或备用地址跨容器可能仍失败。

逐接口与流的本次 curl 结果见 [RADIO_LIVE_CHECK.md](RADIO_LIVE_CHECK.md)。Rhino 的签名/映射/缓存刷新/镜像/静态降级、Live 队列测试不联网。
