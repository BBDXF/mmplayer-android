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

    @Test fun explicitValuesKeepTheirText() {
        assertEquals(ProxySetting.Explicit("127.0.0.1:8888"), ProxyConfig.parse(" 127.0.0.1:8888 "))
        assertEquals(ProxySetting.Explicit("http://h:1"), ProxyConfig.parse("http://h:1"))
        assertEquals(ProxySetting.Explicit("socks5://h:1080"), ProxyConfig.parse("socks5://h:1080"))
    }

    @Test fun resolvePrefixesBareHostPortWithHttp() {
        assertEquals("http://127.0.0.1:8888", ProxyConfig.resolve("127.0.0.1:8888", url))
        assertEquals("http://proxy.example.com:3128", ProxyConfig.resolve("proxy.example.com:3128", url))
    }

    @Test fun hostPortSplitsHostAndPort() {
        assertEquals("127.0.0.1" to 8888, ProxyConfig.hostPort("127.0.0.1:8888"))
        assertEquals("h" to 1, ProxyConfig.hostPort("http://h:1"))
        assertEquals("h" to 1, ProxyConfig.hostPort("socks5://h:1"))
    }
}