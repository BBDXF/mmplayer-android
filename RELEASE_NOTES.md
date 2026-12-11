# mmplayer-android 0.1.1-pre.3

## 中文

- 插件去内置：APK 不再捆绑任何插件 JS（原 8 内置 + 2 公共库），宿主成为纯求值器——对齐桌面 mod_plugin；公共库降级为 JVM 测试 fixture
- URL 批量导入：「安装插件」对话框每行一个地址，逐个安装并汇总成功/失败；GitHub blob 链接自动转 raw
- 旧内置条目（builtin.*）可删除：国内电台照常工作；哔哩哔哩/网易云/歌词在搜索播放时报未定义——删掉重导 dev-plugin 分支的 mm.* 版本
- 0.1.1-pre.2 基础：在线播放修复（restart 循环 + 网络调优）

## English

- No bundled plugins: the APK ships zero plugin JS (was 8 built-ins + 2 shared libs); the host is a pure evaluator, aligned with desktop mod_plugin — shared libs demoted to JVM test fixtures
- Batch URL import: paste multiple addresses in the install dialog (one per line), installed sequentially with a success/failure summary; GitHub blob URLs auto-rewritten to raw
- Legacy builtin.* entries are now deletable: radio keeps working; bilibili/netease/lyrics fail on search/playback — delete and re-import the mm.* versions from the dev-plugin branch
- Carried over from 0.1.1-pre.2: online playback fixes (restart loop + network tuning)

## Disclaimer

预发布：插件重导路径真机验证中（在线播放已在 0.1.1-pre.2 验证）。/ Pre-release: plugin re-import under device verification (online playback verified in 0.1.1-pre.2).