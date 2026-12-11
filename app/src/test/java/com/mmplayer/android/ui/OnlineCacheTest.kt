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

    @Test fun keyFormatsMatchDesktop() {
        assertEquals("demo|s|playlist|晴天", OnlineEntry.searchKey("demo", "playlist", "晴天"))
        assertEquals("demo|c|leaf-1", OnlineEntry.categoryKey("demo", "leaf-1"))
        assertEquals("demo|c|", OnlineEntry.categoryKey("demo", ""))
        assertEquals("d|demo|al-9|0", OnlineEntry.albumKey("demo", "al-9"))
    }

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

    @Test fun evictsOldestInsertedWhenFull() {
        val cache = OnlineEntryCache(maxEntries = 3)
        assertEquals(OnlineEntry.MAX_ENTRIES, 24)
        val keys = listOf("k1", "k2", "k3", "k4")
        keys.forEach { key -> cache.entry(key) { OnlineEntry(key, "demo") } }
        assertEquals(3, cache.size)
        assertNull(cache.get("k1")) // oldest inserted key evicted
        assertNotNull(cache.get("k2"))
        assertNotNull(cache.get("k4"))
        // Re-creating an evicted key is allowed (it is no longer the current one).
        assertNotNull(cache.entry("k1") { OnlineEntry("k1", "demo") })
        assertEquals(3, cache.size)
        assertNull(cache.get("k2"))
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

    @Test fun capStopsListsAndTruncates() {
        val entry = OnlineEntry("demo|s|song|kw", "demo", songCap = 3, albumCap = 2)
        entry.merge((1..5).map { song("$it") }, listOf(album("a"), album("b"), album("c")), hasMore = true)
        assertEquals(3, entry.tracks.size)
        assertEquals(2, entry.albums.size)
        assertTrue(entry.truncated)
        assertFalse(entry.hasMore) // at cap: no further pages even though the plugin reports more
    }

    @Test fun hasMoreNeedsAddedItems() {
        val entry = OnlineEntry("demo|s|song|kw", "demo")
        entry.merge(listOf(song("1")), emptyList(), hasMore = true)
        assertTrue(entry.hasMore)
        // A page that only repeats seen ids adds nothing → no more pages (desktop :171).
        assertEquals(0, entry.merge(listOf(song("1")), emptyList(), hasMore = true))
        assertFalse(entry.hasMore)
        assertFalse(entry.truncated)
    }

    @Test fun resetForgetsPagesAndSeen() {
        val entry = OnlineEntry("demo|s|song|kw", "demo")
        entry.merge(listOf(song("1")), emptyList(), hasMore = true)
        entry.status = OnlineStatus.ERROR; entry.error = "boom"
        entry.reset()
        assertEquals(0, entry.page)
        assertTrue(entry.tracks.isEmpty())
        assertTrue(entry.hasMore)
        assertFalse(entry.loaded)
        assertEquals(OnlineStatus.IDLE, entry.status)
        assertEquals("", entry.error)
        // Seen ids are gone: the same song can be added again.
        assertEquals(1, entry.merge(listOf(song("1")), emptyList(), hasMore = false))
        assertFalse(entry.hasMore)
    }
}