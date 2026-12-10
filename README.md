# mmplayer-android

[中文](README.zh-CN.md)

A portable Android music player: the feature set of the desktop
[mmplayer](https://github.com/BBDXF/mmplayer), the experience of
[andyplayer](https://github.com/BBDXF/andyplayer), playback by
[libmpv](https://github.com/BBDXF/libmmpv) (audiotrack AO) instead of ExoPlayer.

- **UI**: Kotlin / Compose Material 3 — library (SAF folders), fuzzy + pinyin search,
  online sources, queue, synced lyrics, downloads, TV/D-pad.
- **Playback**: libmpv via a small JNI bridge — MediaSessionCompat service, notification,
  AudioFocus, wake lock, background playback.
- **Plugins**: the desktop QuickJS plugin contract, unchanged — 14 built-in `mm.*` music/lyrics
  plugins, install from URL or pasted source, encrypted per-plugin config. See
  [docs/PLUGIN_API.md](docs/PLUGIN_API.md) and [docs/JNI_CONTRACT.md](docs/JNI_CONTRACT.md).

Built on a squashed copy of andyplayer v0.4.1 (credit: BBDXF); the player engine, plugin host
API and the feature set converge on desktop mmplayer v1.3.0. Plan: [docs/PLAN.md](docs/PLAN.md).

Status: **in development** (P0 engine swap). Not released yet.

LGPL note: libmpv/FFmpeg ships under LGPL — see the LICENSES folder of the release packages.