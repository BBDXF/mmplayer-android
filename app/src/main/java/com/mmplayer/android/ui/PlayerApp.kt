@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mmplayer.android.ui

import kotlinx.coroutines.flow.collectLatest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.view.WindowCompat
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.mmplayer.android.data.Playlist
import com.mmplayer.android.data.Song
import com.mmplayer.android.search.FuzzyMatch
import kotlinx.coroutines.flow.flowOf
import com.mmplayer.android.plugins.PluginJson
import com.mmplayer.android.player.Diagnostics
import com.mmplayer.android.player.SongArt
import com.mmplayer.android.player.rememberSongCover
import com.google.gson.JsonParser
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

@Composable
fun PlayerApp(vm: AppViewModel) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val message by vm.message.collectAsStateWithLifecycle()
    val error by vm.container.player.error.collectAsStateWithLifecycle()
    val pluginMessage by vm.container.plugins.message.collectAsStateWithLifecycle()
    val current by vm.container.player.current.collectAsStateWithLifecycle()
    val playingNow by vm.container.player.isPlaying.collectAsStateWithLifecycle()
    val dark = isSystemInDarkTheme()
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val light = !dark && route != Destination.Player.route
        WindowCompat.getInsetsController(window, view).apply { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light }
    }
    DownloadFolderPicker(vm)
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.message.value = null } }
    LaunchedEffect(error) { error?.let { snackbar.showSnackbar(it); vm.container.player.clearError() } }
    LaunchedEffect(Unit) {
        vm.container.player.replacedEvents.collectLatest {
            if (snackbar.showSnackbar("已替换播放队列", actionLabel = "撤销", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.container.player.undoReplace()
        }
    }
    LaunchedEffect(pluginMessage) { pluginMessage?.let {
        if (it == "仅试听片段") android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show()
        else snackbar.showSnackbar(it)
        vm.container.plugins.clearMessage()
    } }
    val tabs = listOf(Triple(Destination.Library, "歌单", AppIcons.LibraryMusic), Triple(Destination.Search, "搜索", Icons.Default.Search),
        Triple(Destination.Settings, "设置", Icons.Default.Settings))
    val onTab: (Destination) -> Unit = { destination ->
        nav.navigate(destination.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val openPlayer = { nav.navigate(Destination.Player.route) { launchSingleTop = true }; Unit }
    @Composable
    fun Host(modifier: Modifier) {
        CompositionLocalProvider(
            LocalAlbumOpener provides { id, album, kind -> nav.navigate(Destination.Album.path(id, album, kind)) },
            LocalNowPlaying provides NowPlaying(current?.id, playingNow),
        ) {
    NavHost(nav, Destination.Library.route, modifier) {
        composable(Destination.Library.route) {
            LibraryScreen(vm) { kind, key, title -> nav.navigate(Destination.Songs.path(kind, key, title)) }
        }
        composable(Destination.Search.route) { SearchScreen(vm) }
        composable(Destination.Settings.route) { SettingsScreen(vm) { nav.navigate(Destination.PluginDetail.path(it)) } }
        composable(Destination.Songs.route) { backStack ->
            val kind = backStack.arguments?.getString("kind").orEmpty()
            val key = backStack.arguments?.getString("key").orEmpty()
            val title = backStack.arguments?.getString("title").orEmpty()
            val folderGroups by vm.folderGroups.collectAsStateWithLifecycle()
            val artists by vm.artistGroups.collectAsStateWithLifecycle()
            val all by vm.songs.collectAsStateWithLifecycle()
            val playlistFlow = remember(kind, key) { if (kind == "playlist") vm.container.dao.playlistSongs(key.toLongOrNull() ?: -1) else flowOf(emptyList()) }
            val playlistSongs by playlistFlow.collectAsStateWithLifecycle(emptyList())
            val songs = when (kind) {
                "folder" -> folderGroups.find { it.key == key }?.songs.orEmpty()
                "artist" -> artists.find { it.key == key }?.songs.orEmpty()
                "playlist" -> playlistSongs
                else -> all
            }
            val source = when (kind) { "folder" -> "文件夹 · $title"; "artist" -> "歌手 · $title"; "playlist" -> "歌单 · $title"; else -> title }
            SongListScreen(vm, title, source, songs, if (kind == "playlist") key.toLongOrNull() else null) { nav.popBackStack() }
        }
        composable(Destination.Player.route) { FullPlayerScreen(vm) { nav.popBackStack() } }
        composable(Destination.PluginDetail.route) { stack -> PluginDetailScreen(vm, stack.arguments?.getString("id").orEmpty()) { nav.popBackStack() } }
        composable(Destination.Album.route) { stack ->
            val plugin = stack.arguments?.getString("plugin").orEmpty()
            val album = remember(stack.arguments) { runCatching { PluginJson.album(JsonParser.parseString(stack.arguments?.getString("payload"))) }.getOrNull() }
            if (album != null) AlbumDetailScreen(vm, plugin, album, stack.arguments?.getString("kind")) { nav.popBackStack() }
            else EmptyHint("专辑参数无效，请返回重新打开")
        }
    }
        }
    }
    val inPlayer = route == Destination.Player.route
    // Insets are consumed exactly once. Phone: header takes status bar, bottom bar takes nav bar. Rail layouts take side insets in the rail / content.
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val rail = maxWidth >= 600.dp || (maxWidth > maxHeight && maxHeight < 480.dp)
        val layout = AppLayout(rail = rail, expanded = maxWidth >= 840.dp)
        val firstFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(rail) { if (rail) runCatching { firstFocus.requestFocus() } }
        CompositionLocalProvider(LocalLayout provides layout) {
            if (!rail) Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0),
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    if (!inPlayer) Column(Modifier.background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                        MiniPlayer(vm, openPlayer)
                        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).navigationBarsPadding().height(56.dp)) {
                            tabs.forEach { (destination, title, icon) ->
                                val selected = route == destination.route || (route == Destination.Album.route && destination == Destination.Search)
                                val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                Column(Modifier.tvFocus(RoundedCornerShape(12.dp)).weight(1f).fillMaxHeight().clickable { onTab(destination) },
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Icon(icon, null, Modifier.size(23.dp), tint = tint)
                                    Text(title, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = tint)
                                }
                            }
                        }
                    }
                },
            ) { padding -> Host(Modifier.padding(padding).then(if (inPlayer) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)))) }
            else Box(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxSize()) {
                    if (!inPlayer) Column(Modifier.fillMaxHeight().width(88.dp).background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)).padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        tabs.forEachIndexed { index, (destination, title, icon) ->
                            val selected = route == destination.route || (route == Destination.Album.route && destination == Destination.Search)
                            val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            Column(Modifier.tvFocus(RoundedCornerShape(16.dp)).then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier).padding(vertical = 2.dp).fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { onTab(destination) }.padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Icon(icon, null, Modifier.size(24.dp), tint = tint)
                                Text(title, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = tint)
                            }
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().then(if (inPlayer) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End)))) {
                        Host(Modifier.weight(1f).fillMaxWidth())
                        if (!inPlayer) Box(Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))) { MiniPlayer(vm, openPlayer, Modifier.widthIn(max = 720.dp)) }
                    }
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
            }
        }
    }
}

