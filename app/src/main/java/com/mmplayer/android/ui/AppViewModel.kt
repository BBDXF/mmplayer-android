package com.mmplayer.android.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mmplayer.android.AppContainer
import com.mmplayer.android.data.Playlist
import com.mmplayer.android.data.Song
import com.mmplayer.android.library.TagTools
import com.mmplayer.android.search.FuzzyMatch
import com.mmplayer.android.search.FuzzyMatcher
import com.mmplayer.android.search.SearchRanker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import android.net.Uri
import androidx.work.WorkInfo
import com.mmplayer.android.plugins.*

data class SongGroup(val key: String, val name: String, val songs: List<Song>)
data class SearchHit(val song: Song, val title: FuzzyMatch?, val artist: FuzzyMatch?, val album: FuzzyMatch?, val file: FuzzyMatch?, val score: Double)

@OptIn(FlowPreview::class)
class AppViewModel(val container: AppContainer) : ViewModel() {
    val songs = container.dao.songs().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val folders = container.dao.folders().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val playlists = container.dao.playlists().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val query = MutableStateFlow("")
    val message = MutableStateFlow<String?>(null)
    val openingStream = MutableStateFlow(false)
    /** True while a plugin is being installed from a URL (drives the install dialog state). */
    val installingPlugin = MutableStateFlow(false)
    /** Search page source: [LOCAL_SOURCE] or a music plugin id. Remembered across restarts. */
    val searchSource = MutableStateFlow(container.uiPrefs.getString("search_source", null) ?: LOCAL_SOURCE)
    val onlinePluginId = MutableStateFlow<String?>(null)
    val onlineQuery = MutableStateFlow("")
    val onlineSongs = MutableStateFlow<List<Song>>(emptyList())
    val onlineAlbums = MutableStateFlow<List<Album>>(emptyList())
    val onlineCategories = MutableStateFlow<List<RecommendCategory>>(emptyList())
    val onlineCategory = MutableStateFlow<String?>(null)
    val onlineSection = MutableStateFlow("recommend")
    val onlineSearchType = MutableStateFlow("song")
    val onlineLoading = MutableStateFlow(false)
    val onlineHasMore = MutableStateFlow(false)
    val downloadFolderRequest = MutableStateFlow<Song?>(null)
    private var pendingDownloads: List<Song> = emptyList()
    val downloads = container.downloads.infos.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    /** Per-key online list cache shared with album detail screens (desktop `entries` map, onlinepage.tsx:113-120). */
    val onlineCache = OnlineEntryCache()
    /** Entry currently shown by the online list; [OnlineStatus.LOADING] of the previous one is reset on switch. */
    private var onlineEntry: OnlineEntry? = null
    private var onlineGeneration = 0
    private var onlineJob: Job? = null
    /** Tier-ranked local search (pinyin + initials + fuzzy), port of the desktop search.ts. Keys are cached across queries. */
    private val searchRanker = SearchRanker()
    /** Recommend categories per plugin, so switching sources back does not re-request (desktop `cats` map). */
    private val categoriesCache = mutableMapOf<String, List<RecommendCategory>>()
    init {
        viewModelScope.launch {
            container.plugins.configChanges.collect { change ->
                change?.let { categoriesCache.remove(it.pluginId) }
                val id = onlinePluginId.value
                if (change != null && id == change.pluginId) {
                    try {
                        val cats = container.plugins.categories(id)
                        categoriesCache[id] = cats
                        if (onlinePluginId.value == id) {
                            onlineCategories.value = cats
                            if (cats.none { it.contains(onlineCategory.value) }) onlineCategory.value = cats.firstOrNull()?.firstLeaf()?.id
                            // Config may change what the plugin returns: refetch instead of restoring the cache.
                            loadOnline(reset = true, force = true)
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { message.value = container.plugins.safeMessage(id, e.localizedMessage ?: "刷新配置失败") }
                }
            }
        }
        viewModelScope.launch {
            val reported = mutableSetOf<java.util.UUID>()
            downloads.collect { infos -> infos.filter { it.state == WorkInfo.State.FAILED && reported.add(it.id) }.forEach { message.value = "下载失败：${it.outputData.getString("error") ?: "未知错误"}" } }
        }
    }
    val folderGroups = combine(songs, folders) { all, roots ->
        all.filterNot { it.isOnline }.groupBy { it.folderUri to it.relativeDir }.map { (key, list) ->
            SongGroup(key.first + "\n" + key.second, (roots.find { it.uri == key.first }?.name ?: "文件夹") + if (key.second.isEmpty()) "" else "/${key.second}", list)
        }.sortedBy { it.name }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val artistGroups = songs.map { all ->
        val groups = linkedMapOf<String, MutableList<Song>>()
        all.forEach { song -> TagTools.splitArtists(song.artist).forEach { groups.getOrPut(it) { mutableListOf() }.add(song) } }
        groups.map { SongGroup(it.key, it.key, it.value) }.sortedBy { it.name }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val searchResults = combine(query.debounce(180).distinctUntilChanged(), songs) { q, all ->
        if (q.isBlank()) emptyList() else searchRanker.rankScored(q, all) { song ->
            listOf(song.title, song.artist, song.album, song.fileName)
        }.map { scored ->
            val song = scored.item
            val fields = listOf(song.title, song.artist, song.album, song.fileName)
            // AND terms may match across different fields; highlights are local per term.
            fun highlights(text: String): FuzzyMatch? {
                val matches = q.trim().split(Regex("\\s+")).mapNotNull { FuzzyMatcher.match(it, text) }
                return if (matches.isEmpty()) null else FuzzyMatch(matches.sumOf { it.score }, matches.flatMap { it.positions }.distinct().sorted())
            }
            val matches = fields.map(::highlights)
            SearchHit(song, matches[0], matches[1], matches[2], matches[3], scored.score)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun action(block: suspend () -> Unit) { viewModelScope.launch { try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { message.value = e.localizedMessage ?: "操作失败" } } }
    fun rescan() = action { container.scanner.scan() }
    fun createPlaylist(name: String) = action { if (name.isNotBlank()) container.dao.createPlaylist(Playlist(name = name.trim())) }
    fun renamePlaylist(id: Long, name: String) = action { if (name.isNotBlank()) container.dao.renamePlaylist(id, name.trim()) }
    fun deletePlaylist(id: Long) = action { container.dao.deletePlaylist(id) }
    fun addToPlaylist(id: Long, song: Song) = action {
        if (song.isOnline) container.dao.upsert(listOf(song))
        container.dao.addToPlaylist(id, song.id); message.value = "已加入歌单"
    }
    fun removeFromPlaylist(id: Long, song: Song) = action { container.dao.removeFromPlaylist(id, song.id) }
    fun openStream(url: String) = action {
        openingStream.value = true
        try { container.player.play(container.streams.open(url)); message.value = "已打开网络流" }
        finally { openingStream.value = false }
    }
    /** Install plugins from pasted text: one URL, or several (one per line, batch). installFromUrl throws IllegalArgumentException with a Chinese message. */
    fun installPlugin(text: String) {
        val urls = PluginManager.parsePluginUrls(text)
        installingPlugin.value = true
        viewModelScope.launch {
            try {
                if (urls.size <= 1) {
                    val name = container.plugins.installFromUrl(urls.first())
                    message.value = "已安装插件：$name"
                } else {
                    val names = mutableListOf<String>(); val failures = mutableListOf<Pair<String, String>>()
                    for (url in urls) {
                        runCatching { container.plugins.installFromUrl(url) }
                            .onSuccess { names += it }
                            .onFailure { e ->
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                failures += url.substringAfterLast('/').ifBlank { url } to (e.localizedMessage ?: "安装失败")
                            }
                    }
                    val report = StringBuilder("已安装 ${names.size}/${urls.size} 个插件：").append(names.joinToString("、"))
                    if (failures.isNotEmpty()) {
                        report.append("；失败 ${failures.size} 个：").append(failures.take(3).joinToString("、") { "${it.first} — ${it.second}" })
                        if (failures.size > 3) report.append(" 等")
                    }
                    message.value = report.toString()
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { message.value = e.localizedMessage ?: "插件安装失败" }
            finally { installingPlugin.value = false }
        }
    }
    fun selectSearchSource(id: String) {
        container.uiPrefs.edit().putString("search_source", id).apply()
        searchSource.value = id
        // Switching to an online source with text already typed searches it right away.
        if (id != LOCAL_SOURCE) selectOnlinePlugin(id, query.value.trim())
    }
    /** Search button / IME action. Local search is live, so this only matters for online sources. */
    fun submitSearch() {
        if (searchSource.value == LOCAL_SOURCE) return
        val q = query.value.trim()
        if (q.isEmpty()) { showRecommend(); return }
        onlineQuery.value = q; onlineSection.value = "search"; loadOnline(reset = true)
    }
    /** Back to the current online source's recommendations (clears the search box). */
    fun showRecommend() {
        query.value = ""; onlineQuery.value = ""
        if (onlineSection.value != "recommend" || (onlineSongs.value.isEmpty() && onlineAlbums.value.isEmpty() && !onlineLoading.value)) {
            onlineSection.value = "recommend"; loadOnline(reset = true)
        }
    }
    fun selectOnlinePlugin(id: String?, initialQuery: String = "") {
        onlineJob?.cancel(); onlineGeneration++
        onlineEntry?.let { if (it.status == OnlineStatus.LOADING) it.status = OnlineStatus.IDLE }
        onlineEntry = null
        onlineSongs.value = emptyList(); onlineAlbums.value = emptyList()
        onlineHasMore.value = false; onlineLoading.value = false
        onlineSearchType.value = container.plugins.plugins.value.find { it.metadata.id == id }?.metadata?.searchTypes?.firstOrNull() ?: "song"
        onlinePluginId.value = id
        onlineQuery.value = initialQuery
        onlineSection.value = if (initialQuery.isBlank()) "recommend" else "search"
        onlineCategories.value = emptyList(); onlineCategory.value = null
        if (id == null) return
        onlineLoading.value = true
        action {
            val categories = categoriesCache[id]
                ?: try { container.plugins.categories(id).also { categoriesCache[id] = it } }
                catch (e: Exception) { if (onlinePluginId.value == id) onlineLoading.value = false; throw e }
            if (onlinePluginId.value != id) return@action
            onlineCategories.value = categories; onlineCategory.value = categories.firstOrNull()?.firstLeaf()?.id
            loadOnline(reset = true)
        }
    }
    /**
     * Loads the next page of the current online query into the entry cache. [reset] re-keys
     * (restoring that key's cached state instead of clearing the lists); [force] additionally
     * wipes the entry first (refresh button, config change). In-flight responses of a previous
     * key are dropped by the generation check, like the desktop `sync()`.
     */
    fun loadOnline(reset: Boolean = false, force: Boolean = false) {
        if (!reset && (onlineLoading.value || !onlineHasMore.value)) return
        val id = onlinePluginId.value ?: run { onlineLoading.value = false; return }
        val query = onlineQuery.value.trim()
        val section = onlineSection.value
        val searchType = onlineSearchType.value
        val category = onlineCategory.value
        val key = when {
            section == "link" || (section == "search" && query.isBlank()) -> null
            section == "search" -> OnlineEntry.searchKey(id, searchType, query)
            else -> OnlineEntry.categoryKey(id, category.orEmpty())
        } ?: run { onlineLoading.value = false; return }
        val entry = onlineCache.entry(key) { OnlineEntry(key, id, searchType) }
        if (reset) {
            onlineJob?.cancel(); onlineGeneration++
            onlineEntry?.let { if (it.status == OnlineStatus.LOADING) it.status = OnlineStatus.IDLE }
            if (force) entry.reset()
            onlineEntry = entry
            // Restore this key's cached state instead of clearing the lists.
            onlineSongs.value = entry.tracks
            onlineAlbums.value = entry.albums
            onlineHasMore.value = entry.hasMore
            onlineLoading.value = entry.status == OnlineStatus.LOADING
        }
        if (entry.status == OnlineStatus.LOADING) return
        // Cache hit with a loaded entry: show it without re-requesting (desktop sync()).
        if (reset && entry.loaded) { onlineLoading.value = false; return }
        val generation = onlineGeneration
        onlineLoading.value = true
        onlineJob = viewModelScope.launch {
            entry.status = OnlineStatus.LOADING
            entry.pending = coroutineContext[Job]
            try {
                val next = entry.page + 1
                val songsOut: List<Song>
                val albumsOut: List<Album>
                val hasMore: Boolean
                if (section == "search" && searchType != "song") {
                    val result = container.plugins.searchAlbums(id, query, next, searchType)
                    songsOut = emptyList(); albumsOut = result.items; hasMore = result.hasMore
                } else {
                    val result = if (section == "recommend") container.plugins.recommend(id, next, category) else container.plugins.search(id, query, next)
                    songsOut = result.items; albumsOut = result.albums; hasMore = result.hasMore
                }
                if (generation != onlineGeneration) return@launch
                entry.merge(songsOut, albumsOut, hasMore)
                onlineSongs.value = entry.tracks
                onlineAlbums.value = entry.albums
                onlineHasMore.value = entry.hasMore
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) {
                if (generation == onlineGeneration) {
                    entry.status = OnlineStatus.ERROR
                    entry.error = e.localizedMessage ?: "在线加载失败"
                    message.value = entry.error
                }
            }
            finally {
                if (generation == onlineGeneration) {
                    if (entry.status == OnlineStatus.LOADING) entry.status = OnlineStatus.IDLE
                    entry.pending = null
                    onlineLoading.value = false
                }
            }
        }
    }
    fun downloadSong(song: Song) = downloadAll(listOf(song))
    fun downloadAll(songs: List<Song>) = action {
        if (songs.isEmpty()) return@action
        require(songs.none(PluginJson::isLive)) { "直播电台不支持下载" }
        container.dao.upsert(songs.filter { it.isOnline })
        if (container.downloads.folder == null) { pendingDownloads = songs; downloadFolderRequest.value = songs.first() }
        else { songs.forEach { container.downloads.enqueue(it) }; message.value = "已加入 ${songs.size} 个下载任务，可在设置查看进度" }
    }
    fun cancelPendingDownloads() { pendingDownloads = emptyList(); downloadFolderRequest.value = null }
    fun setDownloadFolder(uri: Uri) = action {
        container.downloads.setFolder(uri)
        pendingDownloads.forEach { container.downloads.enqueue(it) }
        cancelPendingDownloads()
        message.value = "已设置下载目录并加入音乐库"
    }
    fun addAllToPlaylist(id: Long, songs: List<Song>) = action {
        container.dao.upsert(songs.filter { it.isOnline })
        container.dao.appendSongs(id, songs.map { it.id }); message.value = "已添加 ${songs.size} 首到歌单"
    }

    companion object { const val LOCAL_SOURCE = "local" }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = AppViewModel(container) as T
    }
}
