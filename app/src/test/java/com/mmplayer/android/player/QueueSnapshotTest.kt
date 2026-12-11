package com.mmplayer.android.player

import com.mmplayer.android.data.Song
import org.junit.Assert.*
import org.junit.Test

class QueueSnapshotTest {
    private val local = Song("local", "content://provider/file", "本地", "歌手", folderUri = "content://provider/tree", lastModified = 123)
    private val online = Song("plugin:demo:1", "https://mm.invalid/plugin/demo/1", "在线", "歌手", isOnline = true, pluginId = "demo", sourceJson = """{"id":"1","extra":{"key":"value"}}""")
    @Test fun roundTripsFullQueueAndModes() {
        val queue = QueueSnapshot(listOf(local, online), 1, 12345, true, listOf(1, 0), 2)
        assertEquals(queue, QueueSnapshot.decode(queue.encode()))
        assertEquals(online.sourceJson, QueueSnapshot.decode(queue.encode()).songs[1].sourceJson)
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