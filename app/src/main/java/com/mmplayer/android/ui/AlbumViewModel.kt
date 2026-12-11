package com.mmplayer.android.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mmplayer.android.AppContainer
import com.mmplayer.android.data.Song
import com.mmplayer.android.plugins.Album
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Album/playlist detail backed by the shared [OnlineEntryCache] — the Android trim of the
 * desktop album stack (onlinepage.tsx:192-210): reopening the same album restores the cached
 * pages instead of re-requesting, and paging keeps the entry's seen-dedup/cap semantics.
 */
class AlbumViewModel(private val container: AppContainer, cache: OnlineEntryCache, val pluginId: String, initial: Album) : ViewModel() {
    private val entryKey = OnlineEntry.albumKey(pluginId, initial.id)
    private val entry = cache.entry(entryKey) { OnlineEntry(entryKey, pluginId, songCap = OnlineEntry.CAP_ALBUM) }
    val album = MutableStateFlow(entry.album ?: initial)
    val songs = MutableStateFlow<List<Song>>(emptyList())
    val albums = MutableStateFlow<List<Album>>(emptyList())
    val hasMore = MutableStateFlow(true)
    val loading = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    private val mutex = Mutex()
    init {
        publish()
        if (!entry.loaded && entry.status != OnlineStatus.LOADING) loadNext()
    }
    private fun publish() {
        entry.album?.let { album.value = it }
        songs.value = entry.tracks
        albums.value = entry.albums
        hasMore.value = entry.hasMore
        loading.value = entry.status == OnlineStatus.LOADING
    }
    private suspend fun nextPage() {
        val result = container.plugins.albumInfo(pluginId, album.value, entry.page + 1)
        entry.album = result.album
        entry.merge(result.items, result.albums, result.hasMore)
        publish()
    }
    fun loadNext() {
        if (entry.status == OnlineStatus.LOADING || !entry.hasMore) return
        viewModelScope.launch { mutex.withLock {
            entry.status = OnlineStatus.LOADING; entry.error = ""; error.value = null; publish()
            try { nextPage() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) {
                entry.status = OnlineStatus.ERROR
                entry.error = e.localizedMessage ?: "专辑加载失败"
                error.value = entry.error
            }
            finally { if (entry.status == OnlineStatus.LOADING) entry.status = OnlineStatus.IDLE; publish() }
        } }
    }
    fun allSongs(action: (List<Song>) -> Unit) {
        if (entry.status == OnlineStatus.LOADING) return
        viewModelScope.launch { mutex.withLock {
            entry.status = OnlineStatus.LOADING; error.value = null; publish()
            try {
                while (entry.hasMore) {
                    require(entry.page < 1000 && entry.tracks.size < 20_000) { "专辑过大，请分批操作" }
                    nextPage()
                }
                require(entry.tracks.isNotEmpty()) { "请先打开一个具体合集" }
                action(entry.tracks)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { error.value = e.localizedMessage ?: "加载全部歌曲失败" }
            finally { if (entry.status == OnlineStatus.LOADING) entry.status = OnlineStatus.IDLE; publish() }
        } }
    }
    class Factory(private val container: AppContainer, private val cache: OnlineEntryCache, private val id: String, private val album: Album) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = AlbumViewModel(container, cache, id, album) as T
    }
}