package com.mmplayer.android.player

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import com.mmplayer.android.data.Song
import java.util.Collections

/**
 * Folder-image fallback for local songs without embedded art — Android flavor of the desktop
 * covers.ts policy: when a track has no embedded picture, look for a cover/folder/front/album
 * image (any of jpg/jpeg/png, case-insensitive) sitting next to it and decode it through
 * [SongCoverCache.decodeDownsampled]. Results are cached per directory, negatives included, so a
 * folder without art is only listed once. Callers load off the main thread.
 */
object CoverFinder {
    /** Candidate stems, in preference order (desktop covers.ts FOLDER_COVERS, deduped case-insensitively). */
    val FOLDER_COVERS = listOf("cover", "folder", "front", "album")
    val IMAGE_EXTS = setOf("jpg", "jpeg", "png")

    private const val MAX_ENTRIES = 16

    // key = folderUri + relativeDir; value null = known "no folder art here".
    private val dirCache: MutableMap<String, Bitmap?> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Bitmap?>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap?>): Boolean = size > MAX_ENTRIES
        },
    )

    /** Pure name match: stem in [FOLDER_COVERS] and extension in [IMAGE_EXTS], both case-insensitive. */
    fun isFolderCover(fileName: String): Boolean {
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0 || dot == fileName.length - 1) return false
        val stem = fileName.substring(0, dot)
        val ext = fileName.substring(dot + 1)
        return FOLDER_COVERS.any { it.equals(stem, ignoreCase = true) } && ext.lowercase() in IMAGE_EXTS
    }

    /** Folder image for [song]'s own directory; null when online, absent, or undecodable. */
    fun folderCover(context: Context, song: Song): Bitmap? {
        if (song.isOnline || song.folderUri.isEmpty()) return null
        val key = song.folderUri + "\u0000" + song.relativeDir
        synchronized(dirCache) { if (dirCache.containsKey(key)) return dirCache[key] }
        val bitmap = runCatching { loadFromFolder(context, song) }.getOrNull()
        synchronized(dirCache) { dirCache[key] = bitmap }
        return bitmap
    }

    private fun loadFromFolder(context: Context, song: Song): Bitmap? {
        val tree = Uri.parse(song.folderUri)
        // Resolve provider document IDs, not inferred file paths (works with opaque document IDs).
        var dirId = DocumentsContract.getTreeDocumentId(tree)
        for (part in song.relativeDir.split('/').filter { it.isNotEmpty() }) {
            dirId = children(context, tree, dirId).firstOrNull { it.second == part }?.first ?: return null
        }
        // Deterministic pick when a directory holds several matches: FOLDER_COVERS order, then name.
        val child = children(context, tree, dirId).filter { isFolderCover(it.second) }
            .minWithOrNull(compareBy({ FOLDER_COVERS.indexOf(it.second.substringBeforeLast('.').lowercase()) }, { it.second.lowercase() }))
            ?: return null
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, child.first)
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        return SongCoverCache.decodeDownsampled(bytes, SongCoverCache.MAX_SIDE)
    }

    private fun children(context: Context, tree: Uri, id: String): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        ), null, null, null)?.use { c -> while (c.moveToNext()) result += c.getString(0) to (c.getString(1) ?: "") }
        return result
    }
}