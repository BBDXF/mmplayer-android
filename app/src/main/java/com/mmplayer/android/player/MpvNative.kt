package com.mmplayer.android.player

/**
 * JNI declarations for the libmpv bridge (docs/JNI_CONTRACT.md).
 *
 * Load order: `libc++_shared.so` first, then `libmpv.so`, then `libmmplayer_mpv.so`.
 * The prebuilt `libmpv.so` references `__gxx_personality_v0` (C++ unwinding) without a
 * DT_NEEDED on the STL, so the NDK's `libc++_shared.so` must be loaded into the process
 * before it. The C side caches a static method reference to [onMpvWakeup]; [MpvPlayer]
 * injects the pump-post implementation through [wakeupHook].
 */
object MpvNative {
    init {
        System.loadLibrary("c++_shared")
        System.loadLibrary("mpv")
        System.loadLibrary("mmplayer_mpv")
        val abi = nativeAbiVersion()
        require(abi == 1) { "mmplayer_mpv bridge ABI $abi, expected 1" }
    }

    /** Bridge ABI version, currently 1. */
    external fun nativeAbiVersion(): Int

    /** "name=value" pairs (mpv_set_option_string). Returns mpv_handle* (jlong); 0 = failure. */
    external fun nativeCreate(options: Array<String>): Long

    /** Error text of the most recent failed create/command/property call (mpv_error_string or JNI error). */
    external fun nativeErrorString(handle: Long): String

    external fun nativeDestroy(handle: Long)

    /** mpv_command(args); result node → JSON string; command error → null (text via nativeErrorString). */
    external fun nativeCommand(handle: Long, args: Array<String>): String?

    /** Returns the mpv error code (0 = success). */
    external fun nativeSetPropertyString(handle: Long, name: String, value: String): Int

    /** Property → MPV_FORMAT_NODE → JSON string; unavailable/error → null. */
    external fun nativeGetPropertyString(handle: Long, name: String): String?

    /** obsId is any unique long; changes arrive through wait-event's property-change (event->data = prop name). */
    external fun nativeObserveProperty(handle: Long, name: String, obsId: Long): Int

    /** mpv_wait_event(handle, timeoutMs/1000.0) → event JSON; timeout (MPV_EVENT_NONE) → null. Pump thread only. */
    external fun nativeWaitEvent(handle: Long, timeoutMs: Long): String?

    /**
     * mpv_set_wakeup_callback: the C side caches the JavaVM + a static reference to this
     * method; mpv's internal threads trigger it via AttachCurrentThread → CallStaticVoidMethod.
     */
    external fun nativeSetWakeupCallback(handle: Long)

    /** Injected by MpvPlayer: posts a drain to the pump handler. May run on any thread. */
    @Volatile
    var wakeupHook: (() -> Unit)? = null

    @JvmStatic
    fun onMpvWakeup() {
        wakeupHook?.invoke()
    }
}