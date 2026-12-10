# JNI 桥契约 — libmpv ↔ Kotlin

> P0 的接口合同。C 桥（`app/src/main/cpp/`，lane A）与 Kotlin 引擎（`com.mmplayer.android.player`，lane B）
> 都以此为准；改契约先改本文。

## 库

| 库 | 来源 | 说明 |
|---|---|---|
| `libmpv.so` | libmmpv v0.1.0 music profile，预编译 | `app/src/main/jniLibs/<abi>/libmpv.so`（4 ABI），SONAME 就是 `libmpv.so`，audiotrack AO（JavaVM via misc/jni.c） |
| `libmmplayer_mpv.so` | 仓库内构建（AGP externalNativeBuild + CMake） | `app/src/main/cpp/`，按全路径链接 jniLibs 里的 libmpv.so |

头文件：`app/src/main/cpp/include/mpv/client.h`（+ `stream_cb.h`）。C 侧只允许用 mpv client.h 的 C API
（即 mmplayer 桌面 `src/mod_mpv.cpp` LOADSYM 的那 15 个符号一族）。

加载顺序（Kotlin，`MpvNative` 的 init）：先 `System.loadLibrary("mpv")`，再 `System.loadLibrary("mmplayer_mpv")`。

## Kotlin 声明（`com.mmplayer.android.player.MpvNative`，顶层 external fun 所在文件）

```kotlin
package com.mmplayer.android.player

object MpvNative {
    init {
        System.loadLibrary("mpv")
        System.loadLibrary("mmplayer_mpv")
    }

    /** 桥 ABI 版本，当前 1。 */
    external fun nativeAbiVersion(): Int

    /** "name=value" 对（mpv_set_option_string）。返回 mpv_handle*（jlong）；0 = 失败。 */
    external fun nativeCreate(options: Array<String>): Long

    /** 最近一次 create/command/property 失败的错误文本（mpv_error_string 或 JNI 错误）。 */
    external fun nativeErrorString(handle: Long): String

    external fun nativeDestroy(handle: Long)

    /** mpv_command(args)；结果 node → JSON 字符串；命令出错 → null（文本见 nativeErrorString）。 */
    external fun nativeCommand(handle: Long, args: Array<String>): String?

    /** 返回 mpv 错误码（0 = 成功）。 */
    external fun nativeSetPropertyString(handle: Long, name: String, value: String): Int

    /** 属性 → MPV_FORMAT_NODE → JSON 字符串；不可用/出错 → null。 */
    external fun nativeGetPropertyString(handle: Long, name: String): String?

    /** obsId 任意唯一 long；变化经 wait-event 的 property-change 事件送达（event->data = 属性名）。 */
    external fun nativeObserveProperty(handle: Long, name: String, obsId: Long): Int

    /** mpv_wait_event(handle, timeoutMs/1000.0) → 事件 JSON；超时（MPV_EVENT_NONE）→ null。仅泵线程调用。 */
    external fun nativeWaitEvent(handle: Long, timeoutMs: Long): String?

    /**
     * mpv_set_wakeup_callback：C 侧缓存 JavaVM + MpvNative 的静态方法引用，
     * mpv 内部线程触发时 AttachCurrentThread → CallStaticVoidMethod：
     *   MpvNative.onMpvWakeup()   // Kotlin 侧：post 到泵 Handler
     */
    external fun nativeSetWakeupCallback(handle: Long)

    /** JNI_OnLoad 缓存用；Kotlin object 里声明（无 external 修饰亦可，C 按此名找）。 */
    @JvmStatic fun onMpvWakeup() { /* 由 MpvPlayer 注入实现：post wakeup */ }
}
```

## 事件 JSON

通用：`{"event":"<name>"}`，name 用 `mpv_event_name()`（或按 id switch 的固定名）。

| 事件 | 形状 |
|---|---|
| property-change | `{"event":"property-change","name":"<prop>","value":<json-node>}`；node 为 NONE/未设 → `"value":null` |
| end-file | `{"event":"end-file","reason":<int>,"error":"<文本或空>"}`；error = C 侧缓存的最近错误（command/property 失败 + LOG level≥error 时更新），reason==ERROR 且无缓存 → `""` |
| playback-restart | `{"event":"playback-restart","reason":<int>}`（data1） |
| log | `{"event":"log","prefix":"...","level":"<级别名>","text":"..."}`（data = mpv_event_log_message*） |
| file-loaded / start-file / idle / shutdown / seek / 其余 | `{"event":"<name>"}`（seek 的 data 可不带） |

### node → JSON 编码

- FLAG → true/false；INT64 → 数；DOUBLE → 数（非有限 → null）；STRING / OSD_STRING → JSON 字符串；
- NODE_ARRAY → 数组；NODE_MAP → 对象（key 为字符串）；NONE/缺失 → null。
- 深度上限 64；字符串转义：`\" \\ \n \r \t \b \f` + 控制字符 `\uXXXX`；UTF-8 原样 passthrough。

## 线程模型

- **泵线程**（Kotlin HandlerThread `"mpv-pump"`）：等 wakeup 消息或 ≤250 ms 超时 → `nativeWaitEvent(h, 0)`
  循环排空到 null → 逐个分发。`nativeWaitEvent` 只允许泵线程调。
- **其余 native 调用**（create/command/set/getProperty/observe/destroy）：由 MpvPlayer 串行化发起
  （主线程或任何调用方，mpv 自带锁；契约只要求事件排空在泵线程）。
- **wakeup 回调**：mpv 内部线程（可能无 Java 附着）→ C 侧 AttachCurrentThread → 静态 `onMpvWakeup()`。
- **time-pos 节流**：桥不节流，全量发；Kotlin `MpvPlayer` 节流到 4 Hz（250 ms，保留最新值，到期冲刷），
  与桌面 `mod_mpv.cpp` 行为一致。

## Kotlin 事件模型（MpvPlayer 对上层暴露，Gson 解析）

```kotlin
sealed interface MpvEvent {
    data class PropertyChange(val name: String, val value: JsonElement) : MpvEvent
    data class EndFile(val reason: Int, val error: String?) : MpvEvent
    data object FileLoaded : MpvEvent
    data object StartFile : MpvEvent
    data object Idle : MpvEvent
    data object Shutdown : MpvEvent
    data class PlaybackRestart(val reason: Int) : MpvEvent
    data object Seek : MpvEvent
    data class Log(val prefix: String, val level: String, val text: String) : MpvEvent
}
```

## 建议的 create 选项（lane B 参考，非契约）

music profile 只有 audiotrack AO、无视频后端；建议 `vid=no` 保险，其余网络调优
（demuxer-max-bytes、readahead、cache-secs、network-timeout、stream-lavf-o reconnect 等）
在 create 后按桌面 `mmplayer/app/player.ts:43-54` 的属性清单 setPropertyString。
播放 URL 的 headers/UA/referer 走 `http-header-fields` change-list + `user-agent`/`referrer` 选项，
同 player.ts:134-144。

## 归属

- **lane A**：`app/src/main/cpp/**`（bridge.c 及拆分、CMakeLists 可微调但库名 `mmplayer_mpv` 与链接集不变）。
- **lane B**：`app/src/main/java/**`、AndroidManifest.xml、gradle 依赖（去 media3、加 androidx.media）、assets（P1 换插件）。
- 验证：lane A → `./gradlew :app:externalNativeBuildDebug` 四 ABI 全过；lane B → `./gradlew :app:assembleDebug` + `:app:testDebugUnitTest`；合并后真机门 = 本地 mp3 播放/息屏/通知/耳机键/AudioFocus。