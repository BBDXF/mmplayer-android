@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.mmplayer.android.player

import android.net.Uri
import androidx.media3.datasource.*
import com.mmplayer.android.plugins.MediaSourceResult

/** Retries only a primary media URL's HTTP 403/404, retaining Range and item-scoped headers. */
class BackupDataSource(private val factory: DataSource.Factory, private val source: MediaSourceResult) : DataSource {
    private var delegate = factory.createDataSource()
    private val listeners = mutableListOf<TransferListener>()
    override fun addTransferListener(transferListener: TransferListener) { listeners += transferListener; delegate.addTransferListener(transferListener) }
    override fun open(dataSpec: DataSpec): Long {
        val candidates = if (dataSpec.uri.toString() == source.url) (listOf(source.url) + source.backupUrls).distinct() else listOf(dataSpec.uri.toString())
        for ((index, url) in candidates.withIndex()) {
            try { return delegate.open(dataSpec.withUri(Uri.parse(url))) }
            catch (error: HttpDataSource.InvalidResponseCodeException) {
                runCatching { delegate.close() }
                if (error.responseCode !in listOf(403, 404) || index == candidates.lastIndex) throw error
                delegate = factory.createDataSource()
                listeners.forEach(delegate::addTransferListener)
            }
        }
        error("没有备用媒体地址")
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = delegate.read(buffer, offset, length)
    override fun getUri(): Uri? = delegate.uri
    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders
    override fun close() = delegate.close()
}
