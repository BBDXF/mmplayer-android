package com.mmplayer.android.plugins.config

import java.net.IDN
import java.net.URI
import java.util.Locale

data class UserVariable(val key: String, val name: String, val hint: String? = null, val secret: Boolean = false, val multiline: Boolean = false)
data class HeaderRule(val domainPattern: String, val headerName: String, val value: String)
data class PluginUserConfig(val variables: Map<String, String> = emptyMap(), val headers: List<HeaderRule> = emptyList())
data class WebLoginPlan(val type: String, val url: String, val cookieDomains: List<String> = emptyList())
data class PluginUserInfo(val name: String, val avatar: String? = null, val vip: Boolean = false)

object HeaderRules {
    private val token = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")
    private val forbidden = setOf("host", "content-length", "transfer-encoding", "connection")
    fun domain(value: String): String = IDN.toASCII(value.trim().trimEnd('.').lowercase(Locale.ROOT))
    fun validatePattern(pattern: String) {
        val clean = if (pattern.startsWith("*.")) pattern.drop(2) else pattern
        require(clean.isNotBlank() && clean.length <= 253 && !clean.contains('*')) { "域名规则只支持精确域名或 *.子域模式" }
        val normalized = runCatching { domain(clean) }.getOrElse { error("域名规则无效") }
        require(normalized.split('.').all { it.matches(Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")) }) { "请输入域名，不含协议、端口或路径" }
    }
    fun matches(pattern: String, host: String): Boolean = runCatching {
        validatePattern(pattern)
        val actual = domain(host)
        if (pattern.startsWith("*.")) actual.endsWith("." + domain(pattern.drop(2))) else actual == domain(pattern)
    }.getOrDefault(false)
    fun validate(rule: HeaderRule) {
        validatePattern(rule.domainPattern)
        require(rule.headerName.matches(token) && rule.headerName.lowercase(Locale.ROOT) !in forbidden) { "请求头名称无效或属于受保护的传输头" }
        require(rule.value.length <= 32768 && rule.value.all { it == '\t' || it.code in 32..126 }) { "请求头值过长或含换行/非 ASCII 字符（请按服务要求编码）" }
    }
    fun cookiePairs(value: String): Map<String, String> = linkedMapOf<String, String>().apply {
        value.split(';').forEach { raw ->
            val pair = raw.trim(); val at = pair.indexOf('=')
            if (at > 0) put(pair.substring(0, at).trim(), pair.substring(at + 1).trim())
        }
    }
    fun mergeCookies(base: String, user: String): String = (cookiePairs(base) + cookiePairs(user)).entries.joinToString("; ") { "${it.key}=${it.value}" }
    fun apply(url: String, base: Map<String, String>, rules: List<HeaderRule>): Map<String, String> {
        val host = URI(url).host ?: return base
        val result = LinkedHashMap(base)
        rules.filter { matches(it.domainPattern, host) }.forEach { rule ->
            val old = result.keys.firstOrNull { it.equals(rule.headerName, true) }
            val value = if (rule.headerName.equals("Cookie", true)) mergeCookies(old?.let(result::get).orEmpty(), rule.value) else rule.value
            if (old != null) result.remove(old)
            result[rule.headerName] = value
        }
        return result
    }
}
