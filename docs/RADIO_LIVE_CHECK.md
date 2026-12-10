# 国内电台 curl 实测

本次基于 explorer `ses_e6d7d64f5ffe3iIymMfQBPxQqk` 报告实现，并重新执行 shell curl。原始 headers/body、签名探测脚本在 gitignored `.local-build/radio/`，不提交临时签名/密钥流 URL。以下检查不是单元测试；JUnit/Rhino 仍完全离线。

| 来源/接口 | 本次结果 |
|---|---|
| 蜻蜓 `/regions` | HTTP 200，Success=ok，31 省份 |
| 蜻蜓 `/categories?type=channel` | HTTP 200，Success=ok，13 分类 |
| 蜻蜓 `/categories/3/channels?with_total=true&page=1&pagesize=30` | HTTP 200，10 个北京电台、total=10（省份 id 也用于 categories 路径） |
| 蜻蜓 search.qingting.fm `/v3/search`，北京 | HTTP 200，errcode=0，12 docs/numFound=12 |
| 喜马拉雅 `/live-web/v5/homepage` | HTTP 200，ret=0，14 分类 |
| 喜马拉雅 `/live-web/v2/radio/national` | HTTP 200，ret=0，1 个记录 |
| 喜马拉雅 `/live-web/v2/radio/province?provinceCode=110000` | HTTP 200，ret=0，10 电台 |
| 云听 `/web/appProvince/list/all` | HTTP 200，code=0，32 项（含国家项） |
| 云听 `/web/appCategory/list/all` | HTTP 200，code=0，10 分类 |
| 云听 `/web/appBroadcast/list?categoryId=0&provinceCode=0` | HTTP 200，code=0，19 国家台 |
| Radio Browser de1 `/json/stations/search?countrycode=CN...` | HTTP 200，30 目录记录（目录成功不代表全可播放/音频） |
| 蜻蜓 339 签名 `/live/339/64k.mp3` | HTTP 200，audio/mpeg，收到 4096 bytes；curl exit 63 是主动最大大小限制，不是流不可用 |
| 喜马拉雅返回 aac64 的 HTTPS 地址 | HTTP 200，application/vnd.apple.mpegurl，完整 484-byte HLS 清单 |
| 云听返回的中国之声播放地址 | HTTP 206，256 bytes，以 #EXTM3U 开始；服务端标为 application/octet-stream |
| 央广静态 `https://ngcdn001.cnr.cn/live/zgzs/index.m3u8` | HTTP 206，249 bytes，实际 HLS 清单 |

接口 GET 使用 UA AndyPlayer/1.0。云听 API 额外携带 equipmentId=0000、platformCode=WEB、timestamp/sign/JSON Content-Type；sign 按排序后的原始参数及毫秒时间戳计算。蜻蜓流用 HMAC-MD5 动态生成一小时后的十六进制 ts。没有使用认证账户。

这些结果只证明本次样例/网络可达，不是所有省份/每个电台/连续播放保证。Range 对蜻蜓 live MP3 被忽略，有限探测用 4096-byte 上限与超时；HLS 检查仅清单，没有持续取全部分段。喜马拉雅 category/network 和 Radio Browser fi1/nl1 镜像本次未单独重复 curl，按研究接口实现并用 mock 验证路径/降级。Android 原生 QuickJS、通知、后台持续播放、Live edge 行为仍需设备验证。
