package com.mmplayer.android.net

import org.junit.Assert.*
import org.junit.Test

/**
 * Pure parsing layer of [ProxyConfig] (no Robolectric in this repo, so the prefs-backed class
 * stays thin and everything testable lives in the companion functions). Semantics ported from
 * the desktop spec: src/net_proxy.h header comment + app/player.ts:142.
 */
class ProxyConfigTest {
    private val url = "https://music.163.com/song"

    // --- parse: unset / none / explicit -------------------------------------------------------

    @Test fun emptyAndBlankAreUnset() {
        assertEquals(ProxySetting.Unset, ProxyConfig.parse(""))
        assertEquals(ProxySetting.Unset, ProxyConfig.parse(null))
        assertEquals(ProxySetting.Unset, ProxyConfig.parse("   "))
    }

    @Test fun noneForcesDirectCaseInsensitively() {
        assertEquals(ProxySetting.Direct, ProxyConfig.parse("none"))
        assertEquals(ProxySetting.Direct, ProxyConfig.parse("NONE"))
        assertEquals(ProxySetting.Direct, ProxyConfig.parse(" none "))
    }

    @Test fun explicitValuesKeepTheirText() {
        assertEquals(ProxySetting.Explicit("127.0.0.1:8888"), ProxyConfig.parse(" 127.0.0.1:8888 "))
        assertEquals(ProxySetting.Explicit("http://h:1"), ProxyConfig.parse("http://h:1"))
        assertEquals(ProxySetting.Explicit("socks5://h:1080"), ProxyConfig.parse("socks5://h:1080"))
    }

    // --- resolve: mpv http-proxy string --------------------------------------------------------

    @Test fun resolveNullForUnsetAndNone() {
        assertNull(ProxyConfig.resolve("", url))
        assertNull(ProxyConfig.resolve(null, url))
        assertNull(ProxyConfig.resolve("none", url))
        assertNull(ProxyConfig.resolve("NONE", url))
    }

    @Test fun resolvePrefixesBareHostPortWithHttp() {
        assertEquals("http://127.0.0.1:8888", ProxyConfig.resolve("127.0.0.1:8888", url))
        assertEquals("http://proxy.example.com:3128", ProxyConfig.resolve("proxy.example.com:3128", url))
    }

    @Test fun resolveKeepsExistingSchemeCaseInsensitively() {
        assertEquals("http://h:1", ProxyConfig.resolve("http://h:1", url))
        assertEquals("https://h:1", ProxyConfig.resolve("https://h:1", url))
        assertEquals("HTTPS://h:1", ProxyConfig.resolve("HTTPS://h:1", url))
        assertEquals("socks5://h:1080", ProxyConfig.resolve("socks5://h:1080", url))
    }

    @Test fun withSchemeMatchesPlayerTsRule() {
        assertEquals("http://h:1", ProxyConfig.withScheme("h:1"))
        // Existing scheme stays as typed (player.ts keeps `px` verbatim).
        assertEquals("HTTP://h:1", ProxyConfig.withScheme("HTTP://h:1"))
        assertEquals("socks5://h:1", ProxyConfig.withScheme("socks5://h:1"))
        // player.ts tests `/^[a-z]+:\/\//i` — "h:1/x" is not a scheme, it gets prefixed.
        assertEquals("http://h:1/x", ProxyConfig.withScheme("h:1/x"))
    }

    // --- hostPort: OkHttp endpoint split ---------------------------------------------------------

    @Test fun hostPortSplitsHostAndPort() {
        assertEquals("127.0.0.1" to 8888, ProxyConfig.hostPort("127.0.0.1:8888"))
        assertEquals("h" to 1, ProxyConfig.hostPort("http://h:1"))
        assertEquals("h" to 1, ProxyConfig.hostPort("socks5://h:1"))
    }

    @Test fun hostPortStripsCredentialsAndPath() {
        assertEquals("h" to 3128, ProxyConfig.hostPort("http://user:pass@h:3128"))
        assertEquals("h" to 3128, ProxyConfig.hostPort("user@h:3128/some/path"))
    }

    @Test fun hostPortDefaultsPortToCurlConvention() {
        assertEquals("proxy.example.com" to ProxyConfig.DEFAULT_PORT, ProxyConfig.hostPort("proxy.example.com"))
        assertEquals("h" to ProxyConfig.DEFAULT_PORT, ProxyConfig.hostPort("http://h"))
        assertEquals("h" to ProxyConfig.DEFAULT_PORT, ProxyConfig.hostPort("h:abc"))
        assertEquals(1080, ProxyConfig.DEFAULT_PORT)
    }

    @Test fun hostPortHandlesIpv6Literals() {
        assertEquals("::1" to 9050, ProxyConfig.hostPort("[::1]:9050"))
        assertEquals("::1" to ProxyConfig.DEFAULT_PORT, ProxyConfig.hostPort("[::1]"))
        assertNull(ProxyConfig.hostPort("[::1"))
    }

    @Test fun hostPortRejectsUnusableValues() {
        assertNull(ProxyConfig.hostPort(""))
        assertNull(ProxyConfig.hostPort("   "))
        assertNull(ProxyConfig.hostPort("http://"))
        assertNull(ProxyConfig.hostPort(":8080"))
        assertNull(ProxyConfig.hostPort("h:0"))
        assertNull(ProxyConfig.hostPort("h:65536"))
        assertNull(ProxyConfig.hostPort("h:-1"))
    }

    // --- socks scheme detection -------------------------------------------------------------------

    @Test fun isSocksDetectsSocksSchemesOnly() {
        assertTrue(ProxyConfig.isSocks("socks5://h:1080"))
        assertTrue(ProxyConfig.isSocks("socks5h://h:1080"))
        assertTrue(ProxyConfig.isSocks("socks4://h"))
        assertTrue(ProxyConfig.isSocks("SOCKS5://h:1080"))
        assertFalse(ProxyConfig.isSocks("http://h:1"))
        assertFalse(ProxyConfig.isSocks("https://h:1"))
        assertFalse(ProxyConfig.isSocks("h:1080"))
    }
}