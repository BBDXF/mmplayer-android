package com.mmplayer.android.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.mmplayer.android.AndyApplication
import com.mmplayer.android.MainActivity
import com.mmplayer.android.R
import kotlinx.coroutines.*
import okhttp3.Request
import java.util.UUID

class MusicDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val container get() = (applicationContext as AndyApplication).container
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        var created: Uri? = null
        var call: okhttp3.Call? = null
        var completed = false
        try {
            val song = container.dao.song(inputData.getString("songId") ?: error("下载缺少歌曲")) ?: error("歌曲已被移除")
            require(!com.mmplayer.android.plugins.PluginJson.isLive(song)) { "直播电台不支持下载" }
            setForeground(notification(song.title, 0))
            val resolved = container.plugins.resolve(song, container.plugins.preferredQuality(song.pluginId.orEmpty()) ?: "highest")
            val downloadTitle = song.title + if (resolved.preview) "（试听片段）" else ""
            var response: okhttp3.Response? = null
            val candidates = (listOf(resolved.url) + resolved.backupUrls).distinct()
            for ((index, url) in candidates.withIndex()) {
                val request = Request.Builder().url(url)
                resolved.headers.forEach { (key, value) -> request.header(key, value) }
                call = container.plugins.scopedClient(song.pluginId).newCall(request.build())
                val candidate = call.execute()
                if (candidate.code in listOf(403, 404) && index < candidates.lastIndex) { candidate.close(); continue }
                response = candidate; break
            }
            checkNotNull(response).use { response ->
                require(response.isSuccessful) { "下载 HTTP ${response.code}" }
                val body = response.body ?: error("下载无响应正文")
                val mime = resolved.mime ?: body.contentType()?.toString()?.substringBefore(';') ?: "application/octet-stream"
                require(!response.request.url.encodedPath.endsWith(".m3u8", true) && !response.request.url.encodedPath.endsWith(".m3u", true) && !mime.contains("mpegurl", true)) { "HLS 清单/直播暂不支持离线下载，请选择音频文件" }
                require(!mime.startsWith("text/", true) && !mime.contains("json", true) && !mime.contains("html", true)) { "响应不是音频文件（$mime）" }
                val buffered = body.source()
                buffered.request(16)
                val prefix = buffered.buffer.clone().readUtf8(minOf(16L, buffered.buffer.size)).removePrefix("\uFEFF")
                require(!prefix.startsWith("#EXTM3U")) { "不支持把播放清单作为音频下载" }
                val treeString = inputData.getString("treeUri") ?: error("下载缺少目录")
                val tree = Uri.parse(treeString)
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                val ext = FileNames.extension(mime, response.request.url.toString())
                val fileName = FileNames.name(song.artist, downloadTitle, ext)
                created = DocumentsContract.createDocument(applicationContext.contentResolver, parent, mime, fileName) ?: error("无法创建文件；请重新授权下载目录")
                val destination = checkNotNull(created)
                val total = body.contentLength()
                var copied = 0L
                var last = 0L
                body.byteStream().use { input ->
                    applicationContext.contentResolver.openOutputStream(destination, "w")?.use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            if (isStopped) throw CancellationException("下载已取消")
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count); copied += count
                            if (System.currentTimeMillis() - last >= 1000) {
                                val percent = if (total > 0) (copied * 100 / total).toInt().coerceIn(0, 100) else -1
                                setProgress(workDataOf("percent" to percent, "bytes" to copied, "title" to song.title))
                                setForeground(notification(song.title, percent)); last = System.currentTimeMillis()
                            }
                        }
                    } ?: error("无法写入下载目录")
                }
                require(copied > 0 && (total <= 0 || copied == total)) { "下载文件不完整" }
                var actualName = fileName; var modified = System.currentTimeMillis()
                applicationContext.contentResolver.query(destination, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use {
                    if (it.moveToFirst()) { actualName = it.getString(0); modified = it.getLong(1) }
                }
                container.scanner.addFolder(tree)
                container.dao.upsert(listOf(song.copy(id = UUID.nameUUIDFromBytes(destination.toString().toByteArray()).toString(), uri = destination.toString(),
                    title = downloadTitle, durationMs = if (resolved.preview) 0 else song.durationMs,
                    folderUri = treeString, relativeDir = "", fileName = actualName, lastModified = modified, isOnline = false, pluginId = null, sourceJson = null)))
                completed = true
                setProgress(workDataOf("percent" to 100, "title" to song.title))
                Result.success(workDataOf("title" to song.title, "uri" to destination.toString()))
            }
        } catch (e: CancellationException) { call?.cancel(); throw e }
        catch (e: Exception) { Result.failure(workDataOf("error" to (e.localizedMessage ?: "下载失败").take(1000))) }
        finally { if (!completed) created?.let { runCatching { DocumentsContract.deleteDocument(applicationContext.contentResolver, it) } } }
    }

    private fun notification(title: String, percent: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel("downloads", "音乐下载", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(applicationContext, 1, Intent(applicationContext, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(applicationContext, "downloads").setSmallIcon(R.drawable.ic_music)
            .setContentTitle("正在下载：$title").setContentText(if (percent >= 0) "$percent%" else "已连接，正在下载")
            .setProgress(100, percent.coerceAtLeast(0), percent < 0).setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(open).addAction(0, "取消", WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)).build()
        return ForegroundInfo(id.hashCode(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }
}
