
package com.ntuser.m3ustudio

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory

object M3uPlayer {

    private var player: ExoPlayer? = null
    private var appContext: Context? = null
    private var httpFactory: DefaultHttpDataSource.Factory? = null

    private var activeHeaders: Map<String, String> = emptyMap()

    // Status yang boleh dibaca oleh MainActivity
    val playbackStatus = mutableStateOf("Pemain sedia")
    val playbackError = mutableStateOf("")

    private val errorListener = object : Player.Listener {

        override fun onPlaybackStateChanged(playbackState: Int) {
            playbackStatus.value = when (playbackState) {
                Player.STATE_IDLE -> "Pemain sedia"
                Player.STATE_BUFFERING -> "Sedang memuatkan saluran..."
                Player.STATE_READY -> {
                    if (player?.isPlaying == true) {
                        "Sedang dimainkan"
                    } else {
                        "Saluran sedia"
                    }
                }
                Player.STATE_ENDED -> "Siaran telah tamat"
                else -> "Status tidak diketahui"
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                playbackStatus.value = "Sedang dimainkan"
                playbackError.value = ""
            } else if (player?.playbackState == Player.STATE_READY) {
                playbackStatus.value = "Dijeda"
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                playbackStatus.value =
                    "Video dikesan: ${videoSize.width} × ${videoSize.height}"
            }
        }

        override fun onPlayerError(error: PlaybackException) {

            var cause: Throwable? = error
            var httpCode: Int? = null
            var detail = error.message ?: error.errorCodeName

            while (cause != null) {
                if (cause is HttpDataSource.InvalidResponseCodeException) {
                    httpCode = cause.responseCode
                    detail = cause.message ?: detail
                    break
                }

                if (!cause.message.isNullOrBlank()) {
                    detail = cause.message!!
                }

                cause = cause.cause
            }

            val message = if (httpCode != null) {
                "HTTP $httpCode: Pelayan menolak permintaan"
            } else {
                "Ralat ${error.errorCodeName}: $detail"
            }

            playbackStatus.value = "Gagal memainkan saluran"
            playbackError.value = message

            appContext?.let {
                Toast.makeText(
                    it,
                    message,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun buildHeaders(
        channel: M3uChannel
    ): Map<String, String> {

        val headers = mutableMapOf<String, String>()

        if (channel.userAgent.isNotBlank()) {
            headers["User-Agent"] = channel.userAgent.trim()
        }

        if (channel.referer.isNotBlank()) {
            headers["Referer"] = channel.referer.trim()
        }

        channel.customHeaders.forEach { (key, value) ->
            if (key.isNotBlank() && value.isNotBlank()) {
                headers[key.trim()] = value.trim()
            }
        }

        return headers
    }

    fun getPlayer(context: Context): ExoPlayer {

        if (player == null) {

            appContext = context.applicationContext

            val factory = DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(20000)
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(activeHeaders)

            httpFactory = factory

            val dataSourceFactory = DefaultDataSource.Factory(
                appContext!!,
                factory
            )

            val mediaSourceFactory = DefaultMediaSourceFactory(
                dataSourceFactory
            )

            player = ExoPlayer.Builder(appContext!!)
                .setMediaSourceFactory(mediaSourceFactory)
                .build()
                .apply {
                    repeatMode = Player.REPEAT_MODE_OFF
                    addListener(errorListener)
                }
        }

        return player!!
    }

    fun play(
        context: Context,
        channel: M3uChannel
    ) {

        try {

            val url = channel.url.trim()

            if (
                !url.startsWith("http://", true) &&
                !url.startsWith("https://", true)
            ) {
                playbackStatus.value = "URL tidak sah"
                playbackError.value = "URL mesti bermula dengan http:// atau https://"

                Toast.makeText(
                    context,
                    "URL stream tidak sah",
                    Toast.LENGTH_LONG
                ).show()

                return
            }

            playbackError.value = ""
            playbackStatus.value = "Sedang menyediakan saluran..."

            val newHeaders = buildHeaders(channel)

            // Kekalkan ExoPlayer yang sama.
            // Hanya kemas kini HTTP Headers.
            activeHeaders = newHeaders
            httpFactory?.setDefaultRequestProperties(newHeaders)

            val exoPlayer = getPlayer(context)

            exoPlayer.stop()
            exoPlayer.clearMediaItems()

            exoPlayer.setMediaItem(
                MediaItem.fromUri(url)
            )

            exoPlayer.prepare()
            exoPlayer.play()

        } catch (e: Exception) {

            val message = e.message ?: "Ralat tidak diketahui"

            playbackStatus.value = "Gagal memainkan saluran"
            playbackError.value = message

            Toast.makeText(
                context,
                "Ralat pemain: $message",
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
        playbackStatus.value = "Pemain dihentikan"
        playbackError.value = ""
    }

    fun release() {

        player?.removeListener(errorListener)
        player?.release()

        player = null
        httpFactory = null
        appContext = null
        activeHeaders = emptyMap()

        playbackStatus.value = "Pemain sedia"
        playbackError.value = ""
    }
}
