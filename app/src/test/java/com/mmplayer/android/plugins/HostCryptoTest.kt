package com.mmplayer.android.plugins

import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import org.junit.Assert.assertEquals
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

    @Test fun shaKnownVectorsAndOutputEncodings() {
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", HostCrypto.sha1("abc"))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", HostCrypto.sha256("abc"))
        assertEquals("ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f", HostCrypto.sha512("abc"))
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", HostCrypto.sha1("abc", "hex"))
        assertEquals("ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0=", HostCrypto.sha256("abc", "base64"))
        assertEquals("unknown output encoding 'utf8' (use hex or base64)", failure { HostCrypto.sha1("abc", "utf8") })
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
}