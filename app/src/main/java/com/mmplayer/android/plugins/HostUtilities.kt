package com.mmplayer.android.plugins

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Pure-Kotlin Base64 (java.util.Base64 needs API 26; android.util.Base64 isn't available in JVM unit tests). */
@OptIn(ExperimentalEncodingApi::class)
object HostUtilities {
    fun base64Encode(text: String): String = Base64.Default.encode(text.toByteArray(Charsets.UTF_8))
    fun base64Decode(text: String): String = decodeBytes(text).toString(Charsets.UTF_8)
    fun encodeBytes(bytes: ByteArray): String = Base64.Default.encode(bytes)
    fun decodeBytes(text: String): ByteArray {
        val clean = text.filterNot(Char::isWhitespace).trimEnd('=')
        return Base64.Default.decode(clean + "=".repeat((4 - clean.length % 4) % 4))
    }
    fun urlEncodeNoPadding(bytes: ByteArray): String = Base64.UrlSafe.encode(bytes).trimEnd('=')
}
