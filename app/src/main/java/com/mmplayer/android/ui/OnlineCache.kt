package com.mmplayer.android.ui

import com.mmplayer.android.data.Song
import com.mmplayer.android.plugins.Album
import kotlinx.coroutines.Job

enum class OnlineStatus { IDLE, LOADING, ERROR }

/**
 * One cached online list — a search, a recommendation category, or an album/playlist detail —
 * the Android trim of the desktop `Entry` (app/onlinepage.tsx:15-25): no panes, one list per
 * screen. `seen` sets dedupe across pages, caps stop runaway lists, and the entry survives a
 * source switch so returning to a key restores it without re-requesting.
 */
class OnlineEntry(
    val key: String,
    val pluginId: String,
    val stype: String = "song",
    val songCap: Int = CAP,
    val albumCap: Int = CAP_ALBUM,
) {
    /** Pages fetched so far; the next request asks for page + 1. */
    var page = 0
    var hasMore = true
    var status = OnlineStatus.IDLE
    var error = ""
    /** True once at least one page has landed (desktop `loaded`). */
    var loaded = false
    val tracks = mutableListOf<Song>()
    val albums = mutableListOf<Album>()
    /** Latest album info for album-detail entries (desktop `e.album`). */
    var album: Album? = null
    private val seenSongs = linkedSetOf<String>()
    private val seenAlbums = linkedSetOf<String>()
    /** Set when a page was dropped because a list hit its cap (desktop `truncated`). */
    var truncated = false
    /** In-flight load job (desktop `pending`); null when idle. */
    var pending: Job? = null

    fun count() = tracks.size + albums.size

    /**
     * Folds one fetched page into the entry and returns how many items were added.
     * Desktop onlinepage.tsx:153-175: skip seen ids, stop at the caps, then
     * `hasMore = r.hasMore && added > 0 && under cap`.
     */
    fun merge(songs: List<Song>, newAlbums: List<Album>, hasMore: Boolean): Int {
        var added = 0
        for (song in songs) {
            if (tracks.size >= songCap || !seenSongs.add(song.id)) continue
            tracks.add(song); added++
        }
        for (item in newAlbums) {
            if (albums.size >= albumCap || !seenAlbums.add(item.id)) continue
            albums.add(item); added++
        }
        page++
        loaded = true
        val more = hasMore && added > 0
        truncated = more && (tracks.size >= songCap || albums.size >= albumCap)
        this.hasMore = more && tracks.size < songCap && albums.size < albumCap
        return added
    }

    /** Full refresh: forget pages, lists, seen ids and truncation. */
    fun reset() {
        page = 0; hasMore = true; status = OnlineStatus.IDLE; error = ""; loaded = false
        tracks.clear(); albums.clear(); album = null
        seenSongs.clear(); seenAlbums.clear()
        truncated = false
    }

    companion object {
        /** Desktop app/onlinepage.tsx:15 — songs cap at 1000, albums at 2000. */
        const val CAP = 1000
        const val CAP_ALBUM = 2000
        const val MAX_ENTRIES = 24
        /** `<pid>|s|<stype>|<keyword>` (desktop :106). */
        fun searchKey(pluginId: String, stype: String, keyword: String) = "$pluginId|s|$stype|$keyword"
        /** `<pid>|c|<leafId>`; empty leaf = plugin without recommend categories (desktop :110-111). */
        fun categoryKey(pluginId: String, leaf: String) = "$pluginId|c|$leaf"
        /** `d|<pid>|<albumId>|<depth>` (desktop :195); Android keeps depth 0 — one album screen per nav entry. */
        fun albumKey(pluginId: String, albumId: String, depth: Int = 0) = "d|$pluginId|$albumId|$depth"
    }
}

/**
 * Insertion-ordered cache of [OnlineEntry]s, capped at [maxEntries] (desktop `entries` map:
 * evict the oldest inserted key when full, onlinepage.tsx:115).
 */
class OnlineEntryCache(val maxEntries: Int = OnlineEntry.MAX_ENTRIES) {
    private val entries = LinkedHashMap<String, OnlineEntry>()
    fun get(key: String): OnlineEntry? = entries[key]
    /** The entry for [key], created via [create] on first use. */
    fun entry(key: String, create: () -> OnlineEntry): OnlineEntry {
        entries[key]?.let { return it }
        if (entries.size >= maxEntries) entries.remove(entries.keys.first())
        return create().also { entries[key] = it }
    }
    val size: Int get() = entries.size
    fun remove(key: String) { entries.remove(key) }
    fun clear() { entries.clear() }
}