# mmplayer-android 0.1.1-pre.2

## 中文

- 修复在线播放：进度条在「未知时长」与正确时长之间横跳、声音持续咔咔——mpv 每次加载文件都会发 playback-restart 事件，插件歌曲被无限整载重载；现对齐桌面，该事件不再触发重载
- 在线播放网络调优（缓存 / 预读 / 断线重连等 6 项）改在 mpv 初始化前以 option 路径生效——此前走 property 路径静默失效
- 0.1.1-pre 基础：libmpv 网络栈重建、首曲崩溃、暂停键、本地播放权限、时长 0:00

## English

- Fix online playback: progress bar flickered between "unknown duration" and the correct length while audio crackled continuously — mpv emits playback-restart on every file load, re-resolving plugin songs in an endless loadfile→restart→loadfile loop; now aligned with desktop (the event no longer triggers a reload)
- Network tuning (cache / readahead / reconnect … 6 options) now applied as create-time options before mpv_initialize — the post-init set-property path failed silently
- Carried over from 0.1.1-pre: rebuilt libmpv engine (networking + static C++), first-song crash, pause key, local playback permission, duration 0:00

## Disclaimer

预发布：在线播放真机验证中（本地播放已在 0.1.1-pre 验证）。/ Pre-release: online playback under device verification (local playback verified in 0.1.1-pre).