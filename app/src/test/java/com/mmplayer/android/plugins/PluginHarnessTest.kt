package com.mmplayer.android.plugins

import org.junit.Assert.assertEquals
import org.junit.Test

/** The harness-side half of the host API: the new crypto/util/storage globals PluginManager exposes to scripts. */
class PluginHarnessTest {
    @Test fun harnessExposesTheNewHostGlobals() {
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", PluginScriptHarness.evaluate(null, "crypto.sha1('abc')"))
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", PluginScriptHarness.evaluate(null, "crypto.sha1('abc','hex')"))
        assertEquals(HostUtilities.encodeBytes(java.security.MessageDigest.getInstance("SHA-256").digest("abc".toByteArray(Charsets.UTF_8))),
            PluginScriptHarness.evaluate(null, "crypto.sha256('abc','base64')"))
        assertEquals("effcdf6ae5eb2fa2d27416d5f184df9c259a7c79", PluginScriptHarness.evaluate(null, "crypto.hmacSha1('Jefe','what do ya want for nothing?')"))
        assertEquals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843", PluginScriptHarness.evaluate(null, "crypto.hmacSha256('Jefe','what do ya want for nothing?')"))
        assertEquals("616263", PluginScriptHarness.evaluate(null, "util.hexEncode('abc')"))
        assertEquals("abc", PluginScriptHarness.evaluate(null, "util.hexDecode('616263')"))
        assertEquals("16", PluginScriptHarness.evaluate(null, "crypto.randomHex(8).length"))
        val n = "c6a362fbb6f5be52b3083342e2789ad0ee36bcebf645b5eabf890a51b6f77585a3dc150e63a2419a52bba3fc3d5e1bdebcc14f2b5577e700644a8588c5db8b37"
        assertEquals(HostCrypto.rsaNoPadEncrypt("1234567890abcdef", n, "10001"), PluginScriptHarness.evaluate(null, "crypto.rsaNoPadEncrypt('1234567890abcdef','$n','10001')"))
        // AES round trip through the harness opts conversion (defaults: encrypt base64 out, decrypt utf8 out).
        val key = "0123456789abcdef"; val iv = "abcdef0123456789"
        val cipher = PluginScriptHarness.evaluate(null, "crypto.aesEncrypt('Hello, MmPlayer!','$key',{mode:'cbc',iv:'$iv'})")
        assertEquals("Hello, MmPlayer!", PluginScriptHarness.evaluate(null, "crypto.aesDecrypt('$cipher','$key',{mode:'cbc',iv:'$iv',inEnc:'base64'})"))
        // storage.remove reaches the fixture store.
        assertEquals("null", PluginScriptHarness.evaluate(null, "storage.set('gone',{a:1});storage.remove('gone');JSON.stringify(storage.get('gone'))"))
        assertEquals("{\"a\":1}", PluginScriptHarness.evaluate(null, "storage.set('keep',{a:1});storage.remove('other');JSON.stringify(storage.get('keep'))"))
    }
}