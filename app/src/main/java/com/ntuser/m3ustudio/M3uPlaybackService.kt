package com.ntuser.m3ustudio

import android.content.Intent
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@UnstableApi
class M3uPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        // DASH/live stream kadangkala melaporkan duration atau bufferedPosition
        // sebagai nilai khas negatif. Elakkan pengiraan peratus buffer Media3
        // daripada overflow ketika MediaSession membina maklumat posisi.
        val safeSessionPlayer = object : ForwardingPlayer(
            M3uPlayer.getPlayer(applicationContext)
        ) {
            override fun getBufferedPercentage(): Int {
                val durationMs = duration
                val bufferedPositionMs = bufferedPosition

                if (durationMs <= 0L ||
                    durationMs == C.TIME_UNSET ||
                    bufferedPositionMs < 0L ||
                    bufferedPositionMs == C.TIME_UNSET
                ) {
                    return 0
                }

                return (
                    bufferedPositionMs.toDouble() * 100.0 / durationMs.toDouble()
                ).toInt().coerceIn(0, 100)
            }
        }

        mediaSession = MediaSession.Builder(
            this,
            safeSessionPlayer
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
