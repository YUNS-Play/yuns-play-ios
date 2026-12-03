package com.yuns.play.android

import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import okhttp3.OkHttpClient
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class PlaybackService : MediaSessionService() {
    private lateinit var session: MediaSession
    private lateinit var library: LibraryStore
    private val worker = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var lastSaved: Pair<String, Long>? = null
    private val tick = object : Runnable {
        override fun run() {
            if (session.player.isPlaying) saveProgress()
            handler.postDelayed(this, 5_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        library = LibraryStore.shared(this)
        val mediaClient = OkHttpClient.Builder().followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
        val dataSources = DefaultDataSource.Factory(this, OkHttpDataSource.Factory(mediaClient))
        val sources = DefaultMediaSourceFactory(this).setDataSourceFactory(dataSources)
        val player = ExoPlayer.Builder(this).setMediaSourceFactory(sources).build()
        player.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
        player.setHandleAudioBecomingNoisy(true)
        session = MediaSession.Builder(this, player).build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) saveProgress()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int
            ) {
                if (oldPosition.mediaItem?.mediaId != newPosition.mediaItem?.mediaId) {
                    oldPosition.mediaItem?.mediaId?.let { record(it, oldPosition.positionMs, -1) }
                }
            }
        })
        handler.post(tick)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    private fun saveProgress() {
        val player = session.player
        val id = player.currentMediaItem?.mediaId ?: return
        record(id, player.currentPosition, player.duration)
    }

    private fun record(id: String, position: Long, duration: Long) {
        val progress = id to position
        if (position < 1_000 || lastSaved == progress) return
        lastSaved = progress
        worker.execute { library.record(id, position, duration.coerceAtLeast(0)) }
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        saveProgress()
        session.player.release()
        session.release()
        worker.shutdown()
        super.onDestroy()
    }
}
