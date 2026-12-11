package com.mmplayer.android.plugins

import com.google.gson.JsonObject
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Host-side crypto for the plugin sandbox. Mirrors the desktop host
 * (mod_plugin.cpp js_md5/js_sha/js_hmac_sha/js_aes/js_rsa/js_rand_hex + plugin_crypto.cpp);
 * error messages match the desktop where the C++ source spells them out.
 */
object HostCrypto {
    private val random = SecureRandom()

    private fun hex(bytes: ByteArray): String = HostUtilities.bytesToHex(bytes)

    private fun digest(algorithm: String, text: String): ByteArray =
        MessageDigest.getInstance(algorithm).digest(text.toByteArray(Charsets.UTF_8))

    /** js_sha/js_hmac_sha output encoding: hex (default) or base64; anything else throws like the desktop TypeError. */
    private fun hashOut(raw: ByteArray, enc: String?): String = when (enc) {
        null, "hex" -> hex(raw)
        "base64" -> HostUtilities.encodeBytes(raw)
        else -> error("unknown output encoding '$enc' (use hex or base64)")
    }

    fun md5(text: String): String = hex(MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8)))
    fun sha1(text: String, enc: String? = null): String = hashOut(digest("SHA-1", text), enc)
    fun sha256(text: String, enc: String? = null): String = hashOut(digest("SHA-256", text), enc)
    fun sha512(text: String, enc: String? = null): String = hashOut(digest("SHA-512", text), enc)

    private fun hmac(algorithm: String, key: String, message: String, enc: String?): String {
        val bytes = key.toByteArray(Charsets.UTF_8)
        val mac = Mac.getInstance(algorithm)
        // HMAC's zero-padded empty key is equivalent to one zero byte; SecretKeySpec rejects empty.
        mac.init(SecretKeySpec(if (bytes.isEmpty()) byteArrayOf(0) else bytes, algorithm))
        return hashOut(mac.doFinal(message.toByteArray(Charsets.UTF_8)), enc)
    }
    fun hmacMd5(key: String, message: String): String = hmac("HmacMD5", key, message, null)
    fun hmacSha1(key: String, message: String, enc: String? = null): String = hmac("HmacSHA1", key, message, enc)
    fun hmacSha256(key: String, message: String, enc: String? = null): String = hmac("HmacSHA256", key, message, enc)

    // ---- AES (desktop js_aes): opts {mode, padding, inEnc, keyEnc, iv, ivEnc, outEnc}
    /** opt_str: the option counts as "given" only when present and not null/undefined. */
    private fun optStr(opts: JsonObject?, key: String, def: String): Pair<String, Boolean> {
        val value = opts?.get(key) ?: return def to false
        if (value.isJsonNull) return def to false
        return value.asString to true
    }

    /** dec_enc: utf8/utf-8 raw, hex or base64 decoded; failures are prefixed "data:/key:/iv: " like the desktop. */
    private fun decEnc(text: String, enc: String, what: String): ByteArray = try {
        when (enc) {
            "utf8", "utf-8" -> text.toByteArray(Charsets.UTF_8)
            "hex" -> HostUtilities.hexToBytes(text)
            "base64" -> try { HostUtilities.decodeBytes(text) } catch (e: Exception) { error("invalid base64") }
            else -> error("unknown encoding '$enc' (use utf8, hex or base64)")
        }
    } catch (e: Exception) {
        error("$what: ${e.message}")
    }

    private fun aesCrypt(encrypt: Boolean, data: String, key: String?, opts: JsonObject?): String {
        if (key == null) error("aes${if (encrypt) "Encrypt" else "Decrypt"}(data, key, opts?) needs data and key")
        val mode = optStr(opts, "mode", "cbc").first
        val padding = optStr(opts, "padding", "pkcs7").first
        if (mode != "cbc" && mode != "ecb") error("unknown AES mode '$mode' (use cbc or ecb)")
        if (padding != "pkcs7" && padding != "none") error("unknown padding '$padding' (use pkcs7 or none)")
        val pkcs7 = padding == "pkcs7"
        val input = decEnc(data, optStr(opts, "inEnc", "utf8").first, "data")
        val keyBytes = decEnc(key, optStr(opts, "keyEnc", "utf8").first, "key")
        if (keyBytes.size != 16 && keyBytes.size != 24 && keyBytes.size != 32) error("AES key must be 16, 24 or 32 bytes (got ${keyBytes.size})")
        val ivSpec = if (mode == "ecb") null else {
            val (ivText, given) = optStr(opts, "iv", "")
            if (!given) error("AES-CBC requires opts.iv")
            val ivBytes = decEnc(ivText, optStr(opts, "ivEnc", "utf8").first, "iv")
            if (ivBytes.size != 16) error("AES-CBC iv must be 16 bytes (got ${ivBytes.size})")
            IvParameterSpec(ivBytes)
        }
        // Padding handled by hand (NoPadding cipher) so the error messages match plugin_crypto.cpp.
        val block = if (encrypt) {
            if (pkcs7) {
                val count = 16 - input.size % 16
                input + ByteArray(count) { count.toByte() }
            } else {
                if (input.size % 16 != 0) error("AES input length must be a multiple of 16 when padding is 'none'")
                input
            }
        } else {
            if (input.size % 16 != 0 || (pkcs7 && input.isEmpty())) error("AES ciphertext length must be a non-zero multiple of 16")
            input
        }
        val cipher = Cipher.getInstance(if (mode == "ecb") "AES/ECB/NoPadding" else "AES/CBC/NoPadding")
        val spec = SecretKeySpec(keyBytes, "AES")
        if (ivSpec == null) cipher.init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, spec)
        else cipher.init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, spec, ivSpec)
        var out = cipher.doFinal(block)
        if (!encrypt && pkcs7) {
            val count = out.last().toInt() and 255
            if (count < 1 || count > 16 || count > out.size || out.copyOfRange(out.size - count, out.size).any { it.toInt() != count })
                error("AES decrypt failed: bad padding (wrong key/iv or corrupt data)")
            out = out.copyOfRange(0, out.size - count)
        }
        val outEnc = optStr(opts, "outEnc", if (encrypt) "base64" else "utf8").first
        return when {
            outEnc == "hex" -> hex(out)
            outEnc == "base64" -> HostUtilities.encodeBytes(out)
            !encrypt && (outEnc == "utf8" || outEnc == "utf-8") -> String(out, Charsets.UTF_8)
            else -> error("unknown outEnc '$outEnc' (use hex or base64${if (encrypt) "" else ", or utf8"})")
        }
    }
    fun aesEncrypt(data: String, key: String?, opts: JsonObject? = null): String = aesCrypt(true, data, key, opts)
    fun aesDecrypt(data: String, key: String?, opts: JsonObject? = null): String = aesCrypt(false, data, key, opts)

    // ---- RSA (desktop js_rsa + plugin_crypto.cpp rsa_nopad_hex): textbook data^e mod n, all hex, no padding.
    fun rsaNoPadEncrypt(dataHex: String, modHex: String, expHex: String): String {
        fun big(text: String, what: String): BigInteger {
            var value = text
            if (value.length >= 2 && value[0] == '0' && (value[1] == 'x' || value[1] == 'X')) value = value.substring(2)
            if (value.isEmpty()) error("$what is empty")
            if (value.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) error("$what is not valid hex")
            return BigInteger(value, 16)
        }
        val modulus = big(modHex, "modulus")
        val data = big(dataHex, "data")
        val exponent = big(expHex, "exponent")
        val bits = modulus.bitLength()
        if (bits < 2) error("RSA modulus must be greater than 1")
        if (bits > 4096) error("RSA modulus too large (max 4096 bits)")
        if (exponent.bitLength() == 0 || exponent.bitLength() > 4096) error("RSA exponent must be between 1 and 4096 bits")
        if (data >= modulus) error("RSA data must be smaller than the modulus")
        val result = data.modPow(exponent, modulus)
        // Output is left-padded to the modulus byte length, like the C++ fixed-width big integers.
        val bytes = (bits + 7) / 8
        var raw = result.toByteArray()
        val start = raw.indexOfFirst { it != 0.toByte() }.let { if (it < 0) raw.size - 1 else it }
        raw = raw.copyOfRange(start, raw.size)
        val out = ByteArray(bytes)
        raw.copyInto(out, bytes - raw.size)
        return hex(out)
    }

    fun randomHex(nBytes: Int): String {
        if (nBytes < 1 || nBytes > 1024) error("randomHex: nBytes must be 1..1024")
        val bytes = ByteArray(nBytes)
        random.nextBytes(bytes)
        return hex(bytes)
    }
}