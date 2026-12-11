package com.mmplayer.android.data

import com.google.gson.JsonParser
import com.mmplayer.android.plugins.HostUtilities
import com.mmplayer.android.plugins.PluginJson
import org.junit.Assert.*
import org.junit.Test

/**
 * Online song ↔ playlist mapping smoke (P2-C audit): the plugin song identity
 * (`plugin:<pid>:<urlEncoded remoteId>` ≙ desktop `online:<pid>:<songId>`), the songs upsert +
 * playlist_songs cross-ref round trip (MusicDao semantics mirrored in memory), and the
 * queue-restore side that keeps pluginId/sourceJson intact. QueueSnapshotTest covers the
 * snapshot codec; this covers the mapping keys the playlist flow depends on.
 */
class PlaylistMappingTest {
    private fun song(pluginId: String, remoteId: String, title: String = "歌 $remoteId") =
        PluginJson.song(pluginId, JsonParser.parseString("""{"id":"$remoteId","title":"$title","artist":"歌手","live":false}""").asJsonObject)

    @Test fun onlineSongIdMatchesDesktopRemoteIdEncoding() {
        val s = song("demo", "s1")
        assertEquals("plugin:demo:${HostUtilities.urlEncodeNoPadding("s1".toByteArray(Charsets.UTF_8))}", s.id)
        assertTrue(s.isOnline)
        assertEquals("demo", s.pluginId)
        // The id suffix decodes back to the plugin's remote song id (desktop `online:<pid>:<songId>`).
        assertEquals("s1", String(java.util.Base64.getUrlDecoder().decode(s.id.substringAfterLast(':')), Charsets.UTF_8))
    }

    @Test fun upsertAndCrossRefRoundTripKeepPluginFields() {
        // In-memory mirror of MusicDao: songs keyed by id (REPLACE upsert), cross refs by (playlistId, songId).
        val songs = mutableMapOf<String, Song>()
        val refs = mutableListOf<PlaylistSongCrossRef>()
        fun upsert(list: List<Song>) { list.forEach { songs[it.id] = it } }
        fun addToPlaylist(playlistId: Long, s: Song, position: Int) {
            if (refs.none { it.playlistId == playlistId && it.songId == s.id }) refs += PlaylistSongCrossRef(playlistId, s.id, position)
        }
        val first = song("demo", "s1")
        upsert(listOf(first))
        // Re-searching the same song upserts in place (same id): the cross ref stays valid.
        upsert(listOf(first.copy(title = "晴天 (Remaster)", sourceJson = """{"id":"s1","title":"晴天 (Remaster)","artist":"歌手","live":false}""")))
        assertEquals("晴天 (Remaster)", songs.getValue(first.id).title)
        addToPlaylist(7, first, 0)
        addToPlaylist(7, songs.getValue(first.id), 1) // duplicate songId ignored (INSERT IGNORE)
        addToPlaylist(8, songs.getValue(first.id), 0) // same song in another playlist
        assertEquals(2, refs.size)
        // The join returns full song rows: plugin fields intact → resolve() can route.
        val joined = refs.filter { it.playlistId == 7L }.sortedBy { it.position }.map { songs.getValue(it.songId) }
        assertEquals(1, joined.size)
        val row = joined.single()
        assertEquals("demo", row.pluginId)
        assertTrue(row.isOnline)
        assertEquals("s1", JsonParser.parseString(row.sourceJson).asJsonObject.get("id").asString)
        // A quality override re-tags sourceJson but not the id: the cross ref still matches.
        val overridden = PluginJson.withQuality(row, "flac")
        assertEquals(row.id, overridden.id)
        upsert(listOf(overridden))
        assertEquals("flac", PluginJson.qualityOverride(songs.getValue(row.id)))
        assertTrue(refs.any { it.songId == songs.getValue(row.id).id })
    }

    @Test fun queueSnapshotRestoreKeepsOnlineMapping() {
        // P0: the queue stores full Song objects; the codec round trip must preserve
        // pluginId/isOnline/sourceJson so restored online songs still resolve via their plugin.
        val s = song("demo", "s1")
        val restored = PluginJson.decodeSong(PluginJson.songJson(s))
        assertEquals(s, restored)
        assertEquals("demo", restored.pluginId)
        assertTrue(restored.isOnline)
        assertEquals(s.sourceJson, restored.sourceJson)
    }
}