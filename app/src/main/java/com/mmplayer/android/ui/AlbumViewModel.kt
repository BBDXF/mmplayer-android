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

class AlbumViewModel(private val container: AppContainer, val pluginId: String, initial: Album) : ViewModel() {
    val album = MutableStateFlow(initial)
    val songs = MutableStateFlow<List<Song>>(emptyList())
    val albums = MutableStateFlow<List<Album>>(emptyList())
    val hasMore = MutableStateFlow(true)
    val loading = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    private var page = 0
    private val mutex = Mutex()
    init { loadNext() }
    private suspend fun nextPage() {
        val result = container.plugins.albumInfo(pluginId, album.value, page + 1)
        album.value = result.album
        songs.value = (songs.value + result.items).distinctBy { it.id }
        albums.value = (albums.value + result.albums).distinctBy { it.id }
        hasMore.value = result.hasMore; page++
    }
    fun loadNext() {
        if (loading.value || !hasMore.value) return
        viewModelScope.launch { mutex.withLock {
            loading.value = true; error.value = null
            try { nextPage() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { error.value = e.localizedMessage ?: "专辑加载失败" }
            finally { loading.value = false }
        } }
    }
    fun allSongs(action: (List<Song>) -> Unit) {
        if (loading.value) return
        viewModelScope.launch { mutex.withLock {
            loading.value = true; error.value = null
            try {
                while (hasMore.value) {
                    require(page < 1000 && songs.value.size < 20_000) { "专辑过大，请分批操作" }
                    nextPage()
                }
                require(songs.value.isNotEmpty()) { "请先打开一个具体合集" }
                action(songs.value)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { error.value = e.localizedMessage ?: "加载全部歌曲失败" }
            finally { loading.value = false }
        } }
    }
    class Factory(private val container: AppContainer, private val id: String, private val album: Album) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = AlbumViewModel(container, id, album) as T
    }
}