/** Compact list row (small artwork + title + count); the library grid lays these out in 1–3 columns by width. */
@Composable
private fun GroupCard(name: String, count: Int?, round: Boolean, click: () -> Unit, longClick: (() -> Unit)? = null, more: (() -> Unit)? = null) {
    Row(Modifier.tvFocus(RoundedCornerShape(14.dp), 1.02f).fillMaxWidth().clip(RoundedCornerShape(14.dp)).combinedClickable(onClick = click, onLongClick = longClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(null, name, Modifier.size(52.dp), seed = name, shape = if (round) CircleShape else RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (count != null) "$count 首" else "歌单", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (more != null) IconButton(onClick = more) { Icon(Icons.Default.MoreVert, "歌单操作", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        else Icon(AppIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LibraryScreen(vm: AppViewModel, open: (String, String, String) -> Unit) {
    val folders by vm.folderGroups.collectAsStateWithLifecycle()
    val artists by vm.artistGroups.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val songs by vm.songs.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Playlist?>(null) }
    var creating by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Playlist?>(null) }
    var deleting by remember { mutableStateOf<Playlist?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("我的音乐", actions = { IconButton(onClick = { creating = true }) { Icon(AppIcons.PlaylistAddMirrored, "新建歌单") } })
        PillTabs(listOf("文件夹", "歌手", "我的歌单"), section, { section = it })
        LazyVerticalGrid(GridCells.Adaptive(300.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.padding(bottom = 8.dp).tvFocus(RoundedCornerShape(18.dp), 1.03f).fillMaxWidth().height(72.dp).clip(RoundedCornerShape(18.dp)).background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.primary, Color(0xFF7B2FF7))))
                    .clickable { open("all", "all", "全部歌曲") }.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.MusicNote, null, tint = Color.White, modifier = Modifier.size(28.dp))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text("全部歌曲", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Text("${songs.size} 首", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                    }
                    Icon(AppIcons.ChevronRight, null, tint = Color.White)
                }
            }
            when (section) {
                0, 1 -> {
                    val groups = if (section == 0) folders else artists
                    if (groups.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyHint("还没有音乐，请到设置添加音乐文件夹并扫描") }
                    items(groups, key = { it.key }) { group ->
                        GroupCard(group.name, group.songs.size, round = section == 1, click = { open(if (section == 0) "folder" else "artist", group.key, group.name) })
                    }
                }
                else -> {
                    if (playlists.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyHint("点击右上角创建自己的歌单") }
                    items(playlists, key = { it.id }) { playlist ->
                        GroupCard(playlist.name, null, false, { open("playlist", playlist.id.toString(), playlist.name) }, { menu = playlist }, { menu = playlist })
                    }
                }
            }
        }
    }
    if (creating || editing != null) TextInputDialog(if (creating) "新建歌单" else "重命名歌单", "歌单名称", editing?.name.orEmpty(), { creating = false; editing = null }) { value ->
        if (creating) vm.createPlaylist(value) else editing?.let { vm.renamePlaylist(it.id, value) }
        creating = false; editing = null
    }
    menu?.let { playlist ->
        AlertDialog(onDismissRequest = { menu = null }, title = { Text(playlist.name) }, text = {
            Column {
                TextButton(onClick = { editing = playlist; menu = null }) { Text("重命名") }
                TextButton(onClick = { deleting = playlist; menu = null }) { Text("删除歌单") }
            }
        }, confirmButton = { TextButton(onClick = { menu = null }) { Text("取消") } })
    }
    deleting?.let { playlist -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除歌单？") }, text = { Text("只删除「${playlist.name}」，不会删除音乐文件。") },
        confirmButton = { TextButton(onClick = { vm.deletePlaylist(playlist.id); deleting = null }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }) }
}

@Composable
private fun SongListScreen(vm: AppViewModel, title: String, source: String, songs: List<Song>, playlistId: Long?, back: () -> Unit) {
    var selected by remember { mutableStateOf<Song?>(null) }
    CenteredColumn(840.dp) {
        ScreenHeader(title, subtitle = "${songs.size} 首", onBack = back)
        LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
            item {
                Button(onClick = { vm.container.player.play(songs, source = source) }, enabled = songs.isNotEmpty(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).height(42.dp)) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("播放全部")
                }
            }
            if (songs.isEmpty()) item { EmptyHint("这里还没有歌曲") }
            items(songs, key = { it.id }) { song -> SongRow(song, { vm.container.player.play(songs, songs.indexOf(song), source) }, { selected = song }) }
        }
    }
    selected?.let { song -> SongActions(vm, song, playlistId) { selected = null } }
}

