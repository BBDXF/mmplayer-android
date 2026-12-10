@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.mmplayer.android.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.mmplayer.android.plugins.InstalledPlugin

@Composable
fun PluginSettings(vm: AppViewModel, openDetail: (String) -> Unit = {}) {
    val context = LocalContext.current
    val plugins by vm.container.plugins.plugins.collectAsStateWithLifecycle()
    val logs by vm.container.plugins.logs.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val order by vm.container.plugins.lyricsOrder.collectAsStateWithLifecycle()
    val lyricsPlugins = remember(plugins, order) { vm.container.plugins.orderedLyrics(enabledOnly = false) }
    val showTranslation by vm.container.lyricsSettings.showTranslation.collectAsStateWithLifecycle()
    var viewed by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<InstalledPlugin?>(null) }
    var busy by remember { mutableStateOf(false) }
    val folder by vm.container.downloads.folderState.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.action { busy = true; try { vm.container.plugins.import(it); vm.message.value = "插件已导入并启用" } finally { busy = false } } }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.data?.let { uri -> vm.action {
            val flags = (result.data?.flags ?: 0) and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            require(flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0) { "未获得写入权限" }
            context.contentResolver.takePersistableUriPermission(uri, flags)
            vm.container.downloads.setFolder(uri); vm.message.value = "下载目录已加入音乐库"
        } }
    }
    Column(Modifier.fillMaxWidth()) {
        SettingsGroup("插件", hint = "插件可访问网络并执行 JavaScript，仅导入可信来源。") {
            SettingsRow("导入 .js 插件", icon = AppIcons.UploadFile, enabled = !busy, onClick = { context.safeLaunch { picker.launch(arrayOf("*/*")) } })
            SettingsDivider()
            SettingsRow("安装示例插件", icon = AppIcons.Extension, enabled = !busy, onClick = { vm.action { busy = true; try { vm.container.plugins.installSamples(); vm.message.value = "示例插件已安装" } finally { busy = false } } })
            SettingsDivider()
            SettingsRow("全部插件日志", subtitle = "含导入失败记录", icon = AppIcons.Description, onClick = { viewed = "*" })
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        }
        val musicPlugins = plugins.filter { it.metadata.type != "lyrics" }
        if (musicPlugins.isNotEmpty()) SettingsGroup("音乐来源") { musicPlugins.forEachIndexed { i, plugin -> key(plugin.metadata.id) {
            if (i > 0) SettingsDivider()
            PluginBlock(vm, plugin, -1, lyricsPlugins, openDetail, { viewed = it }, { deleting = it })
        } } }
        SettingsGroup("歌词", hint = "在线来源自己的歌词优先；否则同时搜索以下来源，选最匹配的一首，分数接近时按此顺序。匹配不对时，可在播放页「歌词」按钮里手动搜索指定。") {
            SettingsRow("显示翻译", subtitle = "译文在原文下方显示；关闭不影响歌词缓存", icon = AppIcons.Translate, trailing = { Switch(showTranslation, { vm.container.lyricsSettings.setShowTranslation(it) }) })
            SettingsDivider()
            LyricsCacheRow(vm)
            lyricsPlugins.forEachIndexed { i, plugin -> key(plugin.metadata.id) {
                SettingsDivider()
                PluginBlock(vm, plugin, i, lyricsPlugins, openDetail, { viewed = it }, { deleting = it })
            } }
        }
        SettingsGroup("下载") {
            SettingsRow("下载目录", subtitle = folder?.let(Uri::decode) ?: "尚未设置，首次下载时选择", icon = AppIcons.Download, onClick = { context.safeLaunch { folderPicker.launch(treeIntent()) } }, trailing = { Text("选择", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge) })
            downloads.takeLast(10).reversed().forEach { work ->
                SettingsDivider()
                val title = work.progress.getString("title") ?: work.outputData.getString("title") ?: "音乐下载"
                val percent = work.progress.getInt("percent", 0)
                SettingsRow(title, subtitle = when (work.state) {
                    WorkInfo.State.SUCCEEDED -> "已完成并加入音乐库"
                    WorkInfo.State.FAILED -> work.outputData.getString("error") ?: "下载失败"
                    WorkInfo.State.RUNNING -> if (percent < 0) "正在下载" else "正在下载 $percent%"
                    WorkInfo.State.CANCELLED -> "已取消"
                    else -> "等待网络/任务调度"
                }, trailing = if (!work.state.isFinished) ({ IconButton(onClick = { vm.container.downloads.work.cancelWorkById(work.id) }) { Icon(Icons.Default.Close, "取消下载") } }) else null)
            }
        }
    }
    viewed?.let { id -> AlertDialog(onDismissRequest = { viewed = null }, title = { Text("插件日志：$id") }, text = {
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            val records = logs.filter { id == "*" || it.pluginId == id }.asReversed()
            if (records.isEmpty()) item { Text("暂无日志") }
            items(records) { log -> Text("${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.CHINA).format(java.util.Date(log.time))} [${log.pluginId}/${log.level}] ${log.message}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp)) }
        }
    }, confirmButton = { TextButton(onClick = { viewed = null }) { Text("关闭") } }) }
    deleting?.let { plugin -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除插件？") }, text = { Text("删除「${plugin.metadata.name}」及其存储。歌单中的来源记录保留，但需重新安装同 id 插件才能播放。") },
        confirmButton = { TextButton(onClick = { vm.action { vm.container.plugins.delete(plugin.metadata.id) }; deleting = null }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }) }
}

