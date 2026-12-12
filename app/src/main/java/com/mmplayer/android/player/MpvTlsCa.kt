package com.mmplayer.android.player

import android.content.Context
import android.os.Build
import com.mmplayer.android.R
import java.io.File

/**
 * Bundled ISRG Root X1 for the mpv engine on API 23-24 — the same store gap the app-side
 * [com.mmplayer.android.net.X1AugmentedTrustManager] fixes for OkHttp. libmmpv >= v0.1.2
 * merges `tls-ca-file` with the system CA store (before that it replaced), so pointing the
 * option at the bundle adds X1 without dropping the system CAs. Gated to API < 25 and a
 * materialized file: a nonexistent tls-ca-file path would fail every https handshake.
 */
object MpvTlsCa {

    /** Pure gating rule (unit-tested): the option iff API < 25 and the PEM exists. */
    internal fun option(sdkInt: Int, path: String?): String? =
        if (sdkInt < 25 && path != null) "tls-ca-file=$path" else null

    /** Copies the PEM into filesDir (must run before the lazy engine's first create). */
    fun ensure(context: Context): String? {
        if (Build.VERSION.SDK_INT >= 25) return null
        return runCatching {
            val dir = File(context.filesDir, "certs")
            val out = File(dir, "isrg_root_x1.pem")
            if (!out.isFile || out.length() == 0L) {
                dir.mkdirs()
                context.resources.openRawResource(R.raw.isrg_root_x1).use { input ->
                    out.outputStream().use { output -> input.copyTo(output) }
                }
            }
            out.absolutePath
        }.getOrNull()
    }

    fun createOptions(context: Context): Array<String> =
        listOfNotNull(option(Build.VERSION.SDK_INT, ensure(context))).toTypedArray()
}