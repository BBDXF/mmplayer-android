package com.mmplayer.android.plugins

import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HostCryptoTest {
    private fun failure(block: () -> Any?): String = try { block(); "" } catch (e: Exception) { e.message ?: "" }
    private fun opts(vararg pairs: String): JsonObject {
        val obj = JsonObject()
        var i = 0
        while (i < pairs.size) {
            obj.add(pairs[i], JsonPrimitive(pairs[i + 1]))
            i += 2
        }
        return obj
    }

    @Test fun rfc2202HmacMd5Utf8Vector() {
        assertEquals("750c783e6ab0b503eaa86e310a5db738", HostCrypto.hmacMd5("Jefe", "what do ya want for nothing?"))
        assertEquals(32, HostCrypto.hmacMd5("", "empty-key").length)
    }
    @Test fun standardMd5Vectors() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", HostCrypto.md5(""))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", HostCrypto.md5("abc"))
    }
    @Test fun utf8UnicodeAndLeadingZeroBytes() {
        assertEquals("a66565e368f920297ff6fbff0c82d56f", HostCrypto.md5("音乐🎵"))
        assertEquals(32, HostCrypto.md5("abc").length)
    }
    @Test fun shaKnownVectorsAndOutputEncodings() {
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", HostCrypto.sha1("abc"))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", HostCrypto.sha256("abc"))
        assertEquals("ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f", HostCrypto.sha512("abc"))
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", HostCrypto.sha1("abc", "hex"))
        assertEquals("ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0=", HostCrypto.sha256("abc", "base64"))
        assertEquals("unknown output encoding 'utf8' (use hex or base64)", failure { HostCrypto.sha1("abc", "utf8") })
    }
    @Test fun hmacShaVectorsAndEmptyKeyGuard() {
        assertEquals("effcdf6ae5eb2fa2d27416d5f184df9c259a7c79", HostCrypto.hmacSha1("Jefe", "what do ya want for nothing?"))
        assertEquals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843", HostCrypto.hmacSha256("Jefe", "what do ya want for nothing?"))
        assertEquals("7/zfauXrL6LSdBbV8YTfnCWafHk=", HostCrypto.hmacSha1("Jefe", "what do ya want for nothing?", "base64"))
        assertEquals(40, HostCrypto.hmacSha1("", "empty-key").length)
        assertEquals(64, HostCrypto.hmacSha256("", "empty-key").length)
        assertEquals(HostCrypto.hmacSha1("Jefe", "x"), HostCrypto.hmacSha1("Jefe", "x", "hex"))
        assertEquals(HostUtilities.encodeBytes(HostUtilities.hexToBytes(HostCrypto.hmacSha1("", "x"))), HostCrypto.hmacSha1("", "x", "base64"))
    }
    @Test fun aesNistVectors() {
        // SP 800-38A F.1.1 (ECB) and F.2.1 (CBC), padding none, hex in/out.
        assertEquals("e34e76aad075008b88046a40e6da6cda",
            HostCrypto.aesEncrypt("6bc1bee22e409f96e93d7e117393172a", "2b7e151628aed2a6abf7158809cf4f3a",
                opts("mode", "ecb", "padding", "none", "inEnc", "hex", "outEnc", "hex", "keyEnc", "hex")))
        assertEquals("02a640728d8ac4ac6f6164c0649ec42c28b389aa54553126c947d279d6d0e8bc",
            HostCrypto.aesEncrypt("6bc1bee22e409f96e93d7e117393172aae2d8a571e03ac9c9eb76fac45af8e51", "2b7e151628aed2a6abf7158809cf4f3a",
                opts("inEnc", "hex", "outEnc", "hex", "keyEnc", "hex", "padding", "none", "iv", "000102030405060708090a0b0c0d0e0f", "ivEnc", "hex")))
        assertEquals("6bc1bee22e409f96e93d7e117393172a",
            HostCrypto.aesDecrypt("e34e76aad075008b88046a40e6da6cda", "2b7e151628aed2a6abf7158809cf4f3a",
                opts("mode", "ecb", "padding", "none", "inEnc", "hex", "outEnc", "hex", "keyEnc", "hex")))
        assertEquals("6bc1bee22e409f96e93d7e117393172aae2d8a571e03ac9c9eb76fac45af8e51",
            HostCrypto.aesDecrypt("02a640728d8ac4ac6f6164c0649ec42c28b389aa54553126c947d279d6d0e8bc", "2b7e151628aed2a6abf7158809cf4f3a",
                opts("inEnc", "hex", "outEnc", "hex", "keyEnc", "hex", "padding", "none", "iv", "000102030405060708090a0b0c0d0e0f", "ivEnc", "hex")))
    }
    @Test fun aesRoundTripsAcrossModesAndEncodings() {
        val key = "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"
        val iv = "000102030405060708090a0b0c0d0e0f"
        listOf("cbc", "ecb").forEach { mode ->
            listOf("pkcs7", "none").forEach { pad ->
                val text = if (pad == "none") "Sixteen bytes!!!" else "Hello, MmPlayer! 音乐🎵"
                // Hex key/iv (defaults: utf8 in, base64 out on encrypt / utf8 out on decrypt).
                val plain = opts("mode", mode, "padding", pad, "iv", iv, "ivEnc", "hex", "keyEnc", "hex")
                // Decrypt side: the base64 default of encrypt must be decoded as base64 (desktop convention).
                val decPlain = opts("mode", mode, "padding", pad, "iv", iv, "ivEnc", "hex", "keyEnc", "hex", "inEnc", "base64")
                val cipher = HostCrypto.aesEncrypt(text, key, plain)
                assertEquals(text, HostCrypto.aesDecrypt(cipher, key, decPlain))
                // Everything hex, including the plaintext.
                val hexed = opts("mode", mode, "padding", pad, "iv", iv, "ivEnc", "hex", "keyEnc", "hex", "inEnc", "hex", "outEnc", "hex")
                val hexCipher = HostCrypto.aesEncrypt(HostUtilities.hexEncode(text), key, hexed)
                assertEquals(text, HostCrypto.aesDecrypt(hexCipher, key, opts("mode", mode, "padding", pad, "iv", iv, "ivEnc", "hex", "keyEnc", "hex", "inEnc", "hex", "outEnc", "utf8")))
            }
        }
    }
    @Test fun aesErrorsMatchDesktopMessages() {
        val key16 = "1234567890abcdef"
        assertEquals("AES-CBC requires opts.iv", failure { HostCrypto.aesEncrypt("x", key16) })
        assertEquals("aesDecrypt(data, key, opts?) needs data and key", failure { HostCrypto.aesDecrypt("x", null) })
        assertEquals("unknown AES mode 'xyz' (use cbc or ecb)", failure { HostCrypto.aesEncrypt("x", key16, opts("mode", "xyz")) })
        assertEquals("unknown padding 'xyz' (use pkcs7 or none)", failure { HostCrypto.aesEncrypt("x", key16, opts("mode", "ecb", "padding", "xyz")) })
        assertEquals("AES key must be 16, 24 or 32 bytes (got 15)", failure { HostCrypto.aesEncrypt("x", "1234567890abcde", opts("mode", "ecb")) })
        assertEquals("AES-CBC iv must be 16 bytes (got 8)", failure { HostCrypto.aesEncrypt("x", key16, opts("iv", "00010203")) })
        assertEquals("AES input length must be a multiple of 16 when padding is 'none'", failure { HostCrypto.aesEncrypt("fifteen bytes!!", key16, opts("mode", "ecb", "padding", "none")) })
        assertEquals("AES ciphertext length must be a non-zero multiple of 16", failure { HostCrypto.aesDecrypt("", key16, opts("mode", "ecb")) })
        // A 'none'-padded block whose last plaintext byte is 0x00, decrypted with pkcs7 → n = 0 → bad padding.
        val badCipher = HostCrypto.aesEncrypt("Hello!\n\n\n\n\n\n\n\n\n\u0000", key16, opts("mode", "ecb", "padding", "none", "outEnc", "hex"))
        assertEquals("AES decrypt failed: bad padding (wrong key/iv or corrupt data)",
            failure { HostCrypto.aesDecrypt(badCipher, key16, opts("mode", "ecb", "inEnc", "hex")) })
        assertEquals("unknown outEnc 'utf8' (use hex or base64)", failure { HostCrypto.aesEncrypt("x", key16, opts("mode", "ecb", "outEnc", "utf8")) })
        val cipher = HostCrypto.aesEncrypt("Hello!", key16, opts("mode", "ecb", "outEnc", "hex"))
        assertEquals("unknown outEnc 'xyz' (use hex or base64, or utf8)", failure { HostCrypto.aesDecrypt(cipher, key16, opts("mode", "ecb", "inEnc", "hex", "outEnc", "xyz")) })
        assertEquals("data: unknown encoding 'xyz' (use utf8, hex or base64)", failure { HostCrypto.aesEncrypt("x", key16, opts("mode", "ecb", "inEnc", "xyz")) })
        assertEquals("data: invalid hex: odd length", failure { HostCrypto.aesEncrypt("abc", key16, opts("mode", "ecb", "inEnc", "hex")) })
        assertEquals("iv: unknown encoding 'xyz' (use utf8, hex or base64)", failure { HostCrypto.aesEncrypt("x", key16, opts("iv", "0001020304050607", "ivEnc", "xyz")) })
    }
    @Test fun rsaNoPadGoldenAndEdges() {
        val n = "c6a362fbb6f5be52b3083342e2789ad0ee36bcebf645b5eabf890a51b6f77585a3dc150e63a2419a52bba3fc3d5e1bdebcc14f2b5577e700644a8588c5db8b37"
        val golden = "8224382c95c3d62eb581670f978abda05a552d3db964ebcc2ecf93c9526bb54056f8381d9ebc66c756840da58619154265bcd3dc16ed0bf309f7b9b71d878b4c"
        assertEquals(golden, HostCrypto.rsaNoPadEncrypt("1234567890abcdef", n, "10001"))
        // 0x prefixes, uppercase digits and leading zeros are accepted like big_from_hex.
        assertEquals(golden, HostCrypto.rsaNoPadEncrypt("0x1234567890abcdef", "0x" + n.uppercase(), "0X10001"))
        assertEquals(golden, HostCrypto.rsaNoPadEncrypt("00001234567890abcdef", "00" + n, "10001"))
        // Zero data stays zero, left-padded to the modulus byte length.
        assertEquals("0".repeat(128), HostCrypto.rsaNoPadEncrypt("0", n, "10001"))
        assertTrue(failure { HostCrypto.rsaNoPadEncrypt(n, n, "10001") }.contains("RSA data must be smaller than the modulus"))
        assertEquals("modulus is empty", failure { HostCrypto.rsaNoPadEncrypt("1", "", "10001") })
        assertEquals("data is not valid hex", failure { HostCrypto.rsaNoPadEncrypt("zz", n, "10001") })
        assertTrue(failure { HostCrypto.rsaNoPadEncrypt("1", n, "0") }.contains("RSA exponent must be between 1 and 4096 bits"))
        assertTrue(failure { HostCrypto.rsaNoPadEncrypt("1", "1", "10001") }.contains("RSA modulus must be greater than 1"))
    }
    @Test fun randomHexShapesAndBounds() {
        listOf(1, 16, 1024).forEach { n ->
            val hex = HostCrypto.randomHex(n)
            assertEquals(2 * n, hex.length)
            assertTrue(hex.all { it in '0'..'9' || it in 'a'..'f' })
        }
        assertNotEquals(HostCrypto.randomHex(16), HostCrypto.randomHex(16))
        assertTrue(failure { HostCrypto.randomHex(0) }.contains("randomHex: nBytes must be 1..1024"))
        assertTrue(failure { HostCrypto.randomHex(1025) }.contains("randomHex: nBytes must be 1..1024"))
    }
}