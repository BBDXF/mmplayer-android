package com.mmplayer.android.player

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mmplayer.android.data.Song
import com.mmplayer.android.plugins.PluginJson

fun Song.toMediaItem(): MediaItem {
    val extras = Bundle().apply { putString("songJson", PluginJson.songJson(this@toMediaItem)) }
    val metadata = MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).setExtras(extras)
    PluginJson.artwork(this)?.let { metadata.setArtworkUri(android.net.Uri.parse(it)) }
    return MediaItem.Builder().setMediaId(id).setUri(uri).setMediaMetadata(metadata.build()).build()
}

fun MediaItem.toSong(): Song {
    mediaMetadata.extras?.getString("songJson")?.let { return PluginJson.decodeSong(it) }
    val m = mediaMetadata
    val e = m.extras ?: Bundle.EMPTY
    return Song(mediaId, e.getString("uri") ?: localConfiguration?.uri?.toString().orEmpty(), m.title?.toString().orEmpty(),
        m.artist?.toString() ?: "未知歌手", m.albumTitle?.toString().orEmpty(), e.getLong("duration"),
        e.getString("folder").orEmpty(), e.getString("dir").orEmpty(), e.getString("file").orEmpty(),
        isOnline = e.getBoolean("online"), pluginId = e.getString("plugin"), sourceJson = e.getString("source"))
}
