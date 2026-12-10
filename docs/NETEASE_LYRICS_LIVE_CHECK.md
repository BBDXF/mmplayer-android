# 网易云 / QQ / 酷我 curl 实测

2026-10-31 实现期间用 shell curl 测试，不属于单元测试。原始响应、headers 与脚本在 gitignored `.local-build/live/`，不提交歌词正文或签名音频 URL。没有使用登录账户或音乐解锁。

## 网易云

使用 UA `Mozilla/5.0`、Referer `https://music.163.com/`、form-urlencoded 和 Cookie `os=pc; appver=2.9.7; NMTID=0`。

| 接口 | HTTP / 业务结果 | 结论 |
|---|---|---|
| GET `/api/personalized/playlist?limit=30` | 200 / code=200，30 歌单 | OK |
| GET `/api/toplist` | 200 / code=200，list 非空 | OK |
| POST `/api/cloudsearch/pc` type=1 | 200 / code=200，30 歌曲 | OK |
| 同上 type=10 | 200 / code=200，30 专辑 | OK |
| 同上 type=1000 | 200 / code=200，30 歌单 | OK |
| POST `/api/v6/playlist/detail` id=3778678，n=100000，s=8 | 200 / code=200，200 trackIds | OK |
| POST `/api/v3/song/detail` c 为 id 数组 JSON | 200 / code=200，songs 非空 | OK |
| GET `/api/v1/album/18905` | 200 / code=200，11 歌曲 | OK |
| POST `/api/search/get` title+artist | 200 / code=200，候选非空 | OK |
| GET `/api/song/lyric?id=186016&lv=1&kv=1&tv=-1` | 200 / code=200，lrc 非空 | OK |
| POST `/api/song/enhance/player/url/v1` id=186016，standard | HTTP 200 / 顶层 code=200，但条目 code=404、url=null | **版权/权限限制，不可播放** |
| 同上免费候选 2731596660、3405047412、3379716579 | 200 / 条目 code=200，有 URL，mp3/standard，freeTrialInfo=null | OK |
| 免费候选 2731596660 请求 hires | 200 / 实际返回 standard，有 URL | OK，后端降级 |
| 返回 CDN 地址，Range bytes=0-15（无 Cookie，仅 UA+Referer） | 206，16 bytes，audio/mpeg，Content-Range bytes 0-15/6167867 | OK，实际可取音频 |
| `https://163cn.tv/` 根地址，不跟随跳转 | 301，Location=https://st.music.163.com/webpage-cntv | 能读取跳转，但不是具体歌曲短码 |

没有稳定歌曲短码，具体短链解析用 mock 验证。实测未出现试听，preview=true 的返回和警告用离线测试覆盖。

## QQ

使用 UA Mozilla/5.0、Referer https://y.qq.com/。

| 接口 | HTTP / 业务结果 | 结论 |
|---|---|---|
| POST `u.y.qq.com/cgi-bin/musicu.fcg` SearchCgiService / DoSearchForQQMusicDesktop | 200 / 顶层 code=0，但 req.code=2001，候选为空并提示登录 | **匿名新搜索失败** |
| GET `c.y.qq.com/soso/fcgi-bin/client_search_cp` w=晴天 周杰伦，format=json | 200 / code=0，20 候选 | OK，降级搜索 |
| GET `c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg` songmid=0039MnYb0qxYhV，nobase64=1 | 200 / code=0，lyric 1388 字符，trans 为空 | OK |

插件检查 req.code，不把顶层 code=0 误当作搜索成功。JSONP、HTML entities、Base64 兼容使用离线 fixture 验证，不 eval。

## 酷我

使用 UA Mozilla/5.0、Referer https://www.kuwo.cn/，musicId=228908。

| 接口 | HTTP / 业务结果 | 结论 |
|---|---|---|
| GET `search.kuwo.cn/r.s`（client=kt、pn=0、rn=20 等） | 200，20 abslist；本次为双引号 JSON | OK，也支持单引号 pseudo-JSON |
| HTTPS `m.kuwo.cn/newh5/singles/songinfoandlrc` | HTTP 200 / **JSON status=301，data=null** | **FAIL，业务失败非跳转** |
| 同上加 httpsStatus=1、reqId | 200 / JSON status=301，data=null | **FAIL** |
| HTTP `m.kuwo.cn/newh5/singles/songinfoandlrc` | 200 / JSON status=301，data=null | **FAIL** |
| HTTPS `kuwo.cn/openapi/v1/www/lyric/getlyric` | 200 / code=200，data.lrclist 63 行 | **OK，主接口** |
| HTTPS `www.kuwo.cn/openapi/v1/www/lyric/getlyric` | 200 / code=200，data.lrclist 63 行 | **OK，备用** |

openapi 已实测可用，因此不引入 newlyric XOR/zlib 或 host inflate。如果这些接口以后都不可用，插件明确记录/抛出「当前接口不可用」，不生成假歌词。

实测仅代表当前样例/网络，可能受地区、版权、账号、限流或后端变更影响；没有验证 Android 原生 QuickJS/播放器/通知。所有 JUnit/Rhino 测试都是离线 mock HTTP，不访问上述接口。
