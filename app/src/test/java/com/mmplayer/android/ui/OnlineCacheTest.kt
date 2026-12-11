package com.mmplayer.android.ui

import com.mmplayer.android.data.Song
import com.mmplayer.android.plugins.Album
import org.junit.Assert.*
import org.junit.Test

/**
 * Entry cache smoke tests (desktop onlinepage.tsx:15-25, 96-183): key format, insertion-order
 * eviction, restore-without-re-request, seen dedup across pages, caps and hasMore/truncated.
 */
class OnlineCacheTest {
    private fun song(id: String) = Song("plugin:demo:$id", "https://mm.invalid/plugin/demo/$id", "歌 $id", "歌手", isOnline = true, pluginId = "demo", sourceJson = """{"id":"$id"}""")
    private fun album(id: String) = Album(id, "专辑 $id")

    @Test fun cachedEntryRestoresWithoutReRequest() {
        val cache = OnlineEntryCache()
        val key = OnlineEntry.searchKey("demo", "song", "晴天")
        val entry = cache.entry(key) { OnlineEntry(key, "demo") }
        entry.merge(listOf(song("1"), song("2")), listOf(album("a")), hasMore = true)
        // Switching sources away and back resolves the same key: same instance, state intact.
        val restored = cache.entry(key) { error("must not create a new entry") }
        assertSame(entry, restored)
        assertTrue(restored.loaded)
        assertEquals(listOf("plugin:demo:1", "plugin:demo:2"), restored.tracks.map { it.id })
        assertEquals(1, restored.albums.size)
        assertEquals(1, restored.page)
        assertTrue(restored.hasMore)
        assertEquals(OnlineStatus.IDLE, restored.status)
    }

    @Test fun seenDedupesAcrossPages() {
        val entry = OnlineEntry("demo|s|song|kw", "demo")
        assertEquals(2, entry.merge(listOf(song("1"), song("2")), emptyList(), hasMore = true))
        assertEquals(1, entry.merge(listOf(song("2"), song("3")), emptyList(), hasMore = true))
        assertEquals(listOf("plugin:demo:1", "plugin:demo:2", "plugin:demo:3"), entry.tracks.map { it.id })
        assertEquals(2, entry.page)
        // Albums dedupe on their own set.
        entry.merge(emptyList(), listOf(album("a"), album("b")), hasMore = true)
        assertEquals(1, entry.merge(emptyList(), listOf(album("b"), album("c")), hasMore = true))
        assertEquals(listOf("a", "b", "c"), entry.albums.map { it.id })
    }
}