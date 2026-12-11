@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.mmplayer.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmplayer.android.data.Song
import com.mmplayer.android.ui.AppViewModel.Companion.LOCAL_SOURCE

/**
 * Unified search/discover page: pick a source (本地 or any enabled music plugin).
 * Local searches live as you type; online sources show recommendations when the box is empty and
 * search results in place after submitting, with a one-tap way back to recommendations.
 */
@Composable
fun SearchScreen(vm: AppViewModel) {
    val installed by vm.container.plugins.plugins.collectAsStateWithLifecycle()
    val plugins = installed.filter { it.enabled && it.metadata.type == "music" }.sortedByDescending { it.builtin }
    val source by vm.searchSource.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val current = plugins.find { it.metadata.id == source }
    val local = source == LOCAL_SOURCE || current == null
    var linkDialog by remember { mutableStateOf(false) }

    // Source removed/disabled → fall back to local; first visit after start → load the remembered source.
    // Read live values: composed state can lag a frame behind a chip tap that already selected the plugin.
    LaunchedEffect(source, plugins.map { it.metadata.id }) {
        if (source != LOCAL_SOURCE && current == null) vm.selectSearchSource(LOCAL_SOURCE)
        else if (current != null && vm.onlinePluginId.value != source) vm.selectOnlinePlugin(source)
    }
    // Clearing the box while viewing online results returns to recommendations.
    LaunchedEffect(query.isBlank()) { if (!local && query.isBlank() && vm.onlineSection.value == "search") vm.showRecommend() }

    CenteredColumn(960.dp) {
        ScreenHeader("搜索")
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = LOCAL_SOURCE) { PillChip("本地", local, { vm.selectSearchSource(LOCAL_SOURCE) }) }
            items(plugins, key = { it.metadata.id }) { plugin ->
                PillChip(plugin.metadata.name, !local && source == plugin.metadata.id, { vm.selectSearchSource(plugin.metadata.id) })
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextField(value = query, onValueChange = { vm.query.value = it }, singleLine = true, shape = CircleShape,
                placeholder = { Text(when {
                    local -> "歌名、歌手、专辑、文件名"
                    source == "builtin.radio.cn" -> "搜索电台名称"
                    else -> "在 ${current?.metadata?.name} 中搜索"
                }) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { if (local) vm.query.value = "" else vm.showRecommend() }) { Icon(Icons.Default.Close, "清空") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.submitSearch() }),
                colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.tvTextField().weight(1f))
            if (!local) {
                TextButton(onClick = { vm.submitSearch() }, enabled = query.isNotBlank()) { Text("搜索") }
                if (current?.metadata?.capabilities?.contains("resolveUrl") == true)
                    IconButton(onClick = { linkDialog = true }) { Icon(AppIcons.Link, if (source == "builtin.radio.cn") "打开直播流地址" else "打开分享链接") }
            }
        }
        if (local) LocalResults(vm, query, plugins.isNotEmpty())
        else OnlineResults(vm)
    }
    if (linkDialog && current != null) LinkDialog(vm, current.metadata.id) { linkDialog = false }
}

@Composable
private fun LocalResults(vm: AppViewModel, query: String, hasOnline: Boolean) {
    val results by vm.searchResults.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Song?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        if (query.isBlank()) item { LocalHelp(hasOnline) }
        else if (results.isEmpty()) item { EmptyHint("本地没有匹配的歌曲" + if (hasOnline) "，可切换到上方在线来源搜索" else "") }
        items(results, key = { it.song.id }) { hit ->
            SongRow(hit.song, { vm.container.player.play(results.map { it.song }, results.indexOf(hit), "本地搜索 · $query") }, { selected = hit.song }, hit)
        }
    }
    selected?.let { song -> SongActions(vm, song, null) { selected = null } }
}

