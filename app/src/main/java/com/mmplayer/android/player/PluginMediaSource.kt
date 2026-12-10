@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.mmplayer.android.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.*
import androidx.media3.exoplayer.upstream.Allocator
import com.mmplayer.android.plugins.PluginManager
import kotlinx.coroutines.*
import kotlinx.coroutines.android.asCoroutineDispatcher
import java.io.IOException

class PluginMediaSourceFactory(private val context: Context, private val plugins: PluginManager,
    private val base: MediaSource.Factory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, OkHttpDataSource.Factory(plugins.httpClient))),
) : MediaSource.Factory by base {
    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        if (mediaItem.toSong().pluginId != null) DeferredPluginSource(mediaItem, context, plugins) else base.createMediaSource(mediaItem)
}

/** Resolve on the playback thread's prepare boundary, not when a queue/playlist is saved. */
private class DeferredPluginSource(private val item: MediaItem, private val context: Context, private val plugins: PluginManager) : CompositeMediaSource<Unit>() {
    private var scope: CoroutineScope? = null
    private var source: MediaSource? = null
    @Volatile private var failure: IOException? = null
    override fun getMediaItem(): MediaItem = item
    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        super.prepareSourceInternal(mediaTransferListener)
        failure = null
        val dispatcher = Handler(Looper.myLooper()!!).asCoroutineDispatcher()
        scope = CoroutineScope(SupervisorJob() + dispatcher).also { currentScope ->
            currentScope.launch {
                try {
                    val resolved = withContext(Dispatchers.IO) { plugins.resolve(item.toSong()) }
                    ensureActive()
                    val http = OkHttpDataSource.Factory(plugins.scopedClient(item.toSong().pluginId)).setDefaultRequestProperties(resolved.headers)
                    val dataSource = DefaultDataSource.Factory(context, DataSource.Factory { BackupDataSource(http, resolved) })
                    // A per-item factory keeps Referer/Authorization on its HLS segments, never on other songs.
                    val extras = android.os.Bundle(item.mediaMetadata.extras ?: android.os.Bundle.EMPTY).apply {
                        putString("qualityIdActual", resolved.quality?.id)
                        putString("qualityLabel", resolved.quality?.label)
                        putBoolean("preview", resolved.preview)
                    }
                    val metadata = item.mediaMetadata.buildUpon().setExtras(extras).build()
                    val child = DefaultMediaSourceFactory(dataSource).createMediaSource(item.buildUpon().setUri(resolved.url).setMimeType(resolved.mime).setMediaMetadata(metadata).build())
                    source = child
                    prepareChildSource(Unit, child)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { failure = IOException(e.localizedMessage ?: "媒体解析失败", e) }
            }
        }
    }
    override fun onChildSourceInfoRefreshed(id: Unit, mediaSource: MediaSource, timeline: Timeline) { refreshSourceInfo(timeline) }
    override fun maybeThrowSourceInfoRefreshError() { failure?.let { throw it }; super.maybeThrowSourceInfoRefreshError() }
    override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod = checkNotNull(source).createPeriod(id, allocator, startPositionUs)
    override fun releasePeriod(mediaPeriod: MediaPeriod) { source?.releasePeriod(mediaPeriod) }
    override fun releaseSourceInternal() {
        scope?.cancel(); scope = null
        super.releaseSourceInternal(); source = null; failure = null
    }
}
