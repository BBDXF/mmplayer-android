package com.mmplayer.android.library

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import com.mmplayer.android.data.MusicDao
import com.mmplayer.android.data.MusicFolder
import com.mmplayer.android.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

data class ScanProgress(val running: Boolean = false, val visited: Int = 0, val updated: Int = 0, val message: String = "")

class LibraryScanner(private val context: Context, private val dao: MusicDao) {
    private val mutex = Mutex()
    private val _progress = MutableStateFlow(ScanProgress())
    val progress = _progress.asStateFlow()
    private val extensions = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "ape", "eac3")

    suspend fun addFolder(uri: Uri) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val doc = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
            val name = context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: "音乐文件夹"
            dao.addFolder(MusicFolder(uri.toString(), name))
        }
    }

    suspend fun removeFolder(uri: String) = mutex.withLock { dao.removeFolder(uri) }

    suspend fun scan() = mutex.withLock {
        withContext(Dispatchers.IO) {
            _progress.value = ScanProgress(running = true, message = "准备扫描")
            val errors = mutableListOf<String>()
            try {
                for (folder in dao.folderSnapshot()) {
                    currentCoroutineContext().ensureActive()
                    try { scanRoot(folder) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { errors += "${folder.name}: ${e.localizedMessage}" }
                }
            } finally {
                _progress.value = _progress.value.copy(running = false, message = if (errors.isEmpty()) "扫描完成" else errors.joinToString("\n"))
            }
        }
    }

    private suspend fun scanRoot(folder: MusicFolder) {
        val tree = Uri.parse(folder.uri)
        val old = dao.songsInRoot(folder.uri).associateBy { it.uri }
        val seen = mutableSetOf<String>()
        val changed = mutableListOf<Song>()
        val pending = ArrayDeque<Pair<String, String>>()
        val visitedDirs = mutableSetOf<String>()
        pending.add(DocumentsContract.getTreeDocumentId(tree) to "")
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (dirId, relative) = pending.removeFirst()
            if (!visitedDirs.add(dirId)) continue
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
            val cursor = context.contentResolver.query(children, projection, null, null, null)
                ?: error("无法读取文件夹；请重新授权")
            cursor.use { c ->
                while (c.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val id = c.getString(0)
                    val name = c.getString(1) ?: continue
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.add(id to if (relative.isEmpty()) name else "$relative/$name")
                        continue
                    }
                    if (name.substringAfterLast('.', "").lowercase() !in extensions) continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    val key = uri.toString()
                    val modified = c.getLong(3)
                    seen += key
                    _progress.value = _progress.value.copy(visited = _progress.value.visited + 1, message = "${folder.name}/$name")
                    val existing = old[key]
                    // A zero timestamp means the provider cannot establish that the file is unchanged.
                    if (existing != null && modified != 0L && existing.lastModified == modified && existing.relativeDir == relative && existing.fileName == name) continue
                    changed += readSong(uri, name, folder.uri, relative, modified, existing?.id)
                    _progress.value = _progress.value.copy(updated = _progress.value.updated + 1)
                }
            }
        }
        // Only reconcile after a successful complete traversal: provider failures never erase a library.
        dao.reconcile(changed, old.values.filter { it.uri !in seen }.map { it.id })
    }

    private fun readSong(uri: Uri, name: String, root: String, relative: String, modified: Long, oldId: String?): Song {
        val fallback = TagTools.filenameTags(name)
        var title = fallback.second
        var artist = fallback.first
        var album = ""
        var duration = 0L
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            fun tag(key: Int) = retriever.extractMetadata(key)?.let(TagTools::repairMojibake)?.trim()?.takeIf(String::isNotEmpty)
            title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: title
            artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: artist
            album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: ""
            duration = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        } catch (_: Exception) {
            // Unsupported codecs still appear and can be attempted by the player.
        } finally { retriever.release() }
        return Song(oldId ?: UUID.nameUUIDFromBytes(uri.toString().toByteArray()).toString(), uri.toString(), title, artist, album, duration, root, relative, name, modified)
    }
}
