package com.mmplayer.android.plugins.config

import com.google.gson.Gson
import java.net.URLEncoder

object SecretRedactor {
    fun values(config: PluginUserConfig, declarations: List<UserVariable>): List<String> {
        val secrets = declarations.filter { it.secret }.mapNotNull { config.variables[it.key] } + config.headers.map { it.value }
        val cookieParts = secrets.flatMap { HeaderRules.cookiePairs(it.replace('\n', ';')).values }
        val bearerParts = secrets.mapNotNull { value -> Regex("(?i)^(?:Bearer|Basic)\\s+(.+)$").matchEntire(value)?.groupValues?.get(1) }
        return (secrets + cookieParts + bearerParts).filter { it.length >= 6 }.distinct()
    }
    fun redact(text: String, values: List<String>): String {
        val variants = values.filter { it.length >= 6 }.flatMap { value ->
            val json = Gson().toJson(value).removeSurrounding("\"")
            val url = URLEncoder.encode(value, "UTF-8")
            listOf(value, json, url, url.replace("+", "%20"))
        }.distinct().sortedByDescending(String::length)
        var result = text
        variants.forEach { result = result.replace(it, "***") }
        // Defensive masking if any component logs request headers, even before config is saved.
        result = result.replace(Regex("(?im)([\"']?(?:Cookie|Authorization)[\"']?\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|[^\\r\\n]+)")) { it.groupValues[1] + "***" }
        return result
    }
}