@Composable
internal fun SongRow(song: Song, click: () -> Unit, longClick: () -> Unit, hit: SearchHit? = null) {
    val now = LocalNowPlaying.current
    val isCurrent = now.songId == song.id
    val live = PluginJson.isLive(song)
    val scheme = MaterialTheme.colorScheme
    val cover = rememberSongCover(song)
    Row(Modifier.tvFocus(RoundedCornerShape(12.dp), 1.02f).fillMaxWidth().background(if (isCurrent) scheme.primary.copy(alpha = 0.08f) else Color.Transparent).combinedClickable(onClick = click, onLongClick = longClick).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            SongArt(song, cover, Modifier.fillMaxSize())
            if (isCurrent) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) { EqualizerBars(now.playing, color = Color.White) }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(highlight(song.title, hit?.title), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, color = if (isCurrent) scheme.primary else scheme.onSurface)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (live) { Badge("直播"); Spacer(Modifier.width(6.dp)) }
                Text(highlight(song.artist, hit?.artist) + AnnotatedString(if (song.album.isBlank()) "" else " · ") + highlight(song.album, hit?.album), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            if (hit?.file != null) Text(highlight(song.fileName, hit.file), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            PluginJson.albumRef(song)?.let { album ->
                val open = LocalAlbumOpener.current
                Text("查看专辑 ›", style = MaterialTheme.typography.labelSmall, color = scheme.primary, modifier = Modifier.tvFocus(RoundedCornerShape(6.dp)).clip(RoundedCornerShape(4.dp)).clickable { song.pluginId?.let { open(it, album, null) } }.padding(vertical = 3.dp))
            }
        }
        IconButton(onClick = longClick) { Icon(Icons.Default.MoreVert, "歌曲操作", tint = scheme.onSurfaceVariant) }
    }
}

