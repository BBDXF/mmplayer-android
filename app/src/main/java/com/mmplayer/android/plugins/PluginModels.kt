package com.mmplayer.android.plugins

import com.mmplayer.android.data.Song
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mmplayer.android.plugins.config.UserVariable
import com.mmplayer.android.plugins.config.WebLoginPlan
import com.mmplayer.android.plugins.config.HeaderRules

data class PluginMetadata(val id: String, val name: String, val version: String, val type: String, val author: String? = null,
    val description: String? = null, val capabilities: Set<String> = emptySet(), val searchTypes: List<String> = emptyList(),
    val userVariables: List<UserVariable> = emptyList(), val login: WebLoginPlan? = null)
data class InstalledPlugin(val metadata: PluginMetadata, val enabled: Boolean = true, val builtin: Boolean = false)
data class PluginPage(val items: List<Song>, val hasMore: Boolean, val albums: List<Album> = emptyList())
data class Album(val id: String, val title: String, val artist: String = "", val artwork: String? = null, val description: String = "", val count: Int = 0, val extra: com.google.gson.JsonElement? = null)
data class AlbumPage(val album: Album, val items: List<Song>, val hasMore: Boolean, val albums: List<Album> = emptyList())
data class AlbumSearchPage(val items: List<Album>, val hasMore: Boolean)
data class RecommendCategory(val id: String, val name: String, val children: List<RecommendCategory> = emptyList()) {
    fun firstLeaf(): RecommendCategory = children.firstOrNull()?.firstLeaf() ?: this
    fun contains(id: String?): Boolean = this.id == id || children.any { it.contains(id) }
}
data class AudioQuality(val id: String, val label: String)
data class ResolvedLink(val kind: String, val song: Song? = null, val album: Album? = null)
data class MediaSourceResult(val url: String, val headers: Map<String, String> = emptyMap(), val quality: AudioQuality? = null, val backupUrls: List<String> = emptyList(), val preview: Boolean = false, val mime: String? = null)
data class PluginLog(val time: Long, val pluginId: String, val level: String, val message: String)

object PluginJson {
    val gson = Gson()
    fun metadata(json: String): PluginMetadata {
        val obj = JsonParser.parseString(json).asJsonObject
        fun required(key: String) = obj.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString?.trim()
            ?.takeIf { it.isNotEmpty() } ?: error("插件缺少 $key")
        val id = required("id")
        require(id.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,79}"))) { "插件 id 只能使用字母、数字、点、横线和下划线（最长 80）" }
        val type = required("type")
        require(type in setOf("music", "lyrics")) { "插件 type 必须是 music 或 lyrics" }
        fun has(method: String) = obj.get(method)?.asBoolean == true
        if (type == "music") listOf("search", "getMediaSource").forEach { require(has(it)) { "插件缺少方法 $it" } }
        // Lyrics plugins only search and fetch; the host scores and picks candidates.
        else listOf("searchLyrics", "getLyricById").forEach { require(has(it)) { "歌词插件缺少方法 $it" } }
        val name = required("name"); val version = required("version")
        require(name.length <= 100 && version.length <= 40) { "插件名称或版本过长" }
        val capabilities = listOf("recommend", "search", "getRecommendCategories", "getAlbumInfo", "resolveUrl", "getQualities", "getMediaSource", "getLyric", "searchLyrics", "getLyricById", "onConfigChanged", "getUserInfo")
            .filter { obj.get(it)?.asBoolean == true }.toSet()
        val declared = obj.get("searchTypes")?.takeUnless { it.isJsonNull }?.asJsonArray?.map { it.asString }?.distinct()
        val searchTypes = if (type != "music") emptyList() else declared ?: if ("getAlbumInfo" in capabilities) listOf("song", "album") else listOf("song")
        require(type != "music" || (searchTypes.isNotEmpty() && searchTypes.all { it in listOf("song", "album", "playlist") })) { "searchTypes 必须包含 song/album/playlist 中的有效类型" }
        require(searchTypes.none { it != "song" } || "getAlbumInfo" in capabilities) { "专辑/歌单搜索需要 getAlbumInfo" }
        val variables = obj.get("userVariables")?.takeUnless { it.isJsonNull }?.asJsonArray?.map { element ->
            val variable = element.asJsonObject
            fun string(key: String) = variable.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
            val key = string("key") ?: error("变量缺少 key")
            val label = string("name") ?: error("变量缺少 name")
            require(key.matches(Regex("[A-Za-z_][A-Za-z0-9_]{0,79}")) && label.isNotBlank() && label.length <= 100) { "变量 key/name 无效" }
            require(variable.get("hint")?.let { it.isJsonNull || (it.isJsonPrimitive && it.asJsonPrimitive.isString) } != false) { "变量 hint 必须是字符串" }
            for (flag in listOf("secret", "multiline")) require(variable.get(flag)?.let { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean } != false) { "变量 secret/multiline 必须是布尔值" }
            UserVariable(key, label, string("hint")?.take(1000), variable.get("secret")?.asBoolean ?: false, variable.get("multiline")?.asBoolean ?: false)
        }.orEmpty()
        require(variables.size <= 30 && variables.map { it.key }.distinct().size == variables.size) { "变量过多或 key 重复" }
        val login = obj.get("login")?.takeUnless { it.isJsonNull }?.let { gson.fromJson(it, WebLoginPlan::class.java) }
        if (login != null) {
            require(login.type == "webview") { "login.type 目前仅接受计划中的 webview" }
            val url = java.net.URI(login.url)
            require(url.scheme in listOf("https", "http") && !url.host.isNullOrBlank()) { "login.url 无效" }
            login.cookieDomains.orEmpty().forEach(HeaderRules::validatePattern)
        }
        val description = obj.get("description")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString?.trim()?.takeIf { it.isNotEmpty() }
        return PluginMetadata(id, name, version, type, obj.get("author")?.takeUnless { it.isJsonNull }?.asString, description, capabilities, searchTypes, variables, login?.copy(cookieDomains = login.cookieDomains.orEmpty()))
    }

