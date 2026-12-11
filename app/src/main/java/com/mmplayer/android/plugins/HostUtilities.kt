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

    // ---- hex (desktop js_hex_e/js_hex_d + plugin_crypto.cpp hex_encode/hex_decode)
    fun bytesToHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
    fun hexEncode(text: String): String = bytesToHex(text.toByteArray(Charsets.UTF_8))
    fun hexToBytes(hex: String): ByteArray {
        if (hex.length % 2 != 0) error("invalid hex: odd length")
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val high = hexDigit(hex[2 * i]); val low = hexDigit(hex[2 * i + 1])
            if (high < 0 || low < 0) error("invalid hex digit")
            out[i] = ((high shl 4) or low).toByte()
        }
        return out
    }
    fun hexDecode(hex: String): String = String(hexToBytes(hex), Charsets.UTF_8)
    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
