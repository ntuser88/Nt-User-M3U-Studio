
package com.ntuser.m3ustudio

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

object M3uPlayer {

    private var player: ExoPlayer? = null

    fun getPlayer(context: Context): ExoPlayer {
        if (player == null) {
            player = ExoPlayer.Builder(context)
                .build()
                .apply {
                    repeatMode = Player.REPEAT_MODE_OFF
                }
        }

        return player!!
    }

    fun play(context: Context, streamUrl: String) {
        val exoPlayer = getPlayer(context)

        exoPlayer.setMediaItem(
            MediaItem.fromUri(streamUrl)
        )

        exoPlayer.prepare()
        exoPlayer.play()
    }

    fun pause() {
        player?.pause()
    }

    fun stop() {
        player?.stop()
    }

    fun release() {
        player?.release()
        player = null
    }
}
