package com.mmplayer.android

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.mmplayer.android.data.MusicDatabase
import com.mmplayer.android.data.MIGRATION_1_2
import com.mmplayer.android.player.QueueStore
import com.mmplayer.android.plugins.PluginManager
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import com.mmplayer.android.downloads.DownloadManager
import com.mmplayer.android.library.LibraryScanner
import com.mmplayer.android.lyrics.LyricsRepository
import com.mmplayer.android.net.ProxyConfig
import com.mmplayer.android.net.proxySelector
import com.mmplayer.android.player.PlayerConnection
import com.mmplayer.android.player.StreamRepository

class MmApplication : Application() {
    companion object {
        /** Set in [onCreate]; read by [com.mmplayer.android.net.MmImageLoaderFactory]. */
        @Volatile
        lateinit var instance: MmApplication
            private set
    }

    val container: AppContainer by lazy { AppContainer(this) }
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    override fun onCreate() {
        super.onCreate()
        instance = this
        scope.launch { container.plugins.initialize() }
    }
}

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database = Room.databaseBuilder(appContext, MusicDatabase::class.java, "mmplayer.db").addMigrations(MIGRATION_1_2).build()
    val dao = database.musicDao()
    /** Explicit proxy config ("ui" prefs, key "proxy"); the selector re-reads it per call. */
    val proxyConfig = ProxyConfig(appContext)
    // X1-augmented trust on API 23-24 (platform store lacks ISRG Root X1 there); every other
    // OkHttp user derives from this client via newBuilder() and inherits it.
    val http = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).proxySelector(proxySelector(proxyConfig))
        .apply {
            val tm = com.mmplayer.android.net.X1AugmentedTrustManager.augmented(appContext)
            if (tm != null) sslSocketFactory(javax.net.ssl.SSLContext.getInstance("TLS").socketFactory, tm)
        }
        .build()
    val plugins = PluginManager(appContext, http)
    val queueStore = QueueStore(appContext, database.playbackStateDao())
    val scanner = LibraryScanner(appContext, dao)
    val downloads = DownloadManager(appContext, scanner)
    val lyrics = LyricsRepository(appContext, plugins)
    val lyricsSettings = com.mmplayer.android.lyrics.LyricsSettings(appContext)
    /** Small UI choices that should survive restarts (e.g. the search page source). */
    val uiPrefs: android.content.SharedPreferences = appContext.getSharedPreferences("ui", Context.MODE_PRIVATE)
    val streams = StreamRepository()
    val player by lazy { PlayerConnection(appContext) }
}
