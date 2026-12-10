package com.mmplayer.android.lyrics

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.mmplayer.android.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import com.mmplayer.android.plugins.PluginManager
import java.io.File
import java.security.MessageDigest

/** A user's explicit choice for one song: a specific lyric candidate, or [hidden] = never show lyrics. */
data class LyricBinding(val pluginId: String = "", val id: String = "", val title: String = "", val artist: String = "", val hidden: Boolean = false)

/** Manual search result: candidates from every source (scored, best first) plus per-source errors. */
data class ManualLyricSearch(val keyword: String, val candidates: List<ScoredCandidate>, val errors: List<String>)

class LyricsRepository(private val context: Context, private val plugins: PluginManager) {
    private val cache = File(context.filesDir, "lyrics_cache").apply { mkdirs() }
    private val bindings = context.getSharedPreferences("lyric_bindings", Context.MODE_PRIVATE)

    fun binding(song: Song): LyricBinding? = bindings.getString(song.id, null)
        ?.let { runCatching { com.mmplayer.android.plugins.PluginJson.gson.fromJson(it, LyricBinding::class.java) }.getOrNull() }

    private fun boundFile(song: Song, b: LyricBinding) = File(cache, "bind_" + sha(song.id + "\u0000" + b.pluginId + "\u0000" + b.id) + ".lrc")

    /** Default manual-search keyword: cleaned "歌名 歌手". */
    fun defaultKeyword(song: Song): String = LyricMatcher.keywords(LyricTarget.of(song.title, song.artist, song.durationMs)).first()