@Composable
private fun highlight(text: String, match: FuzzyMatch?): AnnotatedString {
    val color = MaterialTheme.colorScheme.primary
    return buildAnnotatedString {
        append(text)
        match?.positions?.filter { it in text.indices }?.forEach { addStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold), it, it + 1) }
    }
}

@Composable
internal fun SongActions(vm: AppViewModel, song: Song, playlistId: Long?, dismiss: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf(false) }
    var qualityMenu by remember { mutableStateOf(false) }
    val open = LocalAlbumOpener.current
    val canQuality = song.pluginId != null && !PluginJson.isLive(song) && vm.container.plugins.supports(song.pluginId, "getQualities")
    if (adding) AddSongsToPlaylistDialog(vm, listOf(song), dismiss)
    else if (quality && song.pluginId != null) QualityDialog(vm, song, song.pluginId, dismiss = dismiss)
    else if (qualityMenu && song.pluginId != null) QualityMenuDialog(vm, song, song.pluginId, dismiss)
    else AlertDialog(onDismissRequest = dismiss, title = { Text(song.title) }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            TextButton(onClick = { vm.container.player.play(listOf(song)); dismiss() }) { Text("播放") }
            TextButton(onClick = { vm.container.player.enqueue(song, next = true); vm.message.value = "将在下一首播放"; dismiss() }) { Text("下一首播放") }
            TextButton(onClick = { vm.container.player.enqueue(song); vm.message.value = "已加入队列"; dismiss() }) { Text("加入队列") }
            TextButton(onClick = { adding = true }) { Text("添加到歌单") }
            if (song.isOnline && !PluginJson.isLive(song)) TextButton(onClick = { vm.downloadSong(song); dismiss() }) { Text("下载") }
            if (canQuality) TextButton(onClick = { quality = true }) { Text("选择音质") }
            // Desktop onlinepage.tsx:288 — plugin-level quality preference, effective next playback.
            if (canQuality) TextButton(onClick = { qualityMenu = true }) { Text("音质…") }
            PluginJson.albumRef(song)?.let { album -> TextButton(onClick = { song.pluginId?.let { open(it, album, null) }; dismiss() }) { Text("打开专辑") } }
            if (playlistId != null) TextButton(onClick = { vm.removeFromPlaylist(playlistId, song); dismiss() }) { Text("从此歌单移除") }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("取消") } })
}

private const val PROJECT_URL = "https://github.com/BBDXF/mmplayer-android"

