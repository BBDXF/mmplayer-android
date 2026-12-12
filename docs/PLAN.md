# mmplayer-android 计划

> 目标：桌面 [mmplayer](https://github.com/BBDXF/mmplayer) 的功能尽量还原到 Android，
> 体验向 [andyplayer](https://github.com/BBDXF/andyplayer) v0.4.1 看齐。
> 基座 = andyplayer 源码（squashed 拷入，credit 见 README），播放引擎 ExoPlayer/Media3 → **libmpv**
> （libmmpv v0.1.0 music profile，audiotrack AO），插件宿主升级到 mmplayer 全套 API，
> 插件经 URL 安装（源 = 桌面 dev-plugin 分支，不随包分发）。
> 接口合同：[docs/JNI_CONTRACT.md](JNI_CONTRACT.md)。

## 架构

```
Compose UI（andyplayer 现成屏：库/搜索/播放页/插件/设置 + TV）
  │ StateFlow
PlayerConnection ── PlaybackService（MediaSessionCompat：通知/AudioFocus/耳机键/WakeLock）
  │                      │
  │               MpvPlayer（泵线程 250ms + wakeup）── JNI 桥 ── libmpv.so（audiotrack）
  │               队列语义/恢复/failover 全在 Kotlin
PluginManager（QuickJS Maven AAR，JS 侧免 NDK）
  │ 沙箱 API = mmplayer 全套（http/storage/env/crypto 全家/description）
  ├── mm.* 插件（URL 安装自 dev-plugin 分支；随包内置 6 个）
  │                      │ OkHttp（http / config 加密 / header 注入 / 代理）
Room（库/歌单/队列快照）+ SAF 媒体库 + WorkManager 下载
```

## 决策记录

| 决策 | 取值 |
|---|---|
| repo / 包名 | `mmplayer-android` / `com.mmplayer.android`（新包名，可与 andyplayer 并存） |
| 引擎路线 | **MediaSessionCompat 手工**（mpv-android 路线），丢弃 media3 依赖 |
| QuickJS | HarlonWang AAR `wang.harlon.quickjs:wrapper-android:3.2.3`（四 ABI 现成） |
| libmpv | libmmpv v0.1.2 发布 tarball（v0.1.2 起 tls-ca-file 与系统 CA merge），`jniLibs/<abi>/libmpv.so`，SONAME=libmpv.so |
| NDK | 28.0.13004108（r28）+ SDK cmake 3.22.1 |
| minSdk | 23（Android 6 车机下探，探针实证：依赖 ≤21、libmpv 符号全在 API-23 stub、lint 零 NewApi；23-24 缺 ISRG X1 由 X1Trust/MpvTlsCa 补齐） |
| ABI | arm64-v8a / armeabi-v7a / x86_64 / x86 四分 |
| 基座 | andyplayer v0.4.1 squashed 拷贝（无历史），README credit |
| 插件分发 | 不随包；URL 安装（源 = 桌面 dev-plugin 分支，blob→raw 改写） |

## 阶段与 Gate

### P0 骨架 + 引擎（代码完成；真机门待过）
- repo 脚手架：拷贝、包名、minSdk 24、NDK/externalNativeBuild 接线、jniLibs、占位桥 ✓
- lane A：JNI 桥 C 实现（15 个 mpv 函数 + 事件 JSON 序列化 + wakeup 回调）
- lane B：MpvNative/MpvPlayer/MpvEvent + PlaybackService 重写（MediaSessionCompat + 通知 +
  AudioFocus + WakeLock + becoming-noisy）+ PlayerConnection 重写（**公开 StateFlow/操作 API 不变**，
  UI 零改动）+ 队列语义（mmplayer player.ts：seq/loop/one/shuffle 保序还原、enqueue/playNext/
  removeAt/move/clear/jumpTo）+ QueueStore 移植 + 在线 resolve（getMediaSource → headers/UA/referer →
  loadfile，备份 URL）+ 去 media3 依赖
- **Gate**：真机播本地 mp3；息屏续播；通知栏/耳机键控制；AudioFocus（来电闪避）；队列/随机/循环正确。

### P1 插件对齐（代码完成；真机门待过）
- 宿主 API 补齐：crypto（sha1/sha256/sha512/hmacSha1/hmacSha256/aesEncrypt/aesDecrypt/rsaNoPadEncrypt/
  randomHex）、storage.remove、util.hexEncode/hexDecode、`description` 元数据、UA 对齐 ✓
- URL 安装（github blob→raw，≤1 MB，30 s）+ description 详情面板 + 代理 config 层 ✓
  插件**不随包**：源 = 桌面 dev-plugin 分支（`plugins/<name>.js`），随包保留 6 内置 + 2 示例
- **Gate**：bilibili/netease/kugou 各播一首（headers/UA/备份/试听角标）、radio-cn 直播台、navidrome。

### P2 功能补齐（Wave 1 ✓ / Wave 2 ✓）
- ✓ 直播恢复（1/2/4/8/16 s 退避、5 次上限、30 s 复位）、非直播原位重试一次、错误跳过 ≤3、
  备份 failover take(8) + srcState 镜像 —— Wave 1-A `ddee886`
- ✓ 拼音搜索（pinyin-data 移植：0 前缀/1 子串/2 全拼/3 首字母/4 混合/5 模糊 Latin，
  FIELD_PENALTY，FuzzyMatcher 降级为高亮定位）—— Wave 1-B `16ef0d4`
- ✓ 在线页 entry 缓存（24 LRU + seen 去重 + generation）、音质菜单（requestedQuality
  显式>覆盖>偏好，首项清除偏好）、歌单 online 侧映射 —— Wave 1-C `bab2fec`
- 代理：config 层已随 P1 ✓（OkHttp ProxySelector + mpv http-proxy）；Android 无 WinHTTP/PAC，系统层无剩余工作
- ✓ 封面：内嵌优先（SongCoverCache）+ 文件夹图回退（cover/folder/front/album × jpg/jpeg/png，
  SAF 目录 + 负结果缓存）+ 列表/播放页共享 rememberSongCover/SongArt —— Wave 2-D `60e5c8f`
- ✓ 歌词：内嵌 USLT/ULT + FLAC VORBIS_COMMENT 层，优先级 手动 > .lrc > 内嵌 > 缓存 > 插件；
  artistSeparator 对齐桌面 —— Wave 2-E `2c2ce74`
- ✓ 设置/关于/诊断：mpv/ffmpeg 版本行（getProperty 读一次缓存、strip 前导 "mpv "、空→「—」）
  —— Wave 2 尾
- 测试精简：152 → 53（每功能 1–2 冒烟，29 类）—— `758aab1`
- ✓ APK 瘦身：release ABI splits ×4 + MpvNative JNI keep（onMpvWakeup 缺口）；
  universal debug 38.4 MB → 单 ABI release 7.6–9.5 MB（libmpv 每 ABI 4.5–5.9 MB 是地板）
- **Gate**：mmplayer 功能清单（桌面摸底报告 §5）逐项过。

### P3 打磨发版（✓ 代码完成；0.1.0 发布待真机门 + secrets）
- ✓ TV/平板/edge-to-edge/性能：侦察核实**早已做完**，零改动——insets 每侧消费一次
  （PageHeader 顶 / tab 行底 / rail 侧）、LEANBACK_LAUNCHER + banner、自制 tvFocus 全局注入、
  LazyColumn key 全齐、封面 512px 降采样
- ✓ 文档：README 双语审计 + PLUGIN_API.md 对齐宿主（crypto 11 函数/util hex/storage.remove/
  installFromUrl/schema 5/歌词内嵌层/音质解析链）
- ✓ CI：`.github/workflows/ci.yml`（tag v* + dispatch、NDK 28 + cmake、keystore secret 解码
  + debug 回退、`-PappVersionName/Code`）+ libmpv `SHA256SUMS` 钉版校验 + `RELEASE_NOTES.md`
- ✓ 签名：andyplayer 模式——`ANDROID_KEYSTORE_*` env 接线（build.gradle.kts 早有），
  keystore 走 GitHub secret（四件套），无 secret 时 debug key 回退
- **Gate**：release APK 四 ABI split ✓（7.6–9.5 MB，minify 后单 dex 3.7 MB）

## 不搬（桌面专属）

主题/css/zip、tray（→通知）、拖放、CLI 参数、系统边框、键盘快捷键（→TV/D-pad/硬件媒体键）、
close-to-tray、openPath、插件 ID 迁移（全新安装）、MMPLAYER_* 环境变量。

## 工程事实

- 增量构建参考：桌面 tsc 1.6 s；本仓库 gradle 视机器 1–3 min（全量）。
- libmpv music .so：arm64 5.0 MB / armv7 4.4 MB / x86_64 5.7 MB / x86 5.1 MB（stripped）。
- andyplayer APK 8.1 MB（含 QuickJS 四 ABI）→ 新仓库预计 13–16 MB/ABI split。
- 版本派生：git rev-list/describe，无 tag 时 `0.0.0-dev`；发版打 `v0.1.0` 起。