    fun song(pluginId: String, value: JsonObject): Song {
        fun text(key: String, fallback: String = "") = value.get(key)?.takeUnless { it.isJsonNull }?.asString ?: fallback
        val remoteId = text("id")
        require(remoteId.isNotBlank() && text("title").isNotBlank()) { "歌曲缺少 id 或 title" }
        require(remoteId.length <= 500 && text("title").length <= 500) { "歌曲 id/title 过长" }
        require(value.get("live")?.let { it.isJsonNull || (it.isJsonPrimitive && it.asJsonPrimitive.isBoolean) } != false) { "live 必须是布尔值" }
        val json = value.toString()
        // Stable identity is separate from a potentially expiring media URL.
        val id = "plugin:$pluginId:${HostUtilities.urlEncodeNoPadding(remoteId.toByteArray(Charsets.UTF_8))}"
        return Song(id, "https://mm.invalid/plugin/$pluginId/$id", text("title"), text("artist", "未知歌手").ifBlank { "未知歌手" }, text("album"),
            value.get("duration")?.takeUnless { it.isJsonNull }?.asLong?.coerceAtLeast(0) ?: 0,
            isOnline = true, pluginId = pluginId, sourceJson = json)
    }

    fun page(pluginId: String, json: String): PluginPage {
        val obj = JsonParser.parseString(json).asJsonObject
        val items = obj.get("items")?.takeUnless { it.isJsonNull }?.asJsonArray ?: com.google.gson.JsonArray()
        val albums = obj.get("albums")?.takeUnless { it.isJsonNull }?.asJsonArray ?: com.google.gson.JsonArray()
        require(obj.has("items") || obj.has("albums")) { "插件结果缺少 items/albums" }
        require(items.size() <= 500) { "单页歌曲超过 500 首" }
        require(albums.size() <= 500) { "单页专辑超过 500 个" }
        return PluginPage(items.map { song(pluginId, it.asJsonObject) }, obj.get("hasMore")?.asBoolean ?: false, albums.map(::album))
    }

