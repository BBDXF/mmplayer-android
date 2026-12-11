package com.mmplayer.android.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.util.Collections

/**
 * Embedded cover art for the transport UI (lock screen, notification) — Android flavor of the
 * desktop covers.ts embedded-first policy: MediaMetadataRetriever.embeddedPicture per song id,
 * downsampled to [MAX_SIDE], small access-order LRU. Callers load off the main thread.
 * Folder-image fallback (P2-D cover lane) layers on top of this.
 */
object SongCoverCache {
    private const val MAX_ENTRIES = 8
    const val MAX_SIDE = 512

    private val cache: MutableMap<String, Bitmap> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>): Boolean = size > MAX_ENTRIES
        },
    )

    fun get(songId: String): Bitmap? = cache[songId]

    /** Embedded art for [uri] (cached after the first decode); null when the song has none. */
    fun loadEmbedded(context: Context, songId: String, uri: String, maxSide: Int = MAX_SIDE): Bitmap? {
        cache[songId]?.let { return it }
        val bytes = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(uri))
                retriever.embeddedPicture
            } finally {
                retriever.release()
            }
        }.getOrNull() ?: return null
        val bitmap = decodeDownsampled(bytes, maxSide) ?: return null
        cache[songId] = bitmap
        return bitmap
    }

    /** Shared downsampled decode (power-of-two sampling to [maxSide]); used by embedded art and [CoverFinder]. */
    fun decodeDownsampled(bytes: ByteArray, maxSide: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}