@Composable
private fun LocalHelp(hasOnline: Boolean) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("搜索本地音乐", style = MaterialTheme.typography.titleMedium)
        Text("边输入边显示结果，同时匹配歌名、歌手、专辑和文件名。", style = MaterialTheme.typography.bodyMedium, color = muted)
        Spacer(Modifier.height(4.dp))
        listOf(
            "模糊匹配" to "字符按顺序出现即可，不必连续，如「周伦」可匹配「周杰伦」，「jay」可匹配「Jay Chou」",
            "空格分词" to "多个词需同时满足，可分别命中不同字段，如「周 晴」匹配「周杰伦 - 晴天」",
            "大小写" to "关键词含大写字母时区分大小写，全小写时不区分",
        ).forEach { (title, body) ->
            Row { Text("• $title：", style = MaterialTheme.typography.bodyMedium); Text(body, style = MaterialTheme.typography.bodyMedium, color = muted) }
        }
        Spacer(Modifier.height(4.dp))
        Text(if (hasOnline) "想找在线音乐？点上方的在线来源（如网易云、哔哩哔哩），可浏览推荐或直接搜索。"
            else "想搜索在线音乐？到「设置 → 插件」安装或启用音乐插件后，这里会出现对应的来源。",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun OnlineResults(vm: AppViewModel) {
    val installed by vm.container.plugins.plugins.collectAsStateWithLifecycle()
    val selectedId by vm.onlinePluginId.collectAsStateWithLifecycle()
    val currentPlugin = installed.find { it.metadata.id == selectedId }
    val searchedFor by vm.onlineQuery.collectAsStateWithLifecycle()
    val songs by vm.onlineSongs.collectAsStateWithLifecycle()
    val loading by vm.onlineLoading.collectAsStateWithLifecycle()
    val hasMore by vm.onlineHasMore.collectAsStateWithLifecycle()
    val albums by vm.onlineAlbums.collectAsStateWithLifecycle()
    val categories by vm.onlineCategories.collectAsStateWithLifecycle()
    val category by vm.onlineCategory.collectAsStateWithLifecycle()
    val section by vm.onlineSection.collectAsStateWithLifecycle()
    val searchType by vm.onlineSearchType.collectAsStateWithLifecycle()
    val categoryGroup = categories.find { it.contains(category) } ?: categories.firstOrNull()
    val canRecommend = currentPlugin?.metadata?.capabilities?.contains("recommend") == true
    val opener = LocalAlbumOpener.current
    var selected by remember { mutableStateOf<Song?>(null) }
    val searching = section == "search"
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Albums/playlists are compact rows; wide screens use several columns. The page only scrolls vertically.
        val albumColumns = (maxWidth / 300.dp).toInt().coerceIn(1, 3)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            if (searching) {
                // Results header with a direct way back to recommendations.
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("「$searchedFor」的搜索结果", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (canRecommend) TextButton(onClick = { vm.showRecommend() }) { Icon(AppIcons.Public, null, Modifier.size(18.dp)); Text(" 返回推荐") }
                    }
                }
                if (currentPlugin?.metadata?.searchTypes.orEmpty().size > 1) item {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        currentPlugin?.metadata?.searchTypes.orEmpty().forEach { key ->
                            val title = when (key) { "playlist" -> "歌单"; "album" -> "专辑"; else -> "单曲" }
                            PillChip(title, searchType == key, { vm.onlineSearchType.value = key; vm.loadOnline(reset = true) })
                        }
                    }
                }
            } else if (categories.isNotEmpty()) {
                item { LazyRow(Modifier.padding(top = 4.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories, key = { it.id }) { entry -> PillChip(entry.name, entry.contains(category), { vm.onlineCategory.value = entry.firstLeaf().id; vm.loadOnline(reset = true) }) }
                } }
                if (categoryGroup?.children?.isNotEmpty() == true) item { LazyRow(Modifier.padding(top = 8.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categoryGroup.children, key = { it.id }) { child -> PillChip(child.name, child.id == category, { vm.onlineCategory.value = child.id; vm.loadOnline(reset = true) }) }
                } }
            }
            if (!loading && songs.isEmpty() && albums.isEmpty()) item {
                EmptyHint(when {
                    searching -> "没有找到相关结果，可换个关键词或切换来源"
                    !canRecommend -> "该来源不提供推荐，请在上方输入关键词搜索"
                    else -> "暂无推荐内容，可刷新或切换来源"
                })
            }
            if (albums.isNotEmpty()) {
                if (!searching) item { SectionTitle("推荐歌单 / 专辑") }
                items(albums.chunked(albumColumns), key = { row -> "albums:" + row.first().id }) { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { album -> Box(Modifier.weight(1f)) { AlbumRow(album) { selectedId?.let { opener(it, album, if (searching && searchType == "playlist") "playlist" else null) } } } }
                        repeat(albumColumns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (songs.isNotEmpty()) item { SectionTitle(if (searching) "单曲" else "推荐歌曲") }
            }
            items(songs, key = { it.id }) { song -> SongRow(song, { vm.container.player.play(songs, songs.indexOf(song), listOfNotNull(currentPlugin?.metadata?.name, if (searching) "搜索结果" else "推荐").joinToString(" · ")) }, { selected = song }) }
            item { Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (hasMore) FilledTonalButton(onClick = { vm.loadOnline() }, enabled = !loading) { Text("加载更多") }
                else if (songs.isNotEmpty() || albums.isNotEmpty()) Text("已显示全部结果", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!hasMore && !searching && canRecommend) TextButton(onClick = { vm.loadOnline(reset = true, force = true) }, enabled = !loading) { Text("刷新") }
            } }
        }
    }
    selected?.let { SongActions(vm, it, null) { selected = null } }
}

/** Opens a share link / stream URL through the source plugin's resolveUrl. */
@Composable
private fun LinkDialog(vm: AppViewModel, pluginId: String, dismiss: () -> Unit) {
    val opener = LocalAlbumOpener.current
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val radio = pluginId == "builtin.radio.cn"
    AlertDialog(onDismissRequest = { if (!busy) dismiss() }, title = { Text(if (radio) "打开直播流地址" else "打开分享链接") }, text = {
        Column {
            OutlinedTextField(text, { text = it }, label = { Text(if (radio) "HTTP/HTTPS 直播流地址" else "分享链接") },
                placeholder = { Text(if (radio) "https://… .m3u8 / .mp3 / .aac" else "歌曲 / 专辑 / 收藏夹 / 合集 URL") }, modifier = Modifier.tvTextField().fillMaxWidth())
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
        }
    }, confirmButton = {
        TextButton(enabled = text.isNotBlank() && !busy, onClick = { vm.action {
            busy = true
            try {
                val result = vm.container.plugins.resolveUrl(pluginId, text)
                result.album?.let { opener(pluginId, it, null) }
                result.song?.let { vm.container.player.play(listOf(it)) }
                dismiss()
            } finally { busy = false }
        } }) { Text("打开") }
    }, dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text("取消") } })
}
