@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.mmplayer.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mmplayer.android.data.Playlist
import com.mmplayer.android.data.Song
import com.mmplayer.android.plugins.Album
import com.mmplayer.android.plugins.AudioQuality
import com.mmplayer.android.plugins.PluginJson

val LocalAlbumOpener = staticCompositionLocalOf<(String, Album, String?) -> Unit> { { _, _, _ -> } }

@Composable
fun AlbumRow(album: Album, open: () -> Unit) {
    Row(Modifier.tvFocus(RoundedCornerShape(14.dp), 1.02f).fillMaxWidth().clickable(onClick = open).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(album.artwork, album.title, Modifier.size(56.dp), seed = album.title, shape = RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(album.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(album.artist + if (album.count > 0) " · ${album.count} 首" else " · 专辑/合集", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(AppIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Square card used in horizontal carousels. */
@Composable
fun AlbumCard(album: Album, open: () -> Unit, modifier: Modifier = Modifier) {
    Column(Modifier.tvFocus(RoundedCornerShape(16.dp)).then(modifier).width(136.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = open)) {
        Artwork(album.artwork, album.title, Modifier.size(136.dp), seed = album.title, shape = RoundedCornerShape(16.dp))
        Text(album.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, start = 2.dp))
        Text(album.artist.ifBlank { if (album.count > 0) "${album.count} 首" else "合集" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 2.dp))
    }
}

@Composable
fun AlbumDetailScreen(root: AppViewModel, pluginId: String, initial: Album, kind: String? = null, back: () -> Unit) {
    val vm: AlbumViewModel = viewModel(factory = AlbumViewModel.Factory(root.container, root.onlineCache, pluginId, initial))
    val album by vm.album.collectAsStateWithLifecycle()
    val songs by vm.songs.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val hasMore by vm.hasMore.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val open = LocalAlbumOpener.current
    var selected by remember { mutableStateOf<Song?>(null) }
    var adding by remember { mutableStateOf<List<Song>?>(null) }
    val expanded = LocalLayout.current.expanded
    val infoPane: @Composable () -> Unit = {
        Column {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.Bottom) {
                Artwork(album.artwork, album.title, Modifier.size(132.dp), seed = album.title, shape = RoundedCornerShape(20.dp))
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(album.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(album.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text(if (album.count > 0) "${album.count} 首 · 已加载 ${songs.size} 首" else "已加载 ${songs.size} 首", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                }
            }
            if (album.description.isNotBlank()) Text(album.description, modifier = Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { vm.allSongs { root.container.player.play(it, source = album.title) } }, enabled = !loading && songs.isNotEmpty(), modifier = Modifier.weight(1f).height(44.dp)) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("播放全部") }
                FilledTonalButton(onClick = { vm.allSongs { adding = it } }, enabled = !loading && songs.isNotEmpty(), modifier = Modifier.height(44.dp), contentPadding = PaddingValues(horizontal = 14.dp)) { Icon(AppIcons.PlaylistAdd, null); Spacer(Modifier.width(4.dp)); Text("加歌单") }
                FilledTonalButton(onClick = { vm.allSongs { root.downloadAll(it) } }, enabled = !loading && songs.isNotEmpty() && songs.none(PluginJson::isLive), modifier = Modifier.height(44.dp), contentPadding = PaddingValues(horizontal = 14.dp)) { Icon(AppIcons.Download, null); Spacer(Modifier.width(4.dp)); Text("下载") }
            }
        }
    }
    val listContent: LazyListScope.() -> Unit = {
            error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) } }
            items(albums, key = { "album:${it.id}" }) { child -> AlbumRow(child) { open(pluginId, child, kind) } }
            items(songs, key = { it.id }) { song -> SongRow(song, { root.container.player.play(songs, songs.indexOf(song), album.title) }, { selected = song }) }
            item { Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                if (hasMore) TextButton(onClick = { vm.loadNext() }, enabled = !loading) { Text(if (error == null) "加载更多" else "重试") }
                else Text("已加载全部", style = MaterialTheme.typography.labelSmall)
            } }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(if (kind == "playlist") album.title else "专辑详情", onBack = back)
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (expanded) Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(380.dp).fillMaxHeight().verticalScroll(rememberScrollState())) { infoPane() }
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), content = listContent)
        } else LazyColumn(Modifier.fillMaxSize()) { item { infoPane() }; listContent() }
    }
    selected?.let { SongActions(root, it, null) { selected = null } }
    adding?.let { list -> AddSongsToPlaylistDialog(root, list) { adding = null } }
}

@Composable
fun AddSongsToPlaylistDialog(vm: AppViewModel, songs: List<Song>, dismiss: () -> Unit) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    if (creating) TextInputDialog("新建歌单并添加", "歌单名称", "", dismiss) { name ->
        vm.action {
            val id = vm.container.dao.createPlaylist(Playlist(name = name.trim()))
            vm.container.dao.upsert(songs.filter { it.isOnline })
            vm.container.dao.appendSongs(id, songs.map { it.id })
            vm.message.value = "已添加 ${songs.size} 首到歌单"
        }
        dismiss()
    } else AlertDialog(onDismissRequest = dismiss, title = { Text("添加 ${songs.size} 首到歌单") }, text = {
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            item { TextButton(onClick = { creating = true }) { Text("＋ 新建歌单") } }
            items(playlists, key = { it.id }) { playlist -> TextButton(onClick = { vm.addAllToPlaylist(playlist.id, songs); dismiss() }) { Text(playlist.name) } }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("取消") } })
}