    fun source(json: String): MediaSourceResult {
        val obj = JsonParser.parseString(json).asJsonObject
        val url = obj.get("url")?.asString ?: error("插件没有返回媒体地址")
        val uri = java.net.URI(url)
        require(uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrBlank()) { "媒体地址必须是 HTTP/HTTPS" }
        val headers = obj.getAsJsonObject("headers")?.entrySet()?.associate { it.key to it.value.asString }.orEmpty()
        val quality = obj.get("quality")?.takeUnless { it.isJsonNull }?.let { PluginJson.quality(it) }
        val backups = obj.getAsJsonArray("backupUrls")?.map { it.asString }?.distinct()?.take(8).orEmpty()
        backups.forEach { candidate ->
            val backup = java.net.URI(candidate)
            require(backup.scheme?.lowercase() in setOf("http", "https") && !backup.host.isNullOrBlank()) { "备用媒体地址必须是 HTTP/HTTPS" }
        }
        val preview = obj.get("preview")?.takeUnless { it.isJsonNull }?.asBoolean ?: false
        val mime = obj.get("mime")?.takeUnless { it.isJsonNull }?.asString
        require(mime == null || mime.startsWith("audio/") || mime.startsWith("application/")) { "无效音频 mime" }
        return MediaSourceResult(url, headers, quality, backups, preview, mime)
    }
    fun songJson(song: Song): String = gson.toJson(song)
    fun decodeSong(json: String): Song = gson.fromJson(json, Song::class.java)
    fun artwork(song: Song): String? = runCatching { JsonParser.parseString(song.sourceJson).asJsonObject.get("artwork")?.asString }.getOrNull()
    fun isLive(song: Song): Boolean = runCatching { JsonParser.parseString(song.sourceJson).asJsonObject.get("live")?.asBoolean ?: false }.getOrDefault(false)
    fun categories(json: String): List<RecommendCategory> {
        val ids = mutableSetOf<String>()
        fun parse(value: com.google.gson.JsonElement, depth: Int): RecommendCategory {
            require(depth <= 2) { "推荐分类最多两级" }
            val obj = value.asJsonObject
            val id = obj.get("id")?.asString ?: error("分类缺少 id")
            val name = obj.get("name")?.asString ?: error("分类缺少 name")
            require(id.isNotBlank() && name.isNotBlank() && ids.add(id)) { "分类 id/name 无效或 id 重复" }
            val children = obj.get("children")?.takeUnless { it.isJsonNull }?.asJsonArray?.map { parse(it, depth + 1) }.orEmpty()
            require(children.size <= 200) { "子分类超过 200 个" }
            return RecommendCategory(id, name, children)
        }
        return JsonParser.parseString(json).asJsonArray.map { parse(it, 1) }.also { require(it.size <= 200) { "分类过多" } }
    }
    fun album(value: com.google.gson.JsonElement): Album {
        val result = gson.fromJson(value, Album::class.java)
        require(!result.id.isNullOrBlank() && !result.title.isNullOrBlank()) { "专辑缺少 id/title" }
        require(result.id.length <= 500 && result.title.length <= 500) { "专辑 id/title 过长" }
        return result.copy(artist = result.artist.orEmpty(), description = result.description.orEmpty(), count = result.count.coerceAtLeast(0))
    }
    fun albumPage(pluginId: String, json: String): AlbumPage {
        val obj = JsonParser.parseString(json).asJsonObject
        val items = obj.getAsJsonArray("items") ?: error("专辑结果缺少 items")
        require(items.size() <= 500) { "单页歌曲超过 500 首" }
        return AlbumPage(album(obj.get("album")), items.map { song(pluginId, it.asJsonObject) }, obj.get("hasMore")?.asBoolean ?: false,
            obj.getAsJsonArray("albums")?.map(::album).orEmpty())
    }
    fun albumSearch(json: String): AlbumSearchPage {
        val obj = JsonParser.parseString(json).asJsonObject
        val items = obj.getAsJsonArray("items") ?: error("专辑搜索缺少 items")
        require(items.size() <= 500) { "单页专辑超过 500 个" }
        return AlbumSearchPage(items.map(::album), obj.get("hasMore")?.asBoolean ?: false)
    }
    fun albumRef(song: Song): Album? = runCatching { album(JsonParser.parseString(song.sourceJson).asJsonObject.get("albumRef")) }.getOrNull()
    fun qualityOverride(song: Song): String? = runCatching { JsonParser.parseString(song.sourceJson).asJsonObject.get("_mmQualityId")?.asString }.getOrNull()
    /** Resolve chain (desktop onlinepage.tsx:282-318 + PluginManager.resolve): explicit argument > per-song override > plugin preference; "highest"/blank = the plugin default. */
    fun requestedQuality(song: Song, qualityId: String?, preferred: String?): String? =
        (qualityId ?: qualityOverride(song) ?: preferred)?.takeUnless { it == "highest" || it.isBlank() }
    fun withQuality(song: Song, id: String): Song {
        val obj = JsonParser.parseString(song.sourceJson ?: error("歌曲缺少插件来源")).asJsonObject
        obj.addProperty("_mmQualityId", id)
        return song.copy(sourceJson = obj.toString())
    }
    fun pluginArgument(song: Song): com.google.gson.JsonElement = JsonParser.parseString(song.sourceJson ?: error("歌曲缺少插件来源")).asJsonObject.apply { remove("_mmQualityId") }
    fun quality(value: com.google.gson.JsonElement): AudioQuality = gson.fromJson(value, AudioQuality::class.java).also {
        require(!it.id.isNullOrBlank() && !it.label.isNullOrBlank()) { "音质缺少 id/label" }
    }
}
