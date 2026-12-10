package com.mmplayer.android.player

import com.mmplayer.android.data.Song
import com.google.gson.Gson
import com.mmplayer.android.plugins.PluginJson

data class QueueSnapshot(
    val songs: List<Song> = emptyList(), val index: Int = 0, val positionMs: Long = 0,
    val shuffle: Boolean = false, val shuffleOrder: List<Int> = emptyList(), val repeat: Int = 0,
) {
    fun retain(predicate: (Song) -> Boolean): QueueSnapshot {
        val retained = songs.indices.filter { predicate(songs[it]) }
        val mapping = retained.withIndex().associate { it.value to it.index }
        val selected = retained.firstOrNull { it >= index } ?: retained.lastOrNull()
        val order = shuffleOrder.mapNotNull(mapping::get).distinct()
        return copy(songs = retained.map(songs::get), index = selected?.let { mapping[it] } ?: 0,
            positionMs = if (selected == index && !PluginJson.isLive(songs[selected])) positionMs.coerceAtLeast(0) else 0,
            shuffleOrder = order + retained.indices.filter { it !in order }, repeat = repeat.coerceIn(0, 2))
    }
    fun encode(): String = Gson().toJson(this)
    companion object {
        fun decode(json: String): QueueSnapshot = Gson().fromJson(json, QueueSnapshot::class.java).retain { true }
    }
}
