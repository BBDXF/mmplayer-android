# mmplayer-android

[English](README.md)

便携式 Android 音乐播放器：功能对齐桌面
[mmplayer](https://github.com/BBDXF/mmplayer)，体验对齐
[andyplayer](https://github.com/BBDXF/andyplayer)，播放引擎用
[libmpv](https://github.com/BBDXF/libmmpv)（audiotrack AO）替代 ExoPlayer。

## 是什么

Kotlin / Compose Material 3，基座为 andyplayer v0.4.1 的 squashed 拷贝（credit: BBDXF）。
播放经一个小 JNI 桥进入 libmpv（libmmpv v0.1.0 music profile），由 MediaSessionCompat
服务驱动：通知、AudioFocus、WakeLock、媒体键、后台播放。队列语义（顺序 / 单曲 / 列表循环 /
随机保序）、直播恢复退避与备用地址 failover 全在 Kotlin 层，不在引擎里。

- **音乐库**：SAF 文件夹增量扫描、歌单、持久队列、下载；搜索支持子串、全拼、首字母与
  模糊匹配；TV / D-pad。
- **封面与歌词**：内嵌封面优先、文件夹图回退；歌词按 手动指定 → 本地 `.lrc` → 内嵌
  USLT/ULT → 缓存 → 插件 的顺序解析，支持译文。
- **在线**：推荐、搜索、专辑/歌单、链接解析、音质菜单、下载全部由插件提供；另有应用内
  列表缓存、网络流 / M3U 打开与显式代理设置。
- **插件**：桌面 QuickJS 插件契约原样保留——6 个内置来源（哔哩哔哩、网易云、电台中国 +
  网易云/QQ/酷我歌词）、URL / 粘贴 / `.js` 安装、加密的插件配置与按域名请求头规则。见
  [docs/PLUGIN_API.md](docs/PLUGIN_API.md) 与 [docs/JNI_CONTRACT.md](docs/JNI_CONTRACT.md)。

功能集与插件宿主 API 向桌面 mmplayer 收敛；设置 → 关于 显示应用版本及实时 mpv / FFmpeg
版本。

## 安装

从 GitHub Releases 下载对应 ABI 的 release APK——arm64-v8a、armeabi-v7a、x86_64、x86，
每个约 7.6–9.5 MB（大头是 libmpv）。设置 → 关于 → 检查更新直达发布页。无账户、无商店。

## 从源构建

需要 JDK 17、Android SDK（compileSdk 35、build-tools 35.0.0）、**NDK 28.0.13004108
（r28）** 与 **cmake 3.22.1**，以及 `app/src/main/jniLibs/<abi>/libmpv.so` 的预编译
libmpv——libmmpv v0.1.0 music profile tarball，SONAME 为 `libmpv.so`。JNI 桥按路径链接，
AGP 负责打进 APK。

```sh
./gradlew :app:assembleRelease      # 分 ABI 出包
./gradlew :app:testDebugUnitTest    # JVM 测试，含 Rhino 跑插件脚本
```

产物：`app/build/outputs/apk/release/mmplayer-android-<version>-release-<abi>.apk`。
versionName 由 git 派生（`git describe --tags`，无 tag 时 `0.0.0-dev`）。release 签名读
`ANDROID_KEYSTORE_FILE` / `ANDROID_KEYSTORE_PASSWORD` / `ANDROID_KEY_ALIAS` /
`ANDROID_KEY_PASSWORD`，未配置时回退 debug 键，源码构建也可直接安装。

## 插件

随包内置 6 个（哔哩哔哩、网易云、电台中国 + 网易云/QQ/酷我歌词），启动时按资源内容自动
更新，可禁用不可删除。`mm.*` 音乐源**不随包**——从 URL 安装：设置 → 网络 → 安装插件，
粘贴 JS 地址；`github.com/<owner>/<repo>/blob/<ref>/<path>` 自动改写为
`raw.githubusercontent.com`，raw 直链原样通过。仅 HTTP(S)，30 秒超时，≤ 1 MB。参考源为
桌面 mmplayer 的 **dev-plugin** 分支（`plugins/<name>.js`）。该分支现在另带六个免登录的
CC / 公有版权音乐源（ccMixter、维基共享资源、Jamendo、Free Music Archive、互联网档案馆、5sing）
与一个优先走 GD 公开镜像拿匿名 FLAC 的网易云 EX 变体——把对应 `dev-plugin` 地址粘贴进「安装插件」
即可安装。设置 → 插件 还提供 SAF
`.js` 导入、两个示例插件、单插件日志与配置表单（`userVariables` → Keystore 加密，另有
按域名的请求头规则用于 Cookie / 登录）。Cookie 与账号在装好后按插件配置——见插件详情页
与 [docs/PLUGIN_API.md](docs/PLUGIN_API.md)。

状态：**开发中**——引擎置换、插件宿主与功能波次已落地，剩发版打包与 CI。尚未发版。

LGPL 说明：libmpv/FFmpeg 为 LGPL——见发布包 LICENSES 目录。