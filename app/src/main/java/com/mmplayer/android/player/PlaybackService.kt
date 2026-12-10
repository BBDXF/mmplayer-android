package com.mmplayer.android.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionError
import android.os.Bundle
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.mmplayer.android.plugins.PluginJson
import com.mmplayer.android.MainActivity
import com.mmplayer.android.AndyApplication
import kotlinx.coroutines.*

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val container get() = (application as AndyApplication).container
    private var restoring = true
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).setMediaSourceFactory(PluginMediaSourceFactory(this, container.plugins)).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
        }
        val activity = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player).setSessionActivity(activity).setCallback(object : MediaSession.Callback {
            override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                val commands = super.onConnect(session, controller).availableSessionCommands.buildUpon()
                    .add(SessionCommand("andy.quality", Bundle.EMPTY)).add(SessionCommand("andy.next", Bundle.EMPTY)).build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(commands).build()
            }
            override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, command: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
                try {
                    val order = shuffleOrder(player)
                    if (command.customAction == "andy.quality") {
                        val song = player.currentMediaItem?.toSong() ?: error("没有当前歌曲")
                        require(song.id == args.getString("songId") && song.pluginId != null && !PluginJson.isLive(song))
                        val index = player.currentMediaItemIndex
                        val position = player.currentPosition.coerceAtLeast(0)
                        val updated = PluginJson.withQuality(song, args.getString("qualityId") ?: "highest")
                        player.replaceMediaItem(index, updated.toMediaItem())
                        player.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), System.nanoTime()))
                        player.seekTo(index, position)
                        if (player.playbackState == Player.STATE_IDLE) player.prepare()
                    } else if (command.customAction == "andy.next") {
                        val song = PluginJson.decodeSong(args.getString("song") ?: error("没有歌曲"))
                        val insert = if (player.mediaItemCount == 0) 0 else player.currentMediaItemIndex + 1
                        val mapped = order.map { if (it >= insert) it + 1 else it }.toMutableList()
                        val after = mapped.indexOf(player.currentMediaItemIndex) + 1
                        mapped.add(after.coerceIn(0, mapped.size), insert)
                        player.addMediaItem(insert, song.toMediaItem())
                        player.setShuffleOrder(DefaultShuffleOrder(mapped.toIntArray(), System.nanoTime()))
                        if (player.playbackState == Player.STATE_IDLE) player.prepare()
                    } else return super.onCustomCommand(session, controller, command, args)
                    save()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                } catch (_: Exception) { return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE)) }
            }
        }).build()
        container.queueStore.load()?.let { saved ->
            if (saved.songs.isNotEmpty()) {
                player.setMediaItems(saved.songs.map { it.toMediaItem() }, saved.index, if (PluginJson.isLive(saved.songs[saved.index])) C.TIME_UNSET else saved.positionMs)
                player.setShuffleOrder(DefaultShuffleOrder(saved.shuffleOrder.toIntArray(), System.nanoTime()))
                player.shuffleModeEnabled = saved.shuffle
                player.repeatMode = saved.repeat
                player.playWhenReady = false
                player.prepare()
            }
        }
        restoring = false
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady && player.playbackState == Player.STATE_READY && player.currentMediaItem?.toSong()?.pluginId != null) {
                    // Also covers system/notification play: discard a URL resolved during a long pause.
                    val item = player.currentMediaItem ?: return
                    val order = shuffleOrder(player)
                    player.replaceMediaItem(player.currentMediaItemIndex, item)
                    player.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), System.nanoTime()))
                    if (PluginJson.isLive(item.toSong())) player.seekToDefaultPosition()
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                }
            }
            override fun onEvents(player: Player, events: Player.Events) {
                if (!restoring && events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED)) save()
            }
        })
        scope.launch { while (isActive) { delay(5000); if (player.isPlaying) save() } }
    }
    private fun save(wait: Boolean = false) {
        val player = session?.player ?: return
        container.queueStore.save(QueueSnapshot((0 until player.mediaItemCount).map { player.getMediaItemAt(it).toSong() },
            player.currentMediaItemIndex.coerceAtLeast(0), if (player.currentMediaItem?.toSong()?.let(PluginJson::isLive) == true) 0 else player.currentPosition.coerceAtLeast(0), player.shuffleModeEnabled, shuffleOrder(player), player.repeatMode), wait)
    }
    private fun shuffleOrder(player: Player): List<Int> {
        val timeline = player.currentTimeline
        val order = mutableListOf<Int>()
        var next = timeline.getFirstWindowIndex(true)
        while (next != C.INDEX_UNSET && next !in order && next < player.mediaItemCount) {
            order += next
            next = timeline.getNextWindowIndex(next, Player.REPEAT_MODE_OFF, true)
        }
        order.addAll((0 until player.mediaItemCount).filter { it !in order })
        return order
    }
    override fun onTaskRemoved(rootIntent: Intent?) { save(wait = true); super.onTaskRemoved(rootIntent) }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session
    override fun onDestroy() {
        save(wait = true)
        scope.cancel()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
