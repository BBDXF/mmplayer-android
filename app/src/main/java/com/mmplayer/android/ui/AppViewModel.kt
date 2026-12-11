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
    private var page = 0
    private var onlineGeneration = 0
    private var onlineJob: Job? = null
    /** Tier-ranked local search (pinyin + initials + fuzzy), port of the desktop search.ts. Keys are cached across queries. */
    private val searchRanker = SearchRanker()
    init {
        viewModelScope.launch {
            container.plugins.configChanges.collect { change ->
                val id = onlinePluginId.value
                if (change != null && id == change.pluginId) {
                    try {
                        val cats = container.plugins.categories(id)
                        if (onlinePluginId.value == id) {
                            onlineCategories.value = cats
                            if (cats.none { it.contains(onlineCategory.value) }) onlineCategory.value = cats.firstOrNull()?.firstLeaf()?.id
                            loadOnline(reset = true)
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
    /** Install a plugin from a URL; installFromUrl throws IllegalArgumentException with a Chinese message. */
    fun installPlugin(url: String) {
        installingPlugin.value = true
        viewModelScope.launch {
            try {
                val name = container.plugins.installFromUrl(url)
                message.value = "已安装插件：$name"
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
        onlineSongs.value = emptyList(); onlineAlbums.value = emptyList()
        onlineHasMore.value = false
        onlineSearchType.value = container.plugins.plugins.value.find { it.metadata.id == id }?.metadata?.searchTypes?.firstOrNull() ?: "song"
        onlineLoading.value = true
        onlinePluginId.value = id
        onlineQuery.value = initialQuery
        onlineSection.value = if (initialQuery.isBlank()) "recommend" else "search"
        onlineCategories.value = emptyList(); onlineCategory.value = null
        action {
            if (id != null) {
                val categories = try { container.plugins.categories(id) }
                catch (e: Exception) { if (onlinePluginId.value == id) onlineLoading.value = false; throw e }
                if (onlinePluginId.value != id) return@action
                onlineCategories.value = categories; onlineCategory.value = categories.firstOrNull()?.firstLeaf()?.id
            }
            loadOnline(reset = true)
        }
    }
    fun loadOnline(reset: Boolean = false) {
        if (!reset && (onlineLoading.value || !onlineHasMore.value)) return
        if (reset) {
            onlineJob?.cancel(); onlineGeneration++; page = 0
            onlineSongs.value = emptyList(); onlineHasMore.value = false
            onlineAlbums.value = emptyList()
        }
        val generation = onlineGeneration
        val id = onlinePluginId.value ?: run { onlineLoading.value = false; return }
        val query = onlineQuery.value.trim()
        val section = onlineSection.value
        val searchType = onlineSearchType.value
        val category = onlineCategory.value
        if (section == "link" || (section == "search" && query.isBlank())) { onlineLoading.value = false; return }
        onlineLoading.value = true
        onlineJob = viewModelScope.launch {
            try {
                val next = page + 1
                if (section == "search" && searchType != "song") {
                    val result = container.plugins.searchAlbums(id, query, next, searchType)
                    if (generation != onlineGeneration) return@launch
                    onlineAlbums.value = (onlineAlbums.value + result.items).distinctBy { it.id }
                    onlineHasMore.value = result.hasMore
                } else {
                    val result = if (section == "recommend") container.plugins.recommend(id, next, category) else container.plugins.search(id, query, next)
                    if (generation != onlineGeneration) return@launch
                    onlineSongs.value = (onlineSongs.value + result.items).distinctBy { it.id }
                    onlineAlbums.value = (onlineAlbums.value + result.albums).distinctBy { it.id }
                    onlineHasMore.value = result.hasMore
                }
                page = next
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { if (generation == onlineGeneration) message.value = e.localizedMessage ?: "在线加载失败" }
            finally { if (generation == onlineGeneration) onlineLoading.value = false }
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