@Composable
fun QualityDialog(vm: AppViewModel, song: Song?, pluginId: String, preferenceOnly: Boolean = false, dismiss: () -> Unit) {
    if (song?.let(PluginJson::isLive) == true) {
        AlertDialog(onDismissRequest = dismiss, title = { Text("直播") }, text = { Text("直播电台不支持音质选择") }, confirmButton = { TextButton(onClick = dismiss) { Text("关闭") } })
        return
    }
    val known by vm.container.plugins.knownQualities.collectAsStateWithLifecycle()
    val preferred by vm.container.plugins.preferredQualities.collectAsStateWithLifecycle()
    var qualities by remember { mutableStateOf(known[pluginId].orEmpty()) }
    var loading by remember { mutableStateOf(false) }
    var setDefault by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(preferred[pluginId]?.takeUnless { it == "highest" }.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(song?.id, pluginId) {
        val reference = song ?: vm.container.player.current.value?.takeIf { it.pluginId == pluginId } ?: vm.onlineSongs.value.firstOrNull { it.pluginId == pluginId }
        if (reference != null && vm.container.plugins.supports(pluginId, "getQualities") && vm.container.plugins.plugins.value.any { it.enabled && it.metadata.id == pluginId }) {
            loading = true
            try { qualities = vm.container.plugins.qualities(reference) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { error = e.localizedMessage }
            finally { loading = false }
        }
    }
    fun choose(id: String) {
        vm.action {
            if (preferenceOnly || setDefault) vm.container.plugins.setPreferredQuality(pluginId, id)
            if (!preferenceOnly && song != null) vm.container.player.changeQuality(song, id)
        }
        dismiss()
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (preferenceOnly) "插件默认音质" else "选择音质") }, text = {
        Column {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Text(if (preferenceOnly) "默认最高可用；未登录时只列出可访问的音质。" else "当前歌曲切换后保留位置与暂停状态；其他歌曲选择后播放。", style = MaterialTheme.typography.bodySmall)
            if (!preferenceOnly) Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(setDefault, { setDefault = it }); Text("设为此插件默认音质") }
            LazyColumn(Modifier.heightIn(max = 260.dp)) {
                items((listOf(AudioQuality("highest", "最高可用（自动）")) + qualities.asReversed()).distinctBy { it.id }, key = { it.id }) { quality ->
                    TextButton(onClick = { choose(quality.id) }, modifier = Modifier.fillMaxWidth()) { Text(quality.label) }
                }
            }
            if (preferenceOnly) {
                OutlinedTextField(manual, { manual = it }, singleLine = true, modifier = Modifier.tvTextField(), label = { Text("自定义音质 ID（可选）") })
                TextButton(onClick = { choose(manual.ifBlank { "highest" }) }) { Text("保存默认音质") }
            }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("取消") } })
}

/**
 * Desktop onlinepage.tsx:282-318 — the online row's inline quality menu. Sets the plugin-level
 * preferred quality (takes effect on the next playback): the first item clears the preference
 * (= desktop deletes the cfg entry), the rest are the plugin's getQualities for this song.
 */
@Composable
fun QualityMenuDialog(vm: AppViewModel, song: Song, pluginId: String, dismiss: () -> Unit) {
    val preferred by vm.container.plugins.preferredQualities.collectAsStateWithLifecycle()
    var qualities by remember { mutableStateOf<List<AudioQuality>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(song.id, pluginId) {
        try { qualities = vm.container.plugins.qualities(song) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error = e.localizedMessage ?: "获取音质失败" }
    }
    val current = preferred[pluginId]?.takeUnless { it == "highest" || it.isBlank() }
    fun choose(quality: AudioQuality?) {
        vm.action {
            vm.container.plugins.setPreferredQuality(pluginId, quality?.id)
            vm.message.value = if (quality == null) "音质：最高可用（下次播放生效）" else "音质：${quality.label}（下次播放生效）"
            dismiss()
        }
    }
    val list = qualities
    AlertDialog(onDismissRequest = dismiss, title = { Text("音质…") }, text = {
        Column(Modifier.heightIn(max = 360.dp)) {
            when {
                list == null && error == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 10.dp))
                error != null -> Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                else -> {
                    val loaded = list.orEmpty()
                    if (loaded.isEmpty()) Text("没有可选的音质", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                    else LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        item { TextButton(onClick = { choose(null) }, modifier = Modifier.fillMaxWidth()) { Text((if (current == null) "✓ " else "") + "最高可用（默认）") } }
                        items(loaded, key = { it.id }) { quality ->
                            TextButton(onClick = { choose(quality) }, modifier = Modifier.fillMaxWidth()) { Text((if (current == quality.id) "✓ " else "") + quality.label) }
                        }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("取消") } })
}
