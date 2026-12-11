# mmplayer-android 0.1.1-pre

## 中文

- 播放引擎换装：libmpv 重建——FFmpeg 网络栈 + mbedTLS TLS，在线流恢复播放；C++ 运行时静态链接，去掉 libc++_shared 捆绑
- 修复：首曲播放崩溃（gxx personality）、专辑页导航崩溃、暂停键失效
- 修复：本地歌曲播放权限（SAF 路径直读 + 设置内「本地播放权限」入口）
- 修复：时长全显 0:00（秒/毫秒单位错换）

## English

- Rebuilt libmpv engine: FFmpeg networking + mbedTLS TLS restore online streams; C++ runtime statically linked, libc++_shared bundle dropped
- Fixes: first-song crash (gxx personality), album-route navigation crash, pause key not working
- Fixes: local playback permission (SAF path reads + "Local playback permission" settings row)
- Fixes: duration always 0:00 (seconds/ms unit mix-up)

## Disclaimer

预发布：libmpv 引擎重建（网络栈 + 静态 C++），真机验证中。/ Pre-release: rebuilt libmpv engine (networking + static C++), device verification in progress.