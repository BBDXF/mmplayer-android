package com.mmplayer.android.plugins.config

import java.util.concurrent.ConcurrentHashMap

/** Production is AES-GCM/Keystore; JVM tests provide an in-memory fake, never Android APIs. */
interface SecretStore {
    fun load(pluginId: String): PluginUserConfig
    fun save(pluginId: String, config: PluginUserConfig)
    fun clear(pluginId: String)
}

class PluginConfigRepository(private val store: SecretStore) {
    private val cache = ConcurrentHashMap<String, PluginUserConfig>()
    private val previous = ConcurrentHashMap<String, List<String>>()
    fun get(id: String): PluginUserConfig = synchronized(cache) { cache.getOrPut(id) { store.load(id) } }
    @Synchronized fun save(id: String, config: PluginUserConfig, declarations: List<UserVariable>) {
        validate(config, declarations)
        val old = get(id)
        val safe = config.copy(variables = config.variables.toMap(), headers = config.headers.toList())
        store.save(id, safe)
        remember(id, old, safe, declarations)
        cache[id] = safe
    }
    @Synchronized fun clear(id: String, declarations: List<UserVariable>) {
        val old = runCatching { get(id) }.getOrDefault(PluginUserConfig())
        store.clear(id)
        remember(id, old, PluginUserConfig(), declarations)
        cache[id] = PluginUserConfig()
    }
    fun env(id: String, declarations: List<UserVariable>): Map<String, String> {
        val allowed = declarations.map { it.key }.toSet()
        return get(id).variables.filterKeys { it in allowed }
    }
    fun redact(id: String, text: String, declarations: List<UserVariable>): String {
        val live = get(id)
        return SecretRedactor.redact(text, SecretRedactor.values(live, declarations) + previous[id].orEmpty())
    }
    private fun remember(id: String, old: PluginUserConfig, next: PluginUserConfig, declarations: List<UserVariable>) {
        previous[id] = (previous[id].orEmpty() + SecretRedactor.values(old, declarations) + SecretRedactor.values(next, declarations)).distinct().takeLast(512)
    }
    companion object {
        fun validate(config: PluginUserConfig, declarations: List<UserVariable>) {
            require(config.variables.keys.all { key -> declarations.any { it.key == key } }) { "配置包含未声明的变量" }
            require(config.variables.values.all { it.length <= 65536 } && config.headers.size <= 32) { "配置超过大小限制" }
            config.headers.forEach(HeaderRules::validate)
        }
    }
}
