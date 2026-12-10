package com.mmplayer.android.plugins.config

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class PluginConfigTest {
    private class FakeStore : SecretStore {
        val data = mutableMapOf<String, String>()
        override fun load(pluginId: String): PluginUserConfig = data[pluginId]?.let { Gson().fromJson(it, PluginUserConfig::class.java) } ?: PluginUserConfig()
        override fun save(pluginId: String, config: PluginUserConfig) { data[pluginId] = Gson().toJson(config) }
        override fun clear(pluginId: String) { data.remove(pluginId) }
    }
    @Test fun matchesExactAndWildcardWithoutSuffixSpoofing() {
        assertTrue(HeaderRules.matches("music.163.com", "MUSIC.163.COM"))
        assertFalse(HeaderRules.matches("music.163.com", "api.music.163.com"))
        assertTrue(HeaderRules.matches("*.bilibili.com", "api.bilibili.com"))
        assertFalse(HeaderRules.matches("*.bilibili.com", "bilibili.com"))
        assertFalse(HeaderRules.matches("*.bilibili.com", "api.bilibili.com.evil.test"))
        assertFalse(HeaderRules.matches("*.bilibili.com", "evilbilibili.com"))
        assertTrue(HeaderRules.matches("例子.测试", "xn--fsqu00a.xn--0zwm56d"))
        listOf("*", "https://music.163.com/", "music.163.com:443", "*bilibili.com").forEach { assertTrue(runCatching { HeaderRules.validatePattern(it) }.isFailure) }
    }
    @Test fun userHeadersOverrideCaseInsensitivelyAndMergeCookiePairs() {
        val rules = listOf(HeaderRule("*.bilibili.com", "cookie", "SESSDATA=user; extra=a=b"), HeaderRule("api.bilibili.com", "Authorization", "Bearer usertoken"))
        val headers = HeaderRules.apply("https://api.bilibili.com/x", mapOf("Cookie" to "buvid3=public; SESSDATA=old", "authorization" to "old", "Referer" to "https://www.bilibili.com/"), rules)
        assertEquals("buvid3=public; SESSDATA=user; extra=a=b", headers["cookie"])
        assertEquals("Bearer usertoken", headers["Authorization"])
        assertFalse(headers.containsKey("Cookie"))
        assertEquals(mapOf("Cookie" to "public"), HeaderRules.apply("https://cdn.bilivideo.com/a", mapOf("Cookie" to "public"), rules))
        assertEquals("a=2; b=3", HeaderRules.mergeCookies("a=1", "a=2; b=3"))
    }
    @Test fun fakeStoreRoundTripsAndEnvUpdatesWithoutRestart() {
        val fake = FakeStore(); val repo = PluginConfigRepository(fake)
        val variables = listOf(UserVariable("cookie", "Cookie", secret = true), UserVariable("name", "Name"))
        val config = PluginUserConfig(mapOf("cookie" to "SESSDATA=firstsecret", "name" to "visible"), listOf(HeaderRule("api.example.com", "Authorization", "Bearer headersecret")))
        repo.save("one", config, variables)
        assertEquals(config, fake.load("one"))
        assertEquals(config, PluginConfigRepository(fake).get("one"))
        assertEquals("visible", repo.env("one", variables)["name"])
        repo.save("one", config.copy(variables = mapOf("cookie" to "SESSDATA=secondsecret")), variables)
        assertEquals("SESSDATA=secondsecret", repo.env("one", variables)["cookie"])
        assertFalse(repo.env("one", listOf(variables[1])).containsKey("cookie"))
        repo.clear("one", variables)
        assertTrue(repo.env("one", variables).isEmpty())
        assertFalse(repo.redact("one", "old firstsecret and secondsecret and headersecret", variables).contains("secret"))
    }
    @Test fun validatesUnknownVariablesAndUnsafeHeadersBeforeSaving() {
        assertTrue(runCatching { PluginConfigRepository.validate(PluginUserConfig(mapOf("unknown" to "value")), emptyList()) }.isFailure)
        listOf(HeaderRule("api.example.com", "Host", "evil.example"), HeaderRule("api.example.com", "Cookie", "token\r\nInjected: yes"), HeaderRule("api.example.com", "invalid name", "value")).forEach { assertTrue(runCatching { HeaderRules.validate(it) }.isFailure) }
    }
    @Test fun clearingCanRecoverFromUnreadableStoreWithoutPlaintextFallback() {
        var cleared = false
        val broken = object : SecretStore {
            override fun load(pluginId: String): PluginUserConfig = error("cannot decrypt")
            override fun save(pluginId: String, config: PluginUserConfig) = Unit
            override fun clear(pluginId: String) { cleared = true }
        }
        val repo = PluginConfigRepository(broken)
        assertTrue(runCatching { repo.get("one") }.isFailure)
        repo.clear("one", emptyList())
        assertTrue(cleared)
        assertEquals(PluginUserConfig(), repo.get("one"))
    }
    @Test fun redactsRawJsonEncodedSecretsAndHeaderLogs() {
        val vars = listOf(UserVariable("token", "Token", secret = true), UserVariable("public", "Public"))
        val config = PluginUserConfig(mapOf("token" to "secret/with space", "public" to "visible-value"), listOf(HeaderRule("a.example.com", "Cookie", "SESSDATA=individualsecret; id=1"), HeaderRule("a.example.com", "Authorization", "Bearer bearer-secret")))
        val text = "secret/with space secret%2Fwith+space individualsecret bearer-secret visible-value\n{\"Cookie\":\"a=short\"}\nAuthorization: Basic anything"
        val cleaned = SecretRedactor.redact(text, SecretRedactor.values(config, vars))
        assertFalse(cleaned.contains("individualsecret"))
        assertFalse(cleaned.contains("bearer-secret"))
        assertFalse(cleaned.contains("secret/with space"))
        assertFalse(cleaned.contains("secret%2Fwith+space"))
        assertFalse(cleaned.contains("a=short"))
        assertTrue(cleaned.contains("visible-value"))
        assertTrue(cleaned.contains("***"))
    }
}
