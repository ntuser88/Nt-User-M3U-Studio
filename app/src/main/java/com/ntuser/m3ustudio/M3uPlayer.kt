
package com.ntuser.m3ustudio

import android.content.Context
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

object M3uPlayer {

    private var player: ExoPlayer? = null
    private var appContext: Context? = null

    private val errorListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            appContext?.let {
                Toast.makeText(
                    it,
                    "Gagal memainkan stream: ${error.errorCodeName}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun getPlayer(context: Context): ExoPlayer {
        if (player == null) {
            appContext = context.applicationContext

            player = ExoPlayer.Builder(appContext!!)
                .build()
                .apply {
                    repeatMode = Player.REPEAT_MODE_OFF
                    addListener(errorListener)
                }
        }

        return player!!
    }

    fun play(context: Context, streamUrl: String) {
        try {
            if (
                !streamUrl.startsWith("http://", true) &&
                !streamUrl.startsWith("https://", true)
            ) {
                Toast.makeText(
                    context,
                    "URL stream tidak sah",
                    Toast.LENGTH_LONG
                ).show()
                return
            }

            val exoPlayer = getPlayer(context)

            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.setMediaItem(
                MediaItem.fromUri(streamUrl.trim())
            )

            exoPlayer.prepare()
            exoPlayer.play()

        } catch (e: Exception) {
            Toast.makeText(
                context,
                "Ralat pemain: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun pause() {
        player?.pause()
    }

    fun stop() {
        player?.stop()
        player?.clearMediaItems()
    }

    fun release() {
        player?.removeListener(errorListener)
        player?.release()
        player = null
        appContext = null
    }
}
