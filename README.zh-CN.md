# mmplayer-android

[English](README.md)

便携式 Android 音乐播放器：功能对齐桌面
[mmplayer](https://github.com/BBDXF/mmplayer)，体验对齐
[andyplayer](https://github.com/BBDXF/andyplayer)，播放引擎用
[libmpv](https://github.com/BBDXF/libmmpv)（audiotrack AO）替代 ExoPlayer。

- **UI**：Kotlin / Compose Material 3——媒体库（SAF 文件夹）、模糊 + 拼音搜索、在线源、
  队列、同步歌词、下载、TV/D-pad。
- **播放**：libmpv 走一个小 JNI 桥——MediaSessionCompat 服务、通知、AudioFocus、
  WakeLock、后台播放。
- **插件**：桌面 QuickJS 插件契约原样保留——14 个内置 `mm.*` 音乐/歌词插件、
  URL/粘贴源码安装、加密的插件配置。见 [docs/PLUGIN_API.md](docs/PLUGIN_API.md)
  与 [docs/JNI_CONTRACT.md](docs/JNI_CONTRACT.md)。

基座为 andyplayer v0.4.1 的 squashed 拷贝（credit: BBDXF）；播放引擎、插件宿主 API
与功能集向桌面 mmplayer v1.3.0 收敛。计划：[docs/PLAN.md](docs/PLAN.md)。

状态：**开发中**（P0 引擎置换），尚未发版。

LGPL 说明：libmpv/FFmpeg 为 LGPL——见发布包 LICENSES 目录。