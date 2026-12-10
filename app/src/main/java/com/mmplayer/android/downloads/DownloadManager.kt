package com.mmplayer.android.downloads

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.*
import com.mmplayer.android.data.Song
import com.mmplayer.android.library.LibraryScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class DownloadManager(private val context: Context, private val scanner: LibraryScanner) {
    private val prefs = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)
    private val _folder = MutableStateFlow(prefs.getString("folder", null))
    val folderState = _folder.asStateFlow()
    val work = WorkManager.getInstance(context)
    val infos = work.getWorkInfosByTagFlow("music-download")
    val folder: String? get() = _folder.value
    fun clearFolderIfMatches(uri: String) {
        if (folder == uri) { prefs.edit().remove("folder").apply(); _folder.value = null }
    }
    suspend fun setFolder(uri: Uri) = withContext(Dispatchers.IO) {
        val root = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
        val writable = context.contentResolver.query(root, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)?.use {
            it.moveToFirst() && it.getInt(0) and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE != 0
        } ?: false
        require(writable) { "该文件夹不支持创建文件，请选择可写目录" }
        scanner.addFolder(uri)
        check(prefs.edit().putString("folder", uri.toString()).commit()) { "无法保存下载目录" }
        _folder.value = uri.toString()
    }
    fun enqueue(song: Song) {
        val tree = folder ?: error("请先选择下载目录")
        val request = OneTimeWorkRequestBuilder<MusicDownloadWorker>()
            .setInputData(workDataOf("songId" to song.id, "treeUri" to tree))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag("music-download").build()
        work.enqueueUniqueWork("download:${song.id}", ExistingWorkPolicy.KEEP, request)
    }
}
