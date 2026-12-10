package com.mmplayer.android.lyrics

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class LyricsSettings(context: Context) {
    private val prefs = context.getSharedPreferences("lyrics_display", Context.MODE_PRIVATE)
    private val _showTranslation = MutableStateFlow(prefs.getBoolean("translation", true))
    val showTranslation = _showTranslation.asStateFlow()
    fun setShowTranslation(show: Boolean) { prefs.edit().putBoolean("translation", show).apply(); _showTranslation.value = show }
}
