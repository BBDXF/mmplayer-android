package com.mmplayer.android.player

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mmplayer.android.data.Song
import com.mmplayer.android.plugins.PluginJson
import com.mmplayer.android.ui.Artwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cover resolution shared by list rows, the mini player and the full player: embedded art first
 * ([SongCoverCache]), folder image second ([CoverFinder]); online songs keep their Coil artwork URL.
 * Cached bitmap is [SongCoverCache.MAX_SIDE] px — fine at every draw size the UI uses.
 */
@Composable
fun rememberSongCover(song: Song?): Bitmap? {
    val context = LocalContext.current
    // @Suppress: lint's ProduceStateDoesNotAssignValue is a false positive here — the
    // producer assigns `value` unconditionally on its first statement (same in PlayerScreen).
    @Suppress("ProduceStateDoesNotAssignValue")
    val bitmap by produceState<Bitmap?>(null, song?.uri) {
        value = null
        if (song != null && !song.isOnline) value = withContext(Dispatchers.IO) {
            SongCoverCache.loadEmbedded(context, song.id, song.uri) ?: CoverFinder.folderCover(context, song)
        }
    }
    return bitmap
}

/** Song artwork: local bitmap when we have one, otherwise the online artwork URL via Coil, else the gradient placeholder. */
@Composable
fun SongArt(song: Song, bitmap: Bitmap?, modifier: Modifier, shape: Shape = RoundedCornerShape(12.dp)) {
    if (!song.isOnline && bitmap != null) Image(bitmap.asImageBitmap(), "专辑封面", contentScale = ContentScale.Crop, modifier = modifier.clip(shape))
    else Artwork(if (song.isOnline) PluginJson.artwork(song) else null, "专辑封面", modifier, seed = song.album.ifBlank { song.title }, shape = shape)
}