    /** Searches every lyrics source with one keyword; returns all candidates (incl. low scores) for the picker. */
    suspend fun searchManual(song: Song, keyword: String): ManualLyricSearch = withContext(Dispatchers.IO) {
        val target = LyricTarget.of(song.title, song.artist, song.durationMs)
        val sources = plugins.lyricSources()
        require(sources.isNotEmpty()) { "没有可用的歌词插件，请在设置中启用" }
        val results = coroutineScope {
            sources.map { id -> async {
                try { Result.success(plugins.searchLyrics(id, keyword.trim(), target)) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { Result.failure<List<LyricCandidate>>(IllegalStateException("${plugins.pluginName(id)}：${e.localizedMessage}")) }
            } }.awaitAll()
        }
        ManualLyricSearch(keyword.trim(), LyricMatcher.rank(target, results.flatMap { it.getOrDefault(emptyList()) }, sources).take(60),
            results.mapNotNull { it.exceptionOrNull()?.localizedMessage })
    }

    /** Uses [candidate]'s lyrics for this song from now on (overrides local .lrc and automatic matching). */
    suspend fun bind(song: Song, candidate: LyricCandidate): List<LrcLine> = withContext(Dispatchers.IO) {
        val text = plugins.lyricById(candidate.pluginId, candidate.id) ?: error("这首歌在该来源没有歌词，请换一个")
        val lines = LrcParser.parse(text)
        require(lines.isNotEmpty()) { "该来源返回的歌词无法识别，请换一个" }
        unbind(song)
        val b = LyricBinding(candidate.pluginId, candidate.id, candidate.title, candidate.artist)
        saveCache(boundFile(song, b), text)
        check(bindings.edit().putString(song.id, com.mmplayer.android.plugins.PluginJson.gson.toJson(b)).commit()) { "无法保存歌词关联" }
        lines
    }

    /** Never show lyrics for this song (e.g. instrumentals or wrong matches). */
    fun hide(song: Song) { unbind(song); bindings.edit().putString(song.id, com.mmplayer.android.plugins.PluginJson.gson.toJson(LyricBinding(hidden = true))).apply() }

    /** Back to automatic matching. */
    fun unbind(song: Song) {
        binding(song)?.takeIf { !it.hidden }?.let { boundFile(song, it).delete() }
        bindings.edit().remove(song.id).apply()
    }

    fun cacheSize(): Long = cache.listFiles()?.sumOf { it.length() } ?: 0
    /** Deletes cached/downloaded lyrics; manual choices are kept and re-downloaded when needed. */
    fun clearCache() { cache.listFiles()?.forEach { it.delete() } }

    suspend fun load(song: Song, force: Boolean = false): List<LrcLine> = withContext(Dispatchers.IO) {
        if (com.mmplayer.android.plugins.PluginJson.isLive(song)) return@withContext emptyList()
        // A manual choice beats everything, including a local .lrc.
        binding(song)?.let { b ->
            if (b.hidden) return@withContext emptyList()
            val file = boundFile(song, b)
            runCatching { LrcParser.parse(file.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
            try {
                val text = plugins.lyricById(b.pluginId, b.id)
                val lines = text?.let(LrcParser::parse).orEmpty()
                if (text != null && lines.isNotEmpty()) { saveCache(file, text); return@withContext lines }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { plugins.log(b.pluginId, "警告", "手动指定的歌词获取失败，改用自动匹配：${e.localizedMessage}") }
        }
        if (!force) {
            val local = loadLocal(song)
            if (local.isNotEmpty()) return@withContext local
        }
        // A forced online refresh that finds nothing must not hide an existing local .lrc.
        loadOnline(song, force).ifEmpty { if (force) loadLocal(song) else emptyList() }
    }

    private suspend fun loadOnline(song: Song, force: Boolean): List<LrcLine> {
        val key = sha(song.title + "\u0000" + song.artist)
        val own = song.pluginId?.takeIf { id -> song.isOnline && plugins.supports(id, "getLyric") && plugins.plugins.value.any { it.metadata.id == id && it.enabled } }
        if (own != null) {
            val suffix = sha(own).take(12)
            val ownFile = File(cache, "$key.$suffix.lrc")
            if (force) ownFile.delete()
            else if (ownFile.exists()) runCatching { LrcParser.parse(ownFile.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
            try {
                val text = plugins.sourceLyric(song)
                if (text != null) {
                    val lines = LrcParser.parse(text)
                    if (lines.isNotEmpty()) { saveCache(ownFile, text); return lines }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { plugins.log(own, "警告", "来源插件歌词不可用：${e.localizedMessage}") }
        }
        val file = File(cache, "$key.lrc")
        val miss = File(cache, "$key.none")
        if (force) { file.delete(); miss.delete() }
        else if (file.exists()) runCatching { LrcParser.parse(file.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        // Recently confirmed "no lyrics anywhere": skip hitting every plugin again on each play.
        if (miss.exists() && System.currentTimeMillis() - miss.lastModified() < MISS_TTL_MS) return emptyList()
        val sources = plugins.lyricSources()
        if (sources.isEmpty()) return emptyList()
        // Plugins only return candidates; the host scores every source together and picks the best.
        val target = LyricTarget.of(song.title, song.artist, song.durationMs)
        val outcome = LyricSearch.find(target, sources, { id, keyword -> plugins.searchLyrics(id, keyword, target) }, { plugins.lyricById(it.pluginId, it.id) })
        if (outcome.text != null) {
            saveCache(file, outcome.text)
            miss.delete()
            return outcome.lines
        }
        // Only remember a miss when every source answered cleanly (not on network/interface errors).
        if (!outcome.failed) runCatching { saveCache(miss, "") }
        return emptyList()
    }

    private fun sha(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun saveCache(file: File, text: String) {
        val atomic = android.util.AtomicFile(file)
        val output = atomic.startWrite()
        try { output.write(text.toByteArray(Charsets.UTF_8)); atomic.finishWrite(output) }
        catch (e: Exception) { atomic.failWrite(output); throw e }
    }

    private suspend fun loadLocal(song: Song): List<LrcLine> = withContext(Dispatchers.IO) {
        if (song.isOnline || song.folderUri.isEmpty()) return@withContext emptyList()
        try {
            val tree = Uri.parse(song.folderUri)
            var dirId = DocumentsContract.getTreeDocumentId(tree)
            // Resolve actual provider IDs, not inferred file paths (works with opaque document IDs).
            for (part in song.relativeDir.split('/').filter { it.isNotEmpty() }) {
                dirId = children(tree, dirId).firstOrNull { it.second == part }?.first ?: return@withContext emptyList()
            }
            val expected = song.fileName.substringBeforeLast('.') + ".lrc"
            val id = children(tree, dirId).firstOrNull { it.second.equals(expected, true) }?.first ?: return@withContext emptyList()
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext emptyList()
            LrcParser.parse(decode(bytes))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { emptyList() }
    }

    private fun children(tree: Uri, id: String): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        ), null, null, null)?.use { c -> while (c.moveToNext()) result += c.getString(0) to c.getString(1) }
        return result
    }

    companion object {
        /** How long a "no lyrics found" result suppresses re-searching (manual refresh always bypasses it). */
        private const val MISS_TTL_MS = 3L * 24 * 60 * 60 * 1000
        fun decode(bytes: ByteArray): String = try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        } catch (_: Exception) { bytes.toString(charset("GBK")) }
    }
}
