package com.mmplayer.android.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.mmplayer.android.MmApplication
import com.mmplayer.android.MainActivity
import com.mmplayer.android.R
import com.mmplayer.android.data.Song
import com.mmplayer.android.plugins.PluginJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * MediaSessionCompat host for [PlayerConnection]: session commands (play/pause/prev/next/
 * seek/toFront + the mm.quality/mm.next custom actions), transient audio focus with
 * becoming-noisy handling, a PARTIAL_WAKE_LOCK while playing and a MediaStyle notification.
 * The engine itself lives in PlayerConnection (same process, local binder).
 */
class PlaybackService : Service() {

    companion object {
        private const val NOTIF_ID = 1
        private const val CHANNEL_ID = "mmplayer-playback"
        const val ACTION_PREV = "com.mmplayer.android.player.PlaybackService.PREV"
        const val ACTION_PLAY_PAUSE = "com.mmplayer.android.player.PlaybackService.PLAY_PAUSE"
        const val ACTION_NEXT = "com.mmplayer.android.player.PlaybackService.NEXT"
    }

    private val container get() = (application as MmApplication).container
    private lateinit var session: MediaSessionCompat
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var foreground = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var focusRequest: AudioFocusRequest? = null
    private var focusRequested = false
    private var noisyPaused = false
    private var ducked = false
    private var wasPlayingBeforeFocus = false
    private var preDuckVolume: String? = null
    @Volatile private var coverBitmap: Bitmap? = null
    private var coverAttemptedId: String? = null

