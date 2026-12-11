package com.mmplayer.android.plugins

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import android.util.Log
import com.mmplayer.android.data.Song
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.whl.quickjs.android.QuickJSLoader
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.QuickJSContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.io.File
import java.util.concurrent.*
import com.mmplayer.android.plugins.config.*

class PluginManager(private val context: Context, val httpClient: OkHttpClient, secretStore: SecretStore = KeystoreSecretStore(context)) {
    private val configs = PluginConfigRepository(secretStore)
    private val clients = ConcurrentHashMap<String, OkHttpClient>()
    data class ConfigChange(val pluginId: String, val revision: Long)
    private val _configChanges = MutableStateFlow<ConfigChange?>(null)
    val configChanges = _configChanges.asStateFlow()
    fun scopedClient(id: String?): OkHttpClient = if (id == null) httpClient else synchronized(clients) { clients.getOrPut(id) { PluginHttpAuth.client(httpClient) { configs.get(id) } } }
    fun config(id: String): PluginUserConfig = configs.get(id)
    private fun variables(id: String): List<UserVariable> = _plugins.value.find { it.metadata.id == id }?.metadata?.userVariables.orEmpty()
    fun safeMessage(id: String, text: String): String {
        var result = runCatching { configs.redact(id, text, variables(id)) }.getOrElse { SecretRedactor.redact(text, emptyList()) }
        for (plugin in _plugins.value.filter { it.metadata.id != id }) result = runCatching { configs.redact(plugin.metadata.id, result, plugin.metadata.userVariables) }.getOrDefault(result)
        return result
    }
    suspend fun saveConfig(id: String, config: PluginUserConfig): String? = withContext(Dispatchers.IO) {
        require(_plugins.value.any { it.metadata.id == id }) { "插件不存在" }
        configs.save(id, config, variables(id))
        afterConfigChanged(id)
    }
    suspend fun clearConfig(id: String): String? = withContext(Dispatchers.IO) {
        configs.clear(id, variables(id))
        afterConfigChanged(id)
    }
    private suspend fun afterConfigChanged(id: String): String? {
        _knownQualities.value = _knownQualities.value - id
        _logs.value = _logs.value.map { it.copy(message = safeMessage(it.pluginId, it.message)) }
        var warning: String? = null
        if (supports(id, "onConfigChanged") && _plugins.value.any { it.metadata.id == id && it.enabled }) {
            try { invoke(id, "onConfigChanged", emptyList()) }
            catch (_: Exception) { warning = "配置已保存，但插件刷新失败；请查看脱敏日志" }
        }
        // Publish UI refresh only after the plugin invalidated its account/category cache.
        _configChanges.value = ConfigChange(id, (_configChanges.value?.revision ?: 0) + 1)
        return warning
    }
    suspend fun getUserInfo(id: String): PluginUserInfo? {
        if (!supports(id, "getUserInfo") || _plugins.value.none { it.metadata.id == id && it.enabled }) return null
        val result = JsonParser.parseString(invoke(id, "getUserInfo", emptyList()))
        if (result.isJsonNull) return null
        val info = PluginJson.gson.fromJson(result, PluginUserInfo::class.java)
        require(!info.name.isNullOrBlank() && info.name.length <= 200) { "用户信息缺少有效 name" }
        return info
    }
    private val directory = File(context.filesDir, "plugins").apply { mkdirs() }
    private val registry = context.getSharedPreferences("plugin_registry", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val ready = kotlinx.coroutines.CompletableDeferred<Unit>()
    private val runtimes = ConcurrentHashMap<String, Runtime>()
    private val poisoned = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val _plugins = MutableStateFlow(loadRegistry())
    val plugins = _plugins.asStateFlow()
    private val _logs = MutableStateFlow<List<PluginLog>>(emptyList())
    val logs = _logs.asStateFlow()
    private val qualityPreferences = context.getSharedPreferences("plugin_qualities", Context.MODE_PRIVATE)
    private val _preferred = MutableStateFlow(qualityPreferences.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap())
    val preferredQualities = _preferred.asStateFlow()
    private val _knownQualities = MutableStateFlow<Map<String, List<AudioQuality>>>(emptyMap())
    val knownQualities = _knownQualities.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    fun clearMessage() { _message.value = null }
    private val orderPreferences = context.getSharedPreferences("lyrics_priority", Context.MODE_PRIVATE)
    private val _lyricsOrder = MutableStateFlow(runCatching {
        JsonParser.parseString(orderPreferences.getString("order", "[]")).asJsonArray.map { it.asString }
    }.getOrDefault(emptyList()).let { saved -> (saved + DEFAULT_LYRICS_ORDER).distinct() })
    val lyricsOrder = _lyricsOrder.asStateFlow()
    private val commonScript by lazy { context.assets.open("plugins/lyrics_common.js").bufferedReader().use { it.readText() } }

    private fun loadRegistry(): List<InstalledPlugin> = runCatching {
        val type = object : TypeToken<List<InstalledPlugin>>() {}.type
        (PluginJson.gson.fromJson<List<InstalledPlugin>>(registry.getString("items", "[]"), type) ?: emptyList())
            .filter { File(directory, "${it.metadata.id}.js").exists() }
            .map {
                val caps = it.metadata.capabilities.orEmpty()
                val types = it.metadata.searchTypes.orEmpty().ifEmpty { if (it.metadata.type != "music") emptyList() else if ("getAlbumInfo" in caps) listOf("song", "album") else listOf("song") }
                it.copy(metadata = it.metadata.copy(capabilities = caps, searchTypes = types, userVariables = it.metadata.userVariables.orEmpty()))
            }
    }.getOrDefault(emptyList())

    private fun persist(items: List<InstalledPlugin>) {
        check(registry.edit().putString("items", PluginJson.gson.toJson(items)).commit()) { "无法保存插件设置" }
        _plugins.value = items
    }

    suspend fun import(uri: Uri) = withContext(Dispatchers.IO) {
        val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        require(name?.endsWith(".js", true) == true) { "请选择 .js 插件文件" }
        val script = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
            while (out.size() <= 1024 * 1024) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            require(out.size() <= 1024 * 1024) { "插件文件超过 1 MB" }
            out.toString("UTF-8").removePrefix("\uFEFF")
        } ?: error("无法读取插件")
        install(script)
    }