@Composable
private fun SettingsScreen(vm: AppViewModel, openPlugin: (String) -> Unit) {
    val context = LocalContext.current
    val folders by vm.folders.collectAsStateWithLifecycle()
    val progress by vm.container.scanner.progress.collectAsStateWithLifecycle()
    val opening by vm.openingStream.collectAsStateWithLifecycle()
    val installing by vm.installingPlugin.collectAsStateWithLifecycle()
    var urlDialog by remember { mutableStateOf(false) }
    var installDialog by remember { mutableStateOf(false) }
    var proxyDialog by remember { mutableStateOf(false) }
    var proxyValue by remember { mutableStateOf(vm.container.proxyConfig.raw()) }
    var removing by remember { mutableStateOf<com.mmplayer.android.data.MusicFolder?>(null) }
    var fileAccess by remember { mutableStateOf(fileAccessGranted(context)) }
    val filePermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { fileAccess = fileAccessGranted(context) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { fileAccess = fileAccessGranted(context) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.data?.let { uri ->
            vm.action {
                val flags = (result.data?.flags ?: 0) and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                context.contentResolver.takePersistableUriPermission(uri, flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
                vm.container.scanner.addFolder(uri)
                vm.container.scanner.scan()
            }
        }
    }
    CenteredColumn(720.dp) {
        ScreenHeader("设置")
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                SettingsGroup("音乐库") {
                    SettingsRow("添加音乐文件夹", subtitle = "使用系统文件选择器，可添加多个文件夹", icon = AppIcons.CreateNewFolder, onClick = {
                        context.safeLaunch { picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)) }
                    })
                    SettingsDivider()
                    SettingsRow("本地播放权限", subtitle = when {
                        fileAccess -> "已授权 · 本地歌曲可直接播放"
                        android.os.Build.VERSION.SDK_INT >= 30 -> "未授权 · 点按授予「所有文件访问」，本地歌曲才能播放"
                        else -> "未授权 · 点按授予存储权限"
                    }, icon = AppIcons.LibraryMusic, onClick = {
                        if (android.os.Build.VERSION.SDK_INT >= 30) {
                            context.safeLaunch { context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))) }
                        } else {
                            filePermLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                    })
                    folders.forEach { folder -> key(folder.uri) {
                        SettingsDivider()
                        SettingsRow(folder.name, subtitle = Uri.decode(folder.uri), icon = AppIcons.Folder, trailing = { IconButton(onClick = { removing = folder }) { Icon(AppIcons.DeleteOutline, "移除文件夹") } })
                    } }
                    SettingsDivider()
                    SettingsRow(if (progress.running) "正在扫描…" else "重新扫描", subtitle = "发现 ${progress.visited} 首 · 更新 ${progress.updated} 首" + if (progress.message.isNotBlank()) "\n${progress.message}" else "",
                        icon = Icons.Default.Refresh, enabled = !progress.running, onClick = { vm.rescan() })
                    if (progress.running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                }
            }
            item { PluginSettings(vm, openPlugin) }
            item {
                SettingsGroup("网络") {
                    SettingsRow("打开网络流 / M3U", subtitle = if (opening) "正在加载播放列表…" else "支持 HTTP、HTTPS、HLS 与 M3U 播放列表", icon = AppIcons.Link, enabled = !opening, onClick = { urlDialog = true })
                    SettingsDivider()
                    SettingsRow("代理", subtitle = when {
                        proxyValue.isBlank() -> "未设置 · 跟随系统默认"
                        proxyValue.equals("none", ignoreCase = true) -> "直连 · 忽略系统代理"
                        else -> proxyValue
                    }, icon = AppIcons.Public, onClick = { proxyDialog = true })
                    SettingsDivider()
                    SettingsRow("安装插件", subtitle = if (installing) "正在安装…" else "粘贴插件 JS 地址，GitHub blob/raw 均可；插件参考 mmplayer dev-plugin 分支", icon = AppIcons.Extension, enabled = !installing, onClick = { installDialog = true })
                }
            }
            item {
                val info = remember { context.packageManager.getPackageInfo(context.packageName, 0) }
                val debug = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                val code = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
                val openUrl = { url: String ->
                    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    catch (_: android.content.ActivityNotFoundException) { vm.message.value = "未找到浏览器，请访问 $url" }
                }
                val (mpvVersion, ffmpegVersion) = remember {
                    Diagnostics.versions(runCatching { vm.container.player.engine }.getOrNull())
                }
                SettingsGroup("关于", hint = "本地优先，无需账户。在线来源均由插件提供，使用第三方非官方接口，可能随时变动；仅安装可信插件。") {
                    SettingsRow("mmplayer", subtitle = "版本 ${info.versionName} (${code})" + if (debug) " · 调试版" else "", icon = Icons.Default.Info)
                    SettingsDivider()
                    SettingsRow("mpv 引擎", subtitle = mpvVersion ?: "—", icon = AppIcons.GraphicEq)
                    SettingsDivider()
                    SettingsRow("ffmpeg", subtitle = ffmpegVersion ?: "—", icon = AppIcons.MusicNote)
                    SettingsDivider()
                    SettingsRow("项目主页", subtitle = PROJECT_URL.removePrefix("https://"), icon = AppIcons.Link, onClick = { openUrl(PROJECT_URL) })
                    SettingsDivider()
                    SettingsRow("检查更新", subtitle = "前往 GitHub Releases 下载最新安装包", icon = AppIcons.Download, onClick = { openUrl("$PROJECT_URL/releases/latest") })
                    SettingsDivider()
                    SettingsRow("反馈问题", subtitle = "提交 Issue，请附上版本号与插件日志", icon = AppIcons.Description, onClick = { openUrl("$PROJECT_URL/issues") })
                }
            }
        }
    }
    if (urlDialog) TextInputDialog("打开网络流/M3U URL", "https://…", "", { urlDialog = false }) { url -> vm.openStream(url); urlDialog = false }
    if (proxyDialog) TextInputDialog("代理", "http://host:port、host:port 或 socks5://…；none = 强制直连，留空 = 系统默认", proxyValue, { proxyDialog = false }) { value ->
        vm.container.proxyConfig.set(value)
        proxyValue = value.trim()
        proxyDialog = false
    }
    if (installDialog) InstallPluginDialog(vm, { installDialog = false })
    removing?.let { folder ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("移除文件夹？") }, text = { Text("从音乐库移除「${folder.name}」及关联歌单记录，不会删除原始文件。") },
            confirmButton = { TextButton(onClick = {
                vm.action {
                    vm.container.scanner.removeFolder(folder.uri)
                    vm.container.downloads.clearFolderIfMatches(folder.uri)
                    runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(folder.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
                removing = null
            }) { Text("移除") } }, dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } })
    }
}