@Composable
private fun PluginBlock(vm: AppViewModel, plugin: InstalledPlugin, priority: Int, lyricsPlugins: List<InstalledPlugin>, openDetail: (String) -> Unit, viewLog: (String) -> Unit, delete: (InstalledPlugin) -> Unit) {
    Column {
        SettingsRow(plugin.metadata.name + if (plugin.builtin) " · 内置" else "",
            subtitle = "${plugin.metadata.version} · ${if (plugin.metadata.type == "music") "音乐" else "歌词优先级 ${priority + 1}"} · ${plugin.metadata.id}",
            icon = if (plugin.metadata.type == "music") AppIcons.MusicNote else AppIcons.Lyrics,
            trailing = { Switch(plugin.enabled, { enabled -> vm.action { vm.container.plugins.setEnabled(plugin.metadata.id, enabled) } }) })
        FlowRow(Modifier.padding(start = 56.dp, end = 8.dp, bottom = 4.dp)) {
            TextButton(onClick = { openDetail(plugin.metadata.id) }) { Text("配置 / 登录") }
            TextButton(onClick = { viewLog(plugin.metadata.id) }) { Text("日志") }
            if (!plugin.builtin) TextButton(onClick = { delete(plugin) }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            if (plugin.metadata.type == "lyrics") {
                TextButton(onClick = { vm.action { vm.container.plugins.moveLyrics(plugin.metadata.id, -1) } }, enabled = priority > 0) { Text("上移") }
                TextButton(onClick = { vm.action { vm.container.plugins.moveLyrics(plugin.metadata.id, 1) } }, enabled = priority < lyricsPlugins.lastIndex) { Text("下移") }
            }
            if (plugin.metadata.type == "music" && vm.container.plugins.supports(plugin.metadata.id, "getQualities")) {
                var preferenceDialog by remember { mutableStateOf(false) }
                val preferred by vm.container.plugins.preferredQualities.collectAsStateWithLifecycle()
                val known by vm.container.plugins.knownQualities.collectAsStateWithLifecycle()
                val quality = preferred[plugin.metadata.id]?.takeUnless { it == "highest" }
                val label = known[plugin.metadata.id]?.find { it.id == quality }?.label ?: quality ?: "最高可用"
                TextButton(onClick = { preferenceDialog = true }) { Text("默认音质：$label") }
                if (preferenceDialog) QualityDialog(vm, null, plugin.metadata.id, preferenceOnly = true) { preferenceDialog = false }
            }
        }
    }
}

@Composable
private fun LyricsCacheRow(vm: AppViewModel) {
    val repo = vm.container.lyrics
    var size by remember { mutableStateOf<Long?>(null) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { size = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repo.cacheSize() } }
    SettingsRow("清除歌词缓存", subtitle = "已下载的歌词与「未找到」记录，约 " + (size?.let { android.text.format.Formatter.formatShortFileSize(LocalContext.current, it) } ?: "…") + "；手动指定的选择会保留",
        icon = AppIcons.DeleteOutline, onClick = { confirm = true })
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("清除歌词缓存？") },
        text = { Text("下次播放时会重新在线查找歌词。手动指定的歌词选择会保留，并在需要时重新下载。") },
        confirmButton = { TextButton(onClick = { confirm = false; vm.action {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repo.clearCache() }
            size = 0; vm.message.value = "歌词缓存已清除"
        } }) { Text("清除") } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } })
}

private fun treeIntent() = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)

@Composable
fun DownloadFolderPicker(vm: AppViewModel) {
    val context = LocalContext.current
    val pending by vm.downloadFolderRequest.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.data?.let { uri -> vm.action {
            val flags = (result.data?.flags ?: 0) and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            require(flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0) { "未获得写入权限" }
            context.contentResolver.takePersistableUriPermission(uri, flags)
            vm.setDownloadFolder(uri)
        } } else vm.cancelPendingDownloads()
    }
    pending?.let { song -> AlertDialog(onDismissRequest = { vm.cancelPendingDownloads() }, title = { Text("选择下载目录") }, text = { Text("下载「${song.title}」等所选歌曲前请选择可写文件夹。该目录会自动加入音乐库。") },
        confirmButton = { TextButton(onClick = { context.safeLaunch { picker.launch(treeIntent()) } }) { Text("选择文件夹") } }, dismissButton = { TextButton(onClick = { vm.cancelPendingDownloads() }) { Text("取消") } }) }
}