    /** Install a plugin from a raw script URL; GitHub blob page URLs are rewritten to their raw file URL. Returns the installed plugin's display name. */
    suspend fun installFromUrl(url: String): String = withContext(Dispatchers.IO) {
        val target = url.trim()
        val scheme = runCatching { java.net.URI(target).scheme?.lowercase() }.getOrNull()
        require(scheme == "http" || scheme == "https") { "插件地址必须是 HTTP/HTTPS" }
        val rawUrl = Regex("^https://github\\.com/([^/]+)/([^/]+)/blob/([^/]+)/(.+)$").find(target)?.let { match ->
            "https://raw.githubusercontent.com/${match.groupValues[1]}/${match.groupValues[2]}/${match.groupValues[3]}/${match.groupValues[4]}"
        } ?: target
        val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
        try {
            httpClient.newBuilder().callTimeout(30, TimeUnit.SECONDS).build()
                .newCall(Request.Builder().url(rawUrl).build()).execute().use { response ->
                    require(response.isSuccessful) { "插件 URL 无法读取（HTTP ${response.code}）" }
                    val input = response.body?.byteStream() ?: error("无法读取插件")
                    while (out.size() <= 1024 * 1024) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                    }
                }
        } catch (e: IllegalArgumentException) { throw e }
        catch (e: Exception) { throw IllegalArgumentException("插件 URL 无法读取：${e.localizedMessage}", e) }
        require(out.size() <= 1024 * 1024) { "插件文件超过 1 MB" }
        install(out.toString("UTF-8").removePrefix("\uFEFF"))
    }

    suspend fun installSamples() = withContext(Dispatchers.IO) {
        listOf("example_music.js", "example_lyrics.js").forEach { asset ->
            install(context.assets.open("plugins/$asset").bufferedReader().use { it.readText() })
        }
    }

    suspend fun initialize() = withContext(Dispatchers.IO) {
        try {
            for ((id, asset) in BUILTINS) {
                try {
                    val script = context.assets.open("plugins/$asset").bufferedReader().use { it.readText() }
                    val installed = _plugins.value.find { it.metadata.id == id }
                    if (installed?.builtin != true || !File(directory, "$id.js").exists() || File(directory, "$id.js").readText() != script) install(script, builtin = true)
                } catch (e: Exception) { log(id, "错误", "内置插件初始化失败：${e.localizedMessage}"); _message.value = "插件 $id 初始化失败" }
            }
            // Upgrade metadata of already imported plugins without executing disabled scripts.
            val refreshAll = registry.getInt("metadata_schema", 0) < 5
            for (plugin in _plugins.value.filter { it.enabled && (it.metadata.capabilities.isEmpty() || refreshAll) }) {
                val id = plugin.metadata.id
                val runtime = synchronized(runtimes) { runtimes.getOrPut(id) { Runtime(id, File(directory, "$id.js").readText()) } }
                val metadata = PluginJson.metadata(runtime.call(METADATA_SCRIPT))
                mutex.withLock { persist(_plugins.value.map { if (it.metadata.id == id) it.copy(metadata = metadata) else it }) }
            }
            registry.edit().putInt("metadata_schema", 5).commit()
        } catch (e: Exception) { log("builtin.bilibili", "错误", "初始化失败：${e.localizedMessage}"); _message.value = "插件初始化失败：${e.localizedMessage}" }
        finally { ready.complete(Unit) }
    }

    /** Installs [script]; returns the plugin's display name (ignored by most callers). */
    private suspend fun install(script: String, builtin: Boolean = false): String = mutex.withLock {
        require(poisoned.size < 4) { "过多插件运行超时，请重启应用后再导入" }
        val probeId = "import-${System.nanoTime()}"
        val probe = Runtime(probeId, script)
        val metadata = try { PluginJson.metadata(probe.call(METADATA_SCRIPT)) }
        catch (e: Exception) { log(probeId, "错误", "导入失败：${e.cause?.localizedMessage ?: e.localizedMessage}"); throw e }
        finally { probe.close() }
        require(builtin || !metadata.id.startsWith("builtin.")) { "内置插件 id 不允许导入覆盖" }
        require(metadata.id !in poisoned) { "该插件已超时，请重启应用后重试" }
        runtimes.remove(metadata.id)?.close()
        val file = AtomicFile(File(directory, "${metadata.id}.js"))
        val output = file.startWrite()
        try { output.write(script.toByteArray(Charsets.UTF_8)); file.finishWrite(output) }
        catch (e: Exception) { file.failWrite(output); throw e }
        val enabled = if (builtin) _plugins.value.find { it.metadata.id == metadata.id }?.enabled ?: true else true
        persist(_plugins.value.filter { it.metadata.id != metadata.id } + InstalledPlugin(metadata, enabled, builtin))
        log(metadata.id, "信息", "已安装 ${metadata.name} ${metadata.version}")
        metadata.name
    }

    suspend fun setEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) { mutex.withLock {
        if (enabled) require(id !in poisoned) { "插件已超时，请重启应用后启用" }
        if (!enabled) runtimes.remove(id)?.close()
        val old = _plugins.value.find { it.metadata.id == id }
        val metadata = if (enabled && old != null) {
            val runtime = synchronized(runtimes) { runtimes.getOrPut(id) { Runtime(id, File(directory, "$id.js").readText()) } }
            PluginJson.metadata(runtime.call(METADATA_SCRIPT))
        } else old?.metadata
        persist(_plugins.value.map { if (it.metadata.id == id) it.copy(enabled = enabled, metadata = metadata ?: it.metadata) else it })
    } }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) { mutex.withLock {
        require(_plugins.value.none { it.metadata.id == id && it.builtin } && !id.startsWith("builtin.")) { "内置插件只能禁用，不能删除" }
        runtimes.remove(id)?.close()
        configs.clear(id, variables(id))
        persist(_plugins.value.filter { it.metadata.id != id })
        File(directory, "$id.js").delete()
        clients.remove(id)
        context.getSharedPreferences("plugin_storage_$id", Context.MODE_PRIVATE).edit().clear().commit()
    } }

    /** [quiet]: log failures only, without a user-facing snackbar (background lyric lookups across many sources). */
    private suspend fun invoke(id: String, method: String, args: List<Any?>, quiet: Boolean = false): String = withContext(Dispatchers.IO) {
        ready.await()
        try {
            require(_plugins.value.any { it.metadata.id == id && it.enabled }) { "插件未安装或已禁用：$id" }
            require(id !in poisoned && poisoned.size < 4) { "插件运行超时，需重启应用" }
            val runtime = synchronized(runtimes) { runtimes.getOrPut(id) { Runtime(id, File(directory, "$id.js").readText()) } }
            val arguments = PluginJson.gson.toJson(args)
            if (method == "onConfigChanged") runtime.call("JSON.stringify((plugin.onConfigChanged(),null))")
            else runtime.call("JSON.stringify(plugin[${PluginJson.gson.toJson(method)}].apply(plugin, $arguments))")
        } catch (e: Exception) {
            val detail = safeMessage(id, e.cause?.localizedMessage ?: e.localizedMessage ?: "未知错误")
            log(id, if (quiet) "警告" else "错误", "$method: $detail")
            if (!quiet) _message.value = "插件 $id：$detail"
            // No raw cause across the bridge: media/worker frameworks can print cause chains.
            throw IllegalStateException("插件 $id：$detail")
        }
    }

    fun pluginName(id: String): String = _plugins.value.find { it.metadata.id == id }?.metadata?.name ?: id
    fun supports(id: String?, method: String) = _plugins.value.find { it.metadata.id == id }?.metadata?.capabilities?.contains(method) == true
    suspend fun recommend(id: String, page: Int, category: String? = null) = PluginJson.page(id, invoke(id, "recommend", listOf(page, category)))
    suspend fun search(id: String, keyword: String, page: Int) = PluginJson.page(id, invoke(id, "search", listOf(keyword, page, "song")))
    suspend fun searchAlbums(id: String, keyword: String, page: Int, type: String = "album") = PluginJson.albumSearch(invoke(id, "search", listOf(keyword, page, type)))
    fun orderedLyrics(enabledOnly: Boolean = true): List<InstalledPlugin> = _plugins.value.filter { it.metadata.type == "lyrics" && (!enabledOnly || it.enabled) }
        .sortedBy { _lyricsOrder.value.indexOf(it.metadata.id).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE }
    suspend fun moveLyrics(id: String, delta: Int) = withContext(Dispatchers.IO) { mutex.withLock {
        val ids = orderedLyrics(enabledOnly = false).map { it.metadata.id }.toMutableList()
        val index = ids.indexOf(id)
        require(index >= 0) { "歌词插件不存在" }
        val target = (index + delta).coerceIn(0, ids.lastIndex)
        ids.removeAt(index); ids.add(target, id)
        check(orderPreferences.edit().putString("order", PluginJson.gson.toJson(ids)).commit()) { "无法保存歌词优先级" }
        _lyricsOrder.value = ids
    } }
    suspend fun categories(id: String): List<RecommendCategory> = if (!supports(id, "getRecommendCategories")) listOf(RecommendCategory("", "推荐")) else
        PluginJson.categories(invoke(id, "getRecommendCategories", emptyList()))
    suspend fun albumInfo(id: String, album: Album, page: Int) = PluginJson.albumPage(id, invoke(id, "getAlbumInfo", listOf(album, page)))
    suspend fun resolveUrl(id: String, text: String): ResolvedLink {
        val obj = JsonParser.parseString(invoke(id, "resolveUrl", listOf(text))).asJsonObject
        return when (obj.get("kind").asString) {
            "song" -> ResolvedLink("song", song = PluginJson.song(id, obj.getAsJsonObject("song")))
            "album" -> ResolvedLink("album", album = PluginJson.album(obj.get("album")))
            else -> error("插件返回了未知链接类型")
        }
    }
    fun preferredQuality(id: String): String? = _preferred.value[id]?.takeUnless { it == "highest" || it.isBlank() }
    suspend fun setPreferredQuality(id: String, quality: String?) = withContext(Dispatchers.IO) {
        check(qualityPreferences.edit().putString(id, quality?.takeIf { it.isNotBlank() } ?: "highest").commit())
        _preferred.value = _preferred.value + (id to (quality ?: "highest"))
    }
    suspend fun qualities(song: Song): List<AudioQuality> {
        val id = song.pluginId ?: return emptyList()
        if (!supports(id, "getQualities")) return emptyList()
        val result = JsonParser.parseString(invoke(id, "getQualities", listOf(PluginJson.pluginArgument(song)))).asJsonArray
            .map { PluginJson.quality(it) }.distinctBy { it.id }
        _knownQualities.value = _knownQualities.value + (id to result)
        return result
    }
    suspend fun resolve(song: Song, qualityId: String? = null): MediaSourceResult {
        val id = song.pluginId ?: return PluginJson.source(PluginJson.gson.toJson(mapOf("url" to song.uri)))
        val requested = qualityId ?: PluginJson.qualityOverride(song) ?: preferredQuality(id)
        return PluginJson.source(invoke(id, "getMediaSource", listOf(PluginJson.pluginArgument(song), requested?.takeUnless { it == "highest" }))).also {
            if (it.preview) { log(id, "警告", "仅试听片段"); _message.value = "仅试听片段" }
        }
    }
    /** Lyrics from the song's own music plugin (by its remote id), e.g. NetEase. */
    suspend fun sourceLyric(song: Song): String? {
        val id = song.pluginId ?: return null
        require(_plugins.value.any { it.metadata.id == id && it.metadata.type == "music" }) { "不是音乐来源插件：$id" }
        val argument = PluginJson.pluginArgument(song).asJsonObject.apply { addProperty("durationMs", song.durationMs) }
        val result = JsonParser.parseString(invoke(id, "getLyric", listOf(argument), quiet = true))
        return if (result.isJsonNull) null else result.asString.takeIf { it.isNotBlank() }
    }
    /** Enabled lyrics plugins usable for search, in user priority order (skips ones installed before the current API). */
    fun lyricSources(): List<String> = orderedLyrics().map { it.metadata.id }.filter { supports(it, "searchLyrics") && supports(it, "getLyricById") }
    /** Raw candidates from one lyrics plugin; scoring/selection happens in the host (LyricMatcher). */
    suspend fun searchLyrics(id: String, keyword: String, target: com.mmplayer.android.lyrics.LyricTarget): List<com.mmplayer.android.lyrics.LyricCandidate> {
        val query = mapOf("keyword" to keyword, "title" to target.title, "artist" to target.artist, "durationMs" to target.durationMs)
        val result = JsonParser.parseString(invoke(id, "searchLyrics", listOf(query), quiet = true))
        if (!result.isJsonArray) return emptyList()
        return result.asJsonArray.take(50).mapNotNull { element ->
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            fun text(key: String) = obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            val candidateId = text("id").takeIf { it.isNotEmpty() && it.length <= 200 } ?: return@mapNotNull null
            com.mmplayer.android.lyrics.LyricCandidate(id, candidateId, text("title").take(300), text("artist").take(300), text("album").take(300),
                runCatching { obj.get("durationMs")?.takeIf { it.isJsonPrimitive }?.asDouble?.toLong() }.getOrNull()?.coerceAtLeast(0) ?: 0)
        }
    }
    suspend fun lyricById(id: String, candidateId: String): String? {
        val result = JsonParser.parseString(invoke(id, "getLyricById", listOf(candidateId), quiet = true))
        return if (result.isJsonNull) null else result.asString.takeIf { it.isNotBlank() }
    }

    @Synchronized fun log(id: String, level: String, text: String) {
        val message = safeMessage(id, text).take(4000)
        when (level) { "错误" -> Log.e("插件:$id", message); "警告" -> Log.w("插件:$id", message); else -> Log.i("插件:$id", message) }
        _logs.value = (_logs.value + PluginLog(System.currentTimeMillis(), id, level, message)).takeLast(500)
    }

    private inner class Runtime(private val id: String, private val script: String) {
        private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "QuickJS-$id").apply { isDaemon = true } }
        private var contextJS: QuickJSContext? = null
        @Volatile private var closed = false
        fun call(expression: String): String {
            check(!closed) { "插件上下文已关闭" }
            val future = executor.submit<String> {
                val js = contextJS ?: createContext().also { contextJS = it }
                val value = js.evaluate(expression)
                require(value is String) { "插件必须同步返回可序列化 JSON（不支持 Promise/undefined）" }
                require(value.length <= 3 * 1024 * 1024) { "插件结果超过 3 MB" }
                value
            }
            return try { future.get(15, TimeUnit.SECONDS) }
            catch (e: TimeoutException) {
                poisoned.add(id); closed = true; future.cancel(true); executor.shutdownNow()
                log(id, "错误", "调用超过 15 秒，已隔离上下文；重启后可重试")
                throw IllegalStateException("调用超时（15 秒）", e)
            }
        }
        private fun createContext(): QuickJSContext {
            loadNative()
            val js = QuickJSContext.create()
            contextJS = js
            js.setMemoryLimit(32 * 1024 * 1024)
            js.setMaxStackSize(1024 * 1024)
            val global = js.globalObject
            global.setProperty("__http", JSCallFunction { args -> hostHttp(id, args[0].toString()) })
            global.setProperty("__env", JSCallFunction { args ->
                val request = JsonParser.parseString(args[0].toString()).asJsonObject
                val live = configs.env(id, variables(id))
                if (request.get("method").asString == "all") PluginJson.gson.toJson(live)
                else PluginJson.gson.toJson(live[request.get("key").asString])
            })
            global.setProperty("__md5", JSCallFunction { args -> HostCrypto.md5(args[0].toString()) })
            global.setProperty("__hmacMd5", JSCallFunction { args ->
                val value = JsonParser.parseString(args[0].toString()).asJsonObject
                PluginJson.gson.toJson(HostCrypto.hmacMd5(value.get("key").asString, value.get("message").asString))
            })
            global.setProperty("__util", JSCallFunction { args ->
                val value = JsonParser.parseString(args[0].toString()).asJsonObject
                val text = value.get("text").asString
                val result = when (value.get("method").asString) {
                    "base64Encode" -> HostUtilities.base64Encode(text)
                    "base64Decode" -> HostUtilities.base64Decode(text)
                    "hexEncode" -> HostUtilities.hexEncode(text)
                    "hexDecode" -> HostUtilities.hexDecode(text)
                    else -> error("未知 util API")
                }
                PluginJson.gson.toJson(result)
            })
            global.setProperty("__crypto", JSCallFunction { args ->
                val value = JsonParser.parseString(args[0].toString()).asJsonObject
                fun text(key: String) = value.get(key)?.takeUnless { it.isJsonNull }?.asString
                val result = when (value.get("method").asString) {
                    "sha1" -> HostCrypto.sha1(value.get("text").asString, text("enc"))
                    "sha256" -> HostCrypto.sha256(value.get("text").asString, text("enc"))
                    "sha512" -> HostCrypto.sha512(value.get("text").asString, text("enc"))
                    "hmacSha1" -> HostCrypto.hmacSha1(value.get("key").asString, value.get("message").asString, text("enc"))
                    "hmacSha256" -> HostCrypto.hmacSha256(value.get("key").asString, value.get("message").asString, text("enc"))
                    "aesEncrypt" -> HostCrypto.aesEncrypt(value.get("data").asString, text("key"), value.get("opts")?.takeIf { it.isJsonObject }?.asJsonObject)
                    "aesDecrypt" -> HostCrypto.aesDecrypt(value.get("data").asString, text("key"), value.get("opts")?.takeIf { it.isJsonObject }?.asJsonObject)
                    "rsaNoPadEncrypt" -> HostCrypto.rsaNoPadEncrypt(value.get("data").asString, value.get("modulus").asString, value.get("exponent").asString)
                    "randomHex" -> HostCrypto.randomHex(value.get("nBytes").asInt)
                    else -> error("未知 crypto API")
                }
                PluginJson.gson.toJson(result)
            })
            global.setProperty("__log", JSCallFunction { args ->
                val obj = JsonParser.parseString(args[0].toString()).asJsonObject
                log(id, obj.get("level").asString, obj.get("text").asString); "null"
            })
            val storage = context.getSharedPreferences("plugin_storage_$id", Context.MODE_PRIVATE)
            global.setProperty("__get", JSCallFunction { args ->
                val key = args[0].toString(); require(key.length <= 200) { "storage key 超过 200 字符" }
                storage.getString(key, "null") ?: "null"
            })
            global.setProperty("__set", JSCallFunction { args ->
                val key = args[0].toString(); val value = args[1].toString()
                require(key.length <= 200 && value.length <= 1024 * 1024) { "storage key/value 过长（key 200 字符，value 1 MB）" }
                check(storage.edit().putString(key, value).commit()) { "保存插件数据失败" }; "null"
            })
            global.setProperty("__remove", JSCallFunction { args ->
                val key = args[0].toString(); require(key.length <= 200) { "storage key 超过 200 字符" }
                check(storage.edit().remove(key).commit()) { "删除插件数据失败" }; "null"
            })
            js.evaluate(HOST_SCRIPT)
            js.evaluate(commonScript, "lyrics_common.js")
            js.evaluate(context.assets.open("plugins/config_common.js").bufferedReader().use { it.readText() }, "config_common.js")
            js.evaluate(script, "$id.js")
            js.evaluate("plugin.capabilities = " + CAPABILITIES_SCRIPT)
            return js
        }
        fun close() {
            if (closed) return
            closed = true
            executor.execute { contextJS?.close(); contextJS = null }
            executor.shutdown()
        }
    }

    private fun hostHttp(id: String, json: String): String {
        val obj = JsonParser.parseString(json).asJsonObject
        val headers = obj.getAsJsonObject("headers")?.entrySet()?.associate { it.key to it.value.asString }.orEmpty()
        val request = Request.Builder().url(obj.get("url").asString)
        headers.forEach { (key, value) -> request.header(key, value) }
        if (obj.get("method").asString == "POST") request.post(obj.get("body")?.asString.orEmpty().toRequestBody((headers.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value ?: "application/json; charset=utf-8").toMediaType()))
        val builder = scopedClient(id).newBuilder().callTimeout(12, TimeUnit.SECONDS)
        obj.get("options")?.takeUnless { it.isJsonNull }?.asJsonObject?.get("timeoutMs")?.let {
            val timeout = it.asLong.coerceIn(100, 12_000)
            builder.callTimeout(timeout, TimeUnit.MILLISECONDS).connectTimeout(timeout, TimeUnit.MILLISECONDS).readTimeout(timeout, TimeUnit.MILLISECONDS)
        }
        obj.get("options")?.takeUnless { it.isJsonNull }?.asJsonObject?.get("followRedirects")?.let {
            builder.followRedirects(it.asBoolean).followSslRedirects(it.asBoolean)
        }
        return builder.build().newCall(request.build()).execute().use { response ->
            val body = response.body ?: error("HTTP 响应无正文")
            val source = body.source()
            source.request(3L * 1024 * 1024 + 1)
            require(source.buffer.size <= 3L * 1024 * 1024) { "HTTP 响应超过 3 MB" }
            PluginJson.gson.toJson(mapOf("status" to response.code, "headers" to response.headers.toMultimap().entries.associate { it.key.lowercase() to it.value.joinToString(", ") }, "body" to source.readString(body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8)))
        }
    }

    companion object {
        private val DEFAULT_LYRICS_ORDER = listOf("builtin.lyrics.netease", "builtin.lyrics.qq", "builtin.lyrics.kuwo")
        private val BUILTINS = listOf("builtin.bilibili" to "bilibili.js", "builtin.netease" to "netease.js", "builtin.radio.cn" to "radio_cn.js",
            "builtin.lyrics.netease" to "lyrics_netease.js", "builtin.lyrics.qq" to "lyrics_qq.js", "builtin.lyrics.kuwo" to "lyrics_kuwo.js")
        private var nativeLoaded = false
        @Synchronized private fun loadNative() {
            if (!nativeLoaded) {
                try { QuickJSLoader.init(); nativeLoaded = true }
                catch (e: LinkageError) { throw IllegalStateException("无法加载 QuickJS 原生库，请检查设备 ABI", e) }
            }
        }
        private val CAPABILITIES_SCRIPT = """['recommend','search','getRecommendCategories','getAlbumInfo','resolveUrl','getQualities','getMediaSource','getLyric','searchLyrics','getLyricById','getUserInfo','onConfigChanged'].filter(function(k){return typeof plugin[k]==='function';})"""
        private val METADATA_SCRIPT = """JSON.stringify({id:plugin.id,name:plugin.name,version:plugin.version,author:plugin.author,description:typeof plugin.description==='string'?plugin.description:'',type:plugin.type,searchTypes:plugin.searchTypes,userVariables:plugin.userVariables,login:plugin.login,recommend:typeof plugin.recommend==='function',search:typeof plugin.search==='function',getMediaSource:typeof plugin.getMediaSource==='function',getLyric:typeof plugin.getLyric==='function',searchLyrics:typeof plugin.searchLyrics==='function',getLyricById:typeof plugin.getLyricById==='function',getRecommendCategories:typeof plugin.getRecommendCategories==='function',getAlbumInfo:typeof plugin.getAlbumInfo==='function',resolveUrl:typeof plugin.resolveUrl==='function',getQualities:typeof plugin.getQualities==='function',getUserInfo:typeof plugin.getUserInfo==='function',onConfigChanged:typeof plugin.onConfigChanged==='function'})"""
        private val HOST_SCRIPT = """
            globalThis.crypto = {
              md5:function(str){return __md5(String(str));},
              hmacMd5:function(key,message){return JSON.parse(__hmacMd5(JSON.stringify({key:String(key),message:String(message)})));},
              sha1:function(text,enc){return JSON.parse(__crypto(JSON.stringify({method:'sha1',text:String(text),enc:enc===undefined?null:String(enc)})));},
              sha256:function(text,enc){return JSON.parse(__crypto(JSON.stringify({method:'sha256',text:String(text),enc:enc===undefined?null:String(enc)})));},
              sha512:function(text,enc){return JSON.parse(__crypto(JSON.stringify({method:'sha512',text:String(text),enc:enc===undefined?null:String(enc)})));},
              hmacSha1:function(key,message,enc){return JSON.parse(__crypto(JSON.stringify({method:'hmacSha1',key:String(key),message:String(message),enc:enc===undefined?null:String(enc)})));},
              hmacSha256:function(key,message,enc){return JSON.parse(__crypto(JSON.stringify({method:'hmacSha256',key:String(key),message:String(message),enc:enc===undefined?null:String(enc)})));},
              aesEncrypt:function(data,key,opts){return JSON.parse(__crypto(JSON.stringify({method:'aesEncrypt',data:String(data),key:key===undefined?null:String(key),opts:opts||null})));},
              aesDecrypt:function(data,key,opts){return JSON.parse(__crypto(JSON.stringify({method:'aesDecrypt',data:String(data),key:key===undefined?null:String(key),opts:opts||null})));},
              rsaNoPadEncrypt:function(data,modulus,exponent){return JSON.parse(__crypto(JSON.stringify({method:'rsaNoPadEncrypt',data:String(data),modulus:String(modulus),exponent:String(exponent)})));},
              randomHex:function(nBytes){return JSON.parse(__crypto(JSON.stringify({method:'randomHex',nBytes:Number(nBytes)})));}
            };
            globalThis.env = {get:function(key){return JSON.parse(__env(JSON.stringify({method:'get',key:String(key)})));},getAll:function(){return JSON.parse(__env(JSON.stringify({method:'all'})));}};
            globalThis.util = {};
            ['base64Encode','base64Decode','hexEncode','hexDecode'].forEach(function(method){util[method]=function(text){return JSON.parse(__util(JSON.stringify({method:method,text:String(text)})));};});
            globalThis.http = {
              get: function(url,headers,options) { return JSON.parse(__http(JSON.stringify({method:'GET',url:url,headers:headers||{},options:options||{}}))); },
              post: function(url,body,headers) { return JSON.parse(__http(JSON.stringify({method:'POST',url:url,body:typeof body==='string'?body:JSON.stringify(body),headers:headers||{}}))); }
            };
            globalThis.storage = {
              get: function(key) { return JSON.parse(__get(String(key))); },
              set: function(key,value) { __set(String(key),JSON.stringify(value===undefined?null:value)); },
              remove: function(key) { __remove(String(key)); }
            };
            globalThis.console = {};
            [['log','信息'],['warn','警告'],['error','错误']].forEach(function(pair) {
              console[pair[0]]=function() { var args=Array.prototype.slice.call(arguments); __log(JSON.stringify({level:pair[1],text:args.map(function(v){return typeof v==='string'?v:JSON.stringify(v);}).join(' ')})); };
            });
        """.trimIndent()
    }
}
