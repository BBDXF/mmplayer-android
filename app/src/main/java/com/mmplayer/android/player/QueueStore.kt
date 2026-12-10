package com.mmplayer.android.player

import android.content.Context
import android.net.Uri
import android.util.Log
import com.mmplayer.android.data.PlaybackState
import com.mmplayer.android.data.PlaybackStateDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class QueueStore(private val context: Context, private val dao: PlaybackStateDao) {
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "播放队列存储").apply { isDaemon = true } }
    fun load(): QueueSnapshot? = runBlocking(Dispatchers.IO) {
        runCatching { dao.load()?.let { QueueSnapshot.decode(it.json).retain(::available) } }.onFailure { Log.e("QueueStore", "恢复队列失败", it) }.getOrNull()
    }
    private fun available(song: com.mmplayer.android.data.Song): Boolean {
        if (song.isOnline) return true
        return runCatching { context.contentResolver.openFileDescriptor(Uri.parse(song.uri), "r")?.use { true } ?: false }.getOrDefault(false)
    }
    fun save(snapshot: QueueSnapshot, wait: Boolean = false) {
        val json = snapshot.encode()
        val future = writer.submit { runCatching { dao.save(PlaybackState(json = json)) }.onFailure { Log.e("QueueStore", "保存队列失败", it) } }
        // Lifecycle methods must not abandon the last snapshot by cancelling a coroutine scope.
        if (wait) runCatching { future.get(2, TimeUnit.SECONDS) }.onFailure { Log.w("QueueStore", "等待队列写入超时", it) }
    }
}