/** Local playback reads resolved paths directly (mpv has no content:// support), so it
 *  needs all-files access on API 30+ and the legacy storage permission below that. */
private fun fileAccessGranted(context: Context): Boolean = if (android.os.Build.VERSION.SDK_INT >= 30) {
    android.os.Environment.isExternalStorageManager()
} else {
    androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
}

@Composable
fun TextInputDialog(title: String, label: String, initial: String, dismiss: () -> Unit, confirm: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = { OutlinedTextField(value, { value = it }, label = { Text(label) }, singleLine = true, modifier = Modifier.tvTextField()) },
        confirmButton = { TextButton(onClick = { confirm(value) }, enabled = value.isNotBlank()) { Text("确定") } }, dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}

/** Plugin install from a pasted URL (or several, one per line); stays open with a progress indicator while the install runs. */
@Composable
private fun InstallPluginDialog(vm: AppViewModel, dismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }
    val installing by vm.installingPlugin.collectAsStateWithLifecycle()
    LaunchedEffect(installing) { if (submitted && !installing) dismiss() }
    AlertDialog(onDismissRequest = { if (!installing) dismiss() }, title = { Text("安装插件") }, text = {
        Column {
            OutlinedTextField(text, { text = it }, label = { Text("插件 URL") }, minLines = 3, maxLines = 6, enabled = !installing, modifier = Modifier.tvTextField())
            Text("每行一个地址，可批量安装；GitHub blob/raw 均可；插件参考 mmplayer dev-plugin 分支。仅安装可信插件。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
            if (installing) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
        }
    }, confirmButton = { TextButton(onClick = { submitted = true; vm.installPlugin(text) }, enabled = text.isNotBlank() && !installing) { Text(if (installing) "安装中…" else "安装") } },
        dismissButton = { TextButton(onClick = dismiss, enabled = !installing) { Text("取消") } })
}

@Composable
fun EmptyHint(text: String) { Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp)) }
