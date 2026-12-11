package com.mmplayer.android.player

/**
 * 「关于」页诊断：引擎版本串。mpv 的 `mpv-version` 属性带前导 "mpv "（如 "mpv 0.38.0"），
 * `ffmpeg-version` 是裸版本号。版本随构建静态，读一次即缓存，设置页不再碰 JNI；
 * 拿不到引擎（连接未就绪）时优雅降级为 null，UI 显示 "—"。
 */
object Diagnostics {

    /** 去掉版本属性值的前导 "mpv " 并 trim；空串/null → null。 */
    fun stripVersionPrefix(s: String?): String? =
        s?.trim()?.removePrefix("mpv ")?.trim()?.ifEmpty { null }

    private val lock = Any()
    @Volatile private var mpvVersion: String? = null
    @Volatile private var ffmpegVersion: String? = null
    @Volatile private var resolved = false

    /**
     * mpv-version / ffmpeg-version（已去前缀），读取一次后缓存。[engine] 为 null 时不动缓存，
     * 之后的调用仍可解析；单个属性读取失败降级为 null。
     */
    fun versions(engine: MpvPlayer?): Pair<String?, String?> {
        if (!resolved) synchronized(lock) {
            if (!resolved && engine != null) {
                mpvVersion = engine.readVersion("mpv-version")
                ffmpegVersion = engine.readVersion("ffmpeg-version")
                resolved = true
            }
        }
        return mpvVersion to ffmpegVersion
    }

    private fun MpvPlayer.readVersion(prop: String): String? = runCatching {
        val el = getProperty(prop)
        stripVersionPrefix(if (el != null && el.isJsonPrimitive) el.asString else null)
    }.getOrNull()
}