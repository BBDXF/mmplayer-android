# mmplayer-android

[中文](README.zh-CN.md)

A portable Android music player: the feature set of the desktop
[mmplayer](https://github.com/BBDXF/mmplayer), the experience of
[andyplayer](https://github.com/BBDXF/andyplayer), playback by
[libmpv](https://github.com/BBDXF/libmmpv) (audiotrack AO) instead of ExoPlayer.

## What it is

Kotlin / Compose Material 3 on a squashed copy of andyplayer v0.4.1 (credit: BBDXF).
Playback runs through a small JNI bridge into libmpv (libmmpv v0.1.0 music profile),
driven by a MediaSessionCompat service: notification, AudioFocus, wake lock, media keys,
background playback. Queue semantics (sequential / loop-one / loop-all / shuffle with
stable order), live-stream recovery with backoff, and backup-URL failover all live in
Kotlin, not in the engine.

- **Library**: SAF folders with incremental scan, playlists, persistent queue, downloads;
  search by substring, full pinyin, initials or fuzzy match; TV / D-pad support.
- **Covers & lyrics**: embedded art first with folder-image fallback; lyrics resolve
  manual pick → local `.lrc` → embedded USLT/ULT tags → cache → plugins, with translations.
- **Online**: everything online comes from plugins — recommendations, search, albums and
  playlists, link resolution, quality menus, downloads — plus an in-app list cache,
  network stream / M3U open and an explicit proxy setting.
- **Plugins**: the desktop QuickJS plugin contract, unchanged — 6 built-in sources
  (bilibili, netease, radio.cn + netease/QQ/kuwo lyrics), URL / paste / `.js` install,
  encrypted per-plugin config with per-domain header rules. See
  [docs/PLUGIN_API.md](docs/PLUGIN_API.md) and [docs/JNI_CONTRACT.md](docs/JNI_CONTRACT.md).

The feature set and the plugin host API converge on desktop mmplayer; Settings → 关于
shows the app version plus the live mpv / FFmpeg versions.

## Install

Grab the per-ABI release APK for your device from GitHub Releases — arm64-v8a,
armeabi-v7a, x86_64, x86, roughly 7.6–9.5 MB each (libmpv is the bulk). Settings → 关于 →
检查更新 jumps to the releases page. No account, no store.

## Build from source

Needs JDK 17, the Android SDK (compileSdk 35, build-tools 35.0.0), **NDK 28.0.13004108
(r28)** and **cmake 3.22.1**, plus the prebuilt libmpv per ABI in
`app/src/main/jniLibs/<abi>/libmpv.so` — the libmmpv v0.1.0 music-profile tarball,
SONAME `libmpv.so`. The JNI bridge links against it by path; AGP packages it into the APK.

```sh
./gradlew :app:assembleRelease      # one APK per ABI
./gradlew :app:testDebugUnitTest    # JVM tests, incl. Rhino-backed plugin script tests
```

Output: `app/build/outputs/apk/release/mmplayer-android-<version>-release-<abi>.apk`.
`versionName` derives from git (`git describe --tags`; `0.0.0-dev` without a tag). Release
signing reads `ANDROID_KEYSTORE_FILE` / `ANDROID_KEYSTORE_PASSWORD` / `ANDROID_KEY_ALIAS` /
`ANDROID_KEY_PASSWORD` and falls back to the debug key, so an unsigned-source build stays
installable.

## Plugins

Six built-ins ship in the APK (bilibili, netease, radio.cn, and the netease/QQ/kuwo lyrics
sources); they auto-update from assets, can be disabled but not deleted. The `mm.*` music
sources are **not** shipped — install them from URL: Settings → 网络 → 安装插件, paste a JS
URL. A `github.com/<owner>/<repo>/blob/<ref>/<path>` link is rewritten to its
`raw.githubusercontent.com` form; raw links pass through. HTTP(S) only, 30 s timeout,
≤ 1 MB. The reference source is the desktop mmplayer **dev-plugin** branch
(`plugins/<name>.js`). That branch now also carries six no-login CC/public-domain music
sources (ccMixter, Wikimedia Commons, Jamendo, Free Music Archive, Internet Archive, 5sing)
and a netease-ex variant that prefers a public GD-studio mirror for anonymous FLAC —
install any of them by pasting their `dev-plugin` URL. Settings → 插件 also offers SAF `.js` import, the two sample
plugins, per-plugin logs, and the config form (`userVariables` → Keystore-encrypted, plus
per-domain header rules for cookies / logins). Cookies and accounts are configured per
plugin after install — see the plugin detail page and
[docs/PLUGIN_API.md](docs/PLUGIN_API.md).

Status: **in development** — engine swap, plugin host and feature waves landed; release
packaging and CI are the remaining work. Not released yet.

LGPL note: libmpv/FFmpeg ships under LGPL — see the LICENSES folder of the release packages.