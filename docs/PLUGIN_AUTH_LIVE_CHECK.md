# 手动认证阶段：匿名每日推荐接口检查

本次用 shell curl、未登录 Cookie `os=pc; appver=2.9.7; NMTID=0` 检查 music.163.com，UA Mozilla/5.0、Referer https://music.163.com/。没有使用或记录用户凭据，原始响应在 gitignored `.local-build/live/auth_*` / `ne_daily_*` / `ne_account.*`。

| GET 接口 | HTTP / JSON | 数据 | 结论 |
|---|---|---|---|
| `/api/v3/discovery/recommend/songs` | 200 / code=200 | data.dailySongs 30 首 | 公开端点可用，但可能是匿名通用推荐，不能证明已登录 |
| `/api/v1/discovery/recommend/songs` | 200 / code=200 | recommend 空数组 | 仅保留为 v3 请求失败时的兼容降级 |
| `/api/nuser/account/get` | 200 / code=200 | account=null，profile=null | 正确判定未登录 |

插件采用 v3 作为每日推荐主接口、v1 为降级，只有 account/get 返回有效账号/profile 才显示「每日推荐」「我的歌单」。有效 Cookie 下的个人收藏夹、歌单、会员音质没有在线验证（没有用户登录凭据），仅用 JVM/Rhino mock 测试流程。此阶段不实现网页登录、Cookie 自动续期或权限绕过。
