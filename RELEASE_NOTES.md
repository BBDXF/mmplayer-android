# mmplayer-android 0.1.1-pre.5

## 中文

- 插件能力守卫：来源插件缺方法时降级为空结果，不再炸 `undefined.apply` 错误——没有「推荐」的源（Audius / Invidious / 酷我 / Navidrome / QQ音乐 / Radio Browser）打开标签页静默空态 +「该来源不提供推荐」；歌词源同理（缺 getLyric 直接落到歌词插件）
- 图标统一（搭车 pre.4）：启动器 adaptive + 圆标 + 5 密度桶、通知白图标、TV banner 重渲为 mmplayer 品牌
- 0.1.1-pre.3 基础：插件去内置 + 批量 URL 导入（纯求值器宿主）

## English

- Plugin capability guards: a missing plugin method now degrades to an empty result instead of an `undefined.apply` TypeError — sources without recommendations (Audius / Invidious / Kuwo / Navidrome / QQ Music / Radio Browser) open to a quiet empty state with the "no recommendations" hint; same for lyrics (no getLyric → falls through to lyrics plugins)
- Unified branding (carried from 0.1.1-pre.4): adaptive launcher icon + round variant + 5 density buckets, white notification icon, TV banner re-rendered with the mmplayer brand
- Carried over from 0.1.1-pre.3: plugin unbundling + batch URL import (pure-evaluator host)

## Disclaimer

预发布：图标与插件重导路径真机验证中（在线播放已在 0.1.1-pre.2 验证）。/ Pre-release: icons and plugin re-import under device verification (online playback verified in 0.1.1-pre.2).