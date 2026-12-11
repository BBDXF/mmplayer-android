package com.mmplayer.android.net

import android.content.Context
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

/**
 * Explicit proxy config layer, ported from the desktop spec (src/net_proxy.h header comment +
 * app/player.ts:142): config value ""/missing = unset (system default), "none" = force direct,
 * anything else = a proxy string ("http://host:port", "host:port", "socks5://...").
 *
 * Desktop also has a Windows WinHTTP/PAC layer with a 60 s resolution cache; Android P1 only
 * implements the explicit config layer — no cache, no system/PAC probing. [resolve]'s `url`
 * parameter exists for API parity with the desktop `netproxy::resolve(url)` and a future
 * system-proxy layer; the config layer ignores it.
 */
sealed interface ProxySetting {
    /** "" or missing: follow the platform default. */
    data object Unset : ProxySetting
    /** "none": force a direct connection. */
    data object Direct : ProxySetting
    /** An explicit proxy string, kept as typed. */
    data class Explicit(val value: String) : ProxySetting
}

class ProxyConfig(context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)

    /** Raw config string; "" / missing = unset. */
    fun raw(): String = prefs.getString(ProxyConfig.KEY, "").orEmpty()

    /** Tri-state setting, read fresh on every call (no caching, no client rebuilds). */
    fun setting(): ProxySetting = ProxyConfig.parse(raw())

    /**
     * Proxy string for mpv's per-loadfile `http-proxy` option (scheme-completed like
     * player.ts:142), or null when the load should go direct / follow the default.
     */
    fun mpvProxy(url: String): String? = ProxyConfig.resolve(raw(), url)

    fun set(value: String) { prefs.edit().putString(ProxyConfig.KEY, value.trim()).apply() }

    companion object {
        const val KEY = "proxy"

        /** curl's default proxy port when a proxy string omits it (net_proxy.cpp hands the
         *  string to libcurl as-is, so "host" alone means port 1080 there too). */
        const val DEFAULT_PORT = 1080

        /**
         * player.ts:142 tests `/^[a-z]+:\/\//i`; that literal misses schemes containing digits
         * (e.g. socks5), so this uses the RFC 3986 scheme grammar — same intent ("already has a
         * scheme:// prefix"), without double-prefixing "socks5://...".
         */
        private val SCHEME_PREFIX = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)
        private val SOCKS_SCHEMES = setOf("socks", "socks4", "socks4a", "socks5", "socks5h")

        fun parse(raw: String?): ProxySetting {
            val value = raw?.trim().orEmpty()
            return when {
                value.isEmpty() -> ProxySetting.Unset
                value.equals("none", ignoreCase = true) -> ProxySetting.Direct
                else -> ProxySetting.Explicit(value)
            }
        }

        /**
         * Proxy string to hand mpv, or null for direct/unset. Scheme completion mirrors
         * player.ts:142: prefix "http://" unless the value already starts with `scheme://`.
         */
        fun resolve(raw: String?, url: String): String? = when (val setting = parse(raw)) {
            is ProxySetting.Explicit -> withScheme(setting.value)
            else -> null
        }

        /** player.ts:142 rule: `/^[a-z]+:\/\//i` test, else prepend "http://". */
        fun withScheme(proxy: String): String =
            if (SCHEME_PREFIX.containsMatchIn(proxy)) proxy else "http://$proxy"

        /** True when the proxy string names a SOCKS scheme (OkHttp needs Proxy.Type.SOCKS). */
        fun isSocks(proxy: String): Boolean =
            proxy.trim().substringBefore("://").lowercase() in SOCKS_SCHEMES

        /**
         * Splits an explicit proxy value into host + port for OkHttp: strips scheme and
         * credentials, tolerates IPv6 literals, defaults the port to [DEFAULT_PORT] (curl
         * convention). Null when no usable host remains.
         */
        fun hostPort(proxy: String): Pair<String, Int>? {
            var value = proxy.trim()
            val schemeEnd = value.indexOf("://")
            if (schemeEnd >= 0) value = value.substring(schemeEnd + 3)
            val at = value.lastIndexOf('@')
            if (at >= 0) value = value.substring(at + 1)
            val slash = value.indexOf('/')
            if (slash >= 0) value = value.substring(0, slash)
            if (value.isEmpty()) return null
            val host: String
            val portText: String
            if (value.startsWith("[")) {
                val close = value.indexOf(']')
                if (close < 0) return null
                host = value.substring(1, close)
                portText = value.substring(close + 1).removePrefix(":")
            } else {
                val colon = value.lastIndexOf(':')
                host = if (colon < 0) value else value.substring(0, colon)
                portText = if (colon < 0) "" else value.substring(colon + 1)
            }
            if (host.isEmpty()) return null
            val port = portText.toIntOrNull() ?: DEFAULT_PORT
            if (port !in 1..65535) return null
            return host to port
        }
    }
}

/**
 * OkHttp ProxySelector that re-reads [ProxyConfig] on every select() call, so a changed proxy
 * value applies without rebuilding the shared client. Mounted on AppContainer.http.
 */
fun proxySelector(config: ProxyConfig): ProxySelector = object : ProxySelector() {
    override fun select(uri: URI): List<Proxy> = when (val setting = config.setting()) {
        is ProxySetting.Unset -> ProxySelector.getDefault()?.select(uri) ?: listOf(Proxy.NO_PROXY)
        ProxySetting.Direct -> listOf(Proxy.NO_PROXY)
        is ProxySetting.Explicit -> {
            val endpoint = ProxyConfig.hostPort(setting.value) ?: return listOf(Proxy.NO_PROXY)
            val type = if (ProxyConfig.isSocks(setting.value)) Proxy.Type.SOCKS else Proxy.Type.HTTP
            listOf(Proxy(type, InetSocketAddress(endpoint.first, endpoint.second)))
        }
    }

    override fun connectFailed(uri: URI, address: SocketAddress?, failure: IOException?) {
        // OkHttp falls back to a direct connection itself; nothing to record.
    }
}