    inner class LocalBinder : Binder() {
        val service: PlaybackService get() = this@PlaybackService
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        val conn = container.player
        when (change) {
            // Permanent loss: pause; a later GAIN does not resume.
            AudioManager.AUDIOFOCUS_LOSS -> {
                wasPlayingBeforeFocus = false
                if (conn.isPlaying.value) conn.pause()
            }
            // Transient: pause and remember, so GAIN can resume (merged with noisyPaused).
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                wasPlayingBeforeFocus = conn.isPlaying.value
                if (conn.isPlaying.value) conn.pause()
            }
            // Transient duck: lower the volume but keep the stream alive (pause/resume would
            // re-resolve plugin songs over the network); remember the pre-duck volume.
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> if (!ducked && conn.isPlaying.value) {
                ducked = true
                preDuckVolume = conn.engine.getProperty("volume")?.takeIf { it.isJsonPrimitive }?.asString
                conn.engine.setProperty("volume", "20")
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (ducked) {
                    ducked = false
                    conn.engine.setProperty("volume", preDuckVolume ?: "100")
                    preDuckVolume = null
                }
                if (noisyPaused) {
                    noisyPaused = false
                    conn.resume()
                } else if (wasPlayingBeforeFocus) {
                    wasPlayingBeforeFocus = false
                    conn.resume()
                }
            }
        }
    }

    private val noisyBroadcast = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Headphones unplugged etc.: pause unless focus gets reacquired (then resume).
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && container.player.isPlaying.value) {
                container.player.pause()
                noisyPaused = true
            }
        }
    }

    // Broadcast-style media keys: modern stacks route KEYCODE_MEDIA_* through the active
    // MediaSession, but some car head units / BT stacks instead fire ACTION_MEDIA_BUTTON.
    // Maps to the same player actions the session callback uses (ACTION_DOWN only, so a
    // down/up pair toggles once).
    private val mediaButtonBroadcast = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val event = intent?.let { IntentCompat.getParcelableExtra(it, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) } ?: return
            if (event.action != KeyEvent.ACTION_DOWN) return
            when (event.keyCode) {
                KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> container.player.togglePlay()
                KeyEvent.KEYCODE_MEDIA_NEXT -> container.player.next()
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> container.player.previous()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val toFront = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSessionCompat(this, "mmplayer").apply {
            setCallback(sessionCallback)
            setSessionActivity(toFront)
        }
        createNotificationChannel()
        ContextCompat.registerReceiver(this, noisyBroadcast, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(this, mediaButtonBroadcast, IntentFilter(Intent.ACTION_MEDIA_BUTTON),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        container.player // PlayerConnection restores the queue and binds back to us
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foreground) {
            foreground = true
            if (android.os.Build.VERSION.SDK_INT >= 34)
                startForeground(NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else startForeground(NOTIF_ID, buildNotification())
        } else updateNotification()
        when (intent?.action) {
            ACTION_PREV -> container.player.previous()
            ACTION_PLAY_PAUSE -> container.player.togglePlay()
            ACTION_NEXT -> container.player.next()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = LocalBinder()

    /** Called by PlayerConnection on every state/queue change. */
    fun syncSession() {
        val conn = container.player
        val playing = conn.isPlaying.value
        val song = conn.current.value
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (playing && wakeLock == null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mmplayer:playback").apply {
                setReferenceCounted(false)
                acquire(12 * 60 * 60 * 1000L)
            }
        } else if (!playing && wakeLock != null) {
            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = null
        }
        if (playing && !focusRequested) requestFocus()
        else if (!playing && conn.queue.value.isEmpty() && focusRequested) abandonFocus()
        val state = when {
            playing -> PlaybackStateCompat.STATE_PLAYING
            song != null -> PlaybackStateCompat.STATE_PAUSED
            else -> PlaybackStateCompat.STATE_NONE
        }
        song?.let { s ->
            // Lock-screen/notification art: cached bitmap when known, else load off the main
            // thread and re-sync once (embedded-only; folder fallback is the cover lane's).
            val cached = SongCoverCache.get(s.id)
            coverBitmap = cached
            session.setMetadata(metadataFor(s, cached).build())
            if (cached == null && coverAttemptedId != s.id) {
                coverAttemptedId = s.id
                scope.launch {
                    val bmp = withContext(Dispatchers.IO) { SongCoverCache.loadEmbedded(this@PlaybackService, s.id, s.uri) }
                    if (bmp != null && container.player.current.value?.id == s.id) {
                        coverBitmap = bmp
                        session.setMetadata(metadataFor(s, bmp).build())
                        updateNotification()
                    }
                }
            }
        }
        session.setPlaybackState(PlaybackStateCompat.Builder()
            .setState(state, conn.position.value.coerceAtLeast(0), 1f)
            .setActions(PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS)
            .build())
        updateNotification()
    }

    private val sessionCallback = object : MediaSessionCompat.Callback() {
        override fun onPlay() { container.player.resume() }
        override fun onPause() { container.player.pause() }
        override fun onSkipToNext() { container.player.next() }
        override fun onSkipToPrevious() { container.player.previous() }
        override fun onSeekTo(pos: Long) { container.player.seek(pos) }
        override fun onCustomAction(action: String, extras: Bundle) {
            val conn = container.player
            runCatching {
                when (action) {
                    "mm.quality" -> {
                        val song = conn.queue.value.firstOrNull { it.id == extras.getString("songId") } ?: error("没有当前歌曲")
                        require(song.pluginId != null && !PluginJson.isLive(song))
                        conn.changeQuality(song, extras.getString("qualityId") ?: "highest")
                    }
                    "mm.next" -> {
                        conn.enqueue(PluginJson.decodeSong(extras.getString("song") ?: error("没有歌曲")), next = true)
                    }
                }
            }
        }
    }

    // --- notification -------------------------------------------------------------------------------

    private fun updateNotification() {
        if (!foreground) return
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val conn = container.player
        val song = conn.current.value
        val playing = conn.isPlaying.value
        val contentIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val style = androidx.media.app.NotificationCompat.MediaStyle()
            .setMediaSession(session.sessionToken)
            .setShowActionsInCompactView(0, 1, 2)
        val playPauseIcon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_music)
            .setContentTitle(song?.title ?: "mmplayer")
            .setContentText(song?.artist.orEmpty())
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setColorized(true)
            .setStyle(style)
            .addAction(NotificationCompat.Action(android.R.drawable.ic_media_previous, "上一首", servicePending(ACTION_PREV)))
            .addAction(NotificationCompat.Action(playPauseIcon, if (playing) "暂停" else "播放", servicePending(ACTION_PLAY_PAUSE)))
            .addAction(NotificationCompat.Action(android.R.drawable.ic_media_next, "下一首", servicePending(ACTION_NEXT)))
        // Art: largeIcon on 24-25 and the shade; API 26+ lock screens read the ART bitmap from
        // the session metadata (syncSession) — the androidx MediaStyle exposes no
        // setMediaMetadata (framework android.media.session.MediaStyle only).
        coverBitmap?.let { builder.setLargeIcon(it) }
        return builder.build()
    }

    private fun metadataFor(s: Song, art: Bitmap?): MediaMetadataCompat.Builder {
        val builder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, s.title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, s.artist)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, s.album)
            .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, s.id)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, s.durationMs)
        if (art != null) builder.putBitmap(MediaMetadataCompat.METADATA_KEY_ART, art)
        return builder
    }

    private fun servicePending(action: String) = PendingIntent.getService(this, action.hashCode(),
        Intent(this, PlaybackService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun createNotificationChannel() {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "播放", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    // --- audio focus ----------------------------------------------------------------------------------

    private fun requestFocus() {
        focusRequested = true
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build())
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = request
            am.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    private fun abandonFocus() {
        focusRequested = false
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (android.os.Build.VERSION.SDK_INT >= 26) focusRequest?.let { am.abandonAudioFocusRequest(it) }
        else @Suppress("DEPRECATION") am.abandonAudioFocus(focusListener)
        focusRequest = null
    }

    // --- lifecycle ------------------------------------------------------------------------------------

    override fun onTaskRemoved(rootIntent: Intent?) {
        container.player.saveQueue(wait = true)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        container.player.saveQueue(wait = true)
        scope.cancel()
        if (focusRequested) abandonFocus()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        runCatching { unregisterReceiver(noisyBroadcast) }
        runCatching { unregisterReceiver(mediaButtonBroadcast) }
        session.release()
        foreground = false
        super.onDestroy()
    }
}