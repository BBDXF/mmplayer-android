package com.mmplayer.android.player

import com.mmplayer.android.data.Song
import org.junit.Assert.*
import org.junit.Test

class QueueSnapshotTest {
    @Test fun liveQueueKeepsItemAndModesButNeverRestoresElapsedPosition() {
        val station = local.copy(id = "radio", isOnline = true, pluginId = "builtin.radio.cn", sourceJson = """{"id":"qt:339","title":"电台","live":true,"extra":{"source":"qt","stationId":"339"}}""")
        val snapshot = QueueSnapshot(listOf(station, online), 0, 123456, true, listOf(1, 0), 2)
        val restored = QueueSnapshot.decode(snapshot.encode())
        assertEquals(0L, restored.positionMs)
        assertEquals(station, restored.songs.first())
        assertEquals(listOf(1, 0), restored.shuffleOrder)
        assertEquals(2, restored.repeat)
    }
    private val local = Song("local", "content://provider/file", "本地", "歌手", folderUri = "content://provider/tree", lastModified = 123)
    private val online = Song("plugin:demo:1", "https://andy.invalid/plugin/demo/1", "在线", "歌手", isOnline = true, pluginId = "demo", sourceJson = """{"id":"1","extra":{"key":"value"}}""")
    @Test fun roundTripsFullQueueAndModes() {
        val queue = QueueSnapshot(listOf(local, online), 1, 12345, true, listOf(1, 0), 2)
        assertEquals(queue, QueueSnapshot.decode(queue.encode()))
        assertEquals(online.sourceJson, QueueSnapshot.decode(queue.encode()).songs[1].sourceJson)
    }
    @Test fun skipsMissingLocalsAndRemapsShuffle() {
        val last = local.copy(id = "last")
        val queue = QueueSnapshot(listOf(local, online, last), 1, 1000, true, listOf(2, 0, 1), 1)
        val result = queue.retain { it.id != "local" }
        assertEquals(listOf(online, last), result.songs)
        assertEquals(0, result.index)
        assertEquals(1000L, result.positionMs)
        assertEquals(listOf(1, 0), result.shuffleOrder)
    }
    @Test fun resetsPositionWhenCurrentDisappearsAndNormalizesOrder() {
        val queue = QueueSnapshot(listOf(local, online), 0, 1000, true, listOf(1, 1, 99), 99)
        assertEquals(0L, queue.retain { it.isOnline }.positionMs)
        val normalized = queue.retain { true }
        assertEquals(listOf(1, 0), normalized.shuffleOrder)
        assertEquals(2, normalized.repeat)
        assertEquals(emptyList<Song>(), queue.retain { false }.songs)
        assertEquals(0, queue.retain { false }.index)
    }
}
