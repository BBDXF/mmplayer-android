package com.mmplayer.android.plugins

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object HostCrypto {
    fun md5(text: String): String = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    fun hmacMd5(key: String, message: String): String {
        val bytes = key.toByteArray(Charsets.UTF_8)
        val mac = Mac.getInstance("HmacMD5")
        // HMAC's zero-padded empty key is equivalent to one zero byte; SecretKeySpec rejects empty.
        mac.init(SecretKeySpec(if (bytes.isEmpty()) byteArrayOf(0) else bytes, "HmacMD5"))
        return mac.doFinal(message.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
