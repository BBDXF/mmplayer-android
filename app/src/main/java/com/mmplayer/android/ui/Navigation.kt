package com.mmplayer.android.ui

import android.net.Uri

sealed class Destination(val route: String) {
    data object Library : Destination("library")
    data object Search : Destination("search")
    data object Settings : Destination("settings")
    data object Player : Destination("player")
    data object PluginDetail : Destination("plugin/{id}") {
        fun path(id: String) = "plugin/${Uri.encode(id)}"
    }
    data object Album : Destination("album/{plugin}/{payload}") {
        fun path(pluginId: String, album: com.mmplayer.android.plugins.Album) = "album/${Uri.encode(pluginId)}/${Uri.encode(com.mmplayer.android.plugins.PluginJson.gson.toJson(album))}"
    }
    data object Songs : Destination("songs/{kind}/{key}/{title}") {
        fun path(kind: String, key: String, title: String) = "songs/$kind/${Uri.encode(key)}/${Uri.encode(title)}"
    }
}
