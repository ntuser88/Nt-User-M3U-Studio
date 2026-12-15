
package com.ntuser.m3ustudio

import android.content.Context
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory

object M3uPlayer {

    private var player: ExoPlayer? = null
    private var appContext: Context? = null
    private var activeHeaders: Map<String, String> = emptyMap()

    private val errorListener = object : Player.Listener {

        override fun onPlayerError(error: PlaybackException) {

            var cause: Throwable? = error
            var httpCode: Int? = null

            while (cause != null) {
                if (cause is HttpDataSource.InvalidResponseCodeException) {
                    httpCode = cause.responseCode
                    break
                }
                cause = cause.cause
            }

            val message = if (httpCode != null) {
                "HTTP $httpCode: Pelayan menolak permintaan"
            } else {
                "Ralat pemain: ${error.errorCodeName}"
            }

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

            val httpFactory = DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(20000)
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(activeHeaders)

            val dataSourceFactory = DefaultDataSource.Factory(
                appContext!!,
                httpFactory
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
                Toast.makeText(
                    context,
                    "URL stream tidak sah",
                    Toast.LENGTH_LONG
                ).show()
                return
            }

            val newHeaders = buildHeaders(channel)

            if (player != null && activeHeaders != newHeaders) {
                release()
            }

            activeHeaders = newHeaders

            val exoPlayer = getPlayer(context)

            exoPlayer.stop()
            exoPlayer.clearMediaItems()

            exoPlayer.setMediaItem(
                MediaItem.fromUri(url)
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
