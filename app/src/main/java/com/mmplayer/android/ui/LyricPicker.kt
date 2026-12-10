@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.mmplayer.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mmplayer.android.data.Song
import com.mmplayer.android.lyrics.LyricMatcher
import com.mmplayer.android.lyrics.ManualLyricSearch
import com.mmplayer.android.lyrics.ScoredCandidate
import kotlinx.coroutines.launch

/**
 * Manual lyric search: one keyword across every lyrics source, all candidates listed with their match score.
 * Picking one binds it to this song (overrides local .lrc and automatic matching).
 */
@Composable
fun LyricPickerSheet(vm: AppViewModel, song: Song, dismiss: () -> Unit, bound: () -> Unit) {
    val repo = vm.container.lyrics
    val scope = rememberCoroutineScope()
    val current = remember(song.id) { repo.binding(song) }
    var keyword by remember(song.id) { mutableStateOf(repo.defaultKeyword(song)) }
    var result by remember(song.id) { mutableStateOf<ManualLyricSearch?>(null) }
    var searching by remember { mutableStateOf(false) }
    var applying by remember { mutableStateOf<ScoredCandidate?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun search() {
        if (keyword.isBlank() || searching) return
        searching = true; error = null
        scope.launch {
            try { result = repo.searchManual(song, keyword) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { error = e.localizedMessage ?: "搜索失败" }
            finally { searching = false }
        }
    }
    LaunchedEffect(song.id) { search() }
    ModalBottomSheet(onDismissRequest = { if (applying == null) dismiss() }, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("搜索歌词", style = MaterialTheme.typography.titleLarge)
            Text("${song.title} · ${song.artist}" + if (song.durationMs > 0) " · ${clock(song.durationMs)}" else "", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(keyword, { keyword = it }, singleLine = true, label = { Text("关键词") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }),
                    modifier = Modifier.tvTextField().weight(1f))
                TextButton(onClick = ::search, enabled = keyword.isNotBlank() && !searching) { Text("搜索") }
            }
            Text("点选一首即可使用它的歌词，并记住这首歌的选择。灰色项与当前歌曲的歌名、歌手或时长差异较大。",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            if (searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
            (error ?: result?.errors?.takeIf { it.isNotEmpty() }?.joinToString("\n", prefix = "部分来源失败：\n"))?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 6.dp))
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 520.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            val candidates = result?.candidates.orEmpty()
            if (!searching && result != null && candidates.isEmpty()) item { EmptyHint("没有找到候选，可修改关键词后重试（如只保留歌名）") }
            items(candidates, key = { it.candidate.pluginId + "\u0000" + it.candidate.id }) { scored ->
                val c = scored.candidate
                val good = scored.score >= LyricMatcher.THRESHOLD
                val isCurrent = current?.pluginId == c.pluginId && current.id == c.id
                Row(Modifier.tvFocus(RoundedCornerShape(12.dp), 1.02f).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = applying == null) {
                        applying = scored; error = null
                        scope.launch {
                            try { repo.bind(song, c); bound(); dismiss() }
                            catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (e: Exception) { error = e.localizedMessage ?: "获取歌词失败" }
                            finally { applying = null }
                        }
                    }
                    .alpha(if (good) 1f else 0.55f).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.title.ifBlank { "（无标题）" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(c.artist.ifBlank { null }, c.album.ifBlank { null }, c.durationMs.takeIf { it > 0 }?.let(::clock), vm.container.plugins.pluginName(c.pluginId)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    when {
                        applying == scored -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        isCurrent -> Badge("当前")
                        scored.score < 0 -> Text("时长不符", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> Text("${(scored.score.coerceIn(0.0, 1.0) * 100).toInt()}%", style = MaterialTheme.typography.labelMedium,
                            color = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun clock(ms: Long) = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)
