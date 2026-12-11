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
}