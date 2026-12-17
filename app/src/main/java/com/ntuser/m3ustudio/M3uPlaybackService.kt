package com.ntuser.m3ustudio

import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@UnstableApi
class M3uPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        mediaSession = MediaSession.Builder(
            this,
            M3uPlayer.getPlayer(applicationContext)
        ).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Jangan hentikan sesi media apabila pengguna menutup paparan aplikasi
        // atau membuang task daripada senarai Recent Apps ketika audio sedang dimainkan.
        if (mediaSession?.player?.isPlaying == true) {
            return
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.pause()
            release()
        }
        mediaSession = null
        M3uPlayer.release()
        super.onDestroy()
    }
}
