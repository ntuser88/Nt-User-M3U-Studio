package com.ntuser.m3ustudio

import android.content.Context
import android.util.Base64
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.util.UUID

@UnstableApi
object M3uPlayer {

    private var player: ExoPlayer? = null
    private var appContext: Context? = null
    private var httpFactory: DefaultHttpDataSource.Factory? = null

    private var activeHeaders: Map<String, String> = emptyMap()
    private var activeDrmDiagnostic: String = ""

    val playbackStatus = mutableStateOf("Pemain sedia")
    val playbackError = mutableStateOf("")
    val playbackDiagnostics = mutableStateOf("Belum ada maklumat trek.")

    private fun resolveDrmUuid(licenseType: String): UUID? {
        val normalized = licenseType.trim().lowercase()
        return when {
            normalized.isBlank() -> null
            "widevine" in normalized -> C.WIDEVINE_UUID
            "clearkey" in normalized || "clear_key" in normalized -> C.CLEARKEY_UUID
            "playready" in normalized -> C.PLAYREADY_UUID
            else -> null
        }
    }

    private fun hexToBase64Url(hex: String): String {
        val clean = hex.trim().replace("-", "")
        val bytes = clean.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
    }

    private fun parseClearKeyPair(rawKey: String): Pair<String, String>? {
        val parts = rawKey.trim().split(":")
        if (parts.size != 2) return null
        val kidHex = parts[0].trim()
        val keyHex = parts[1].trim()
        if (kidHex.isBlank() || keyHex.isBlank()) return null
        return kidHex to keyHex
    }

    private fun buildClearKeyJson(kidHex: String, keyHex: String): ByteArray {
        val kidB64 = hexToBase64Url(kidHex)
        val keyB64 = hexToBase64Url(keyHex)
        val json = """{"keys":[{"kty":"oct","k":"$keyB64","kid":"$kidB64"}],"type":"temporary"}"""
        return json.toByteArray(Charsets.UTF_8)
    }

    private fun buildDrmDiagnostic(channel: M3uChannel): String {
        if (
            channel.drmLicenseType.isBlank() &&
            !channel.drmLicenseKeyPresent
        ) {
            return "Maklumat DRM: Tiada arahan DRM dikesan dalam playlist."
        }

        val keyModeText = when {
            channel.drmLicenseKey.isBlank() -> "Tiada nilai kunci"
            channel.drmLicenseKey.startsWith("http://", true) ||
                channel.drmLicenseKey.startsWith("https://", true) ->
                "URI Pelayan Lesen (${channel.drmLicenseKey})"
            parseClearKeyPair(channel.drmLicenseKey) != null ->
                "Pasangan ClearKey (kid:key) dimuatkan"
            else -> "Nilai kunci mentah dimuatkan"
        }

        return buildString {
            append("PENGESANAN DRM\n")
            append("Jenis lesen: ")
            append(channel.drmLicenseType.ifBlank { "Tidak dinyatakan" })
            append("\nKehadiran kunci: ")
            append(if (channel.drmLicenseKeyPresent) "Dikesan" else "Tidak dikesan")
            append("\nMod kunci: ")
            append(keyModeText)
        }
    }

    private fun buildMediaItem(
        url: String,
        channel: M3uChannel,
        headers: Map<String, String>,
        customSessionManagerOut: (DrmSessionManager?) -> Unit
    ): MediaItem {
        customSessionManagerOut(null)

        val keyValue = channel.drmLicenseKey.trim()
        val uuid = resolveDrmUuid(channel.drmLicenseType)
            ?: if (keyValue.isNotBlank() && parseClearKeyPair(keyValue) != null) {
                C.CLEARKEY_UUID
            } else {
                null
            }

        if (uuid == null && keyValue.isBlank()) {
            return MediaItem.fromUri(url)
        }

        val clearKeyPair = if (uuid == C.CLEARKEY_UUID && keyValue.isNotBlank()) {
            parseClearKeyPair(keyValue)
        } else {
            null
        }

        if (clearKeyPair != null) {
            val callback = LocalMediaDrmCallback(
                buildClearKeyJson(clearKeyPair.first, clearKeyPair.second)
            )
            val sessionManager = DefaultDrmSessionManager.Builder()
                .setPlayClearSamplesWithoutKeys(true)
                .setMultiSession(false)
                .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                .build(callback)
            customSessionManagerOut(sessionManager)

            return MediaItem.Builder()
                .setUri(url)
                .setDrmConfiguration(
                    MediaItem.DrmConfiguration.Builder(C.CLEARKEY_UUID)
                        .setForceSessionsForAudioAndVideoTracks(true)
                        .build()
                )
                .build()
        }

        val targetUuid = uuid ?: C.WIDEVINE_UUID
        val drmBuilder = MediaItem.DrmConfiguration.Builder(targetUuid)

        if (
            keyValue.startsWith("http://", true) ||
            keyValue.startsWith("https://", true)
        ) {
            drmBuilder.setLicenseUri(keyValue)
            if (headers.isNotEmpty()) {
                drmBuilder.setLicenseRequestHeaders(headers)
            }
        }

        return MediaItem.Builder()
            .setUri(url)
            .setDrmConfiguration(drmBuilder.build())
            .build()
    }

    private fun formatTrackInfo(tracks: Tracks): String {
        var audioFound = false
        var videoFound = false
        val details = mutableListOf<String>()

        for (group in tracks.groups) {
            val typeName = when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    audioFound = true
                    "AUDIO"
                }
                C.TRACK_TYPE_VIDEO -> {
                    videoFound = true
                    "VIDEO"
                }
                C.TRACK_TYPE_TEXT -> "SARIKATA"
                else -> "LAIN-LAIN"
            }

            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                val codec = format.codecs
                    ?: format.sampleMimeType
                    ?: "Tidak diketahui"

                val selected = group.isTrackSelected(i)
                val supported = group.isTrackSupported(i)

                val info = buildString {
                    append(typeName)
                    append(": ")
                    append(codec)
                    append(" | ")
                    append(if (selected) "DIPILIH" else "Tidak dipilih")
                    append(" | ")
                    append(if (supported) "DISOKONG" else "TIDAK DISOKONG")

                    if (format.width > 0 && format.height > 0) {
                        append(" | ")
                        append(format.width)
                        append("x")
                        append(format.height)
                    }

                    if (format.channelCount > 0) {
                        append(" | ")
                        append(format.channelCount)
                        append(" saluran audio")
                    }
                }
                details.add(info)
            }
        }

        val summary = buildString {
            append("Pengesanan trek:\n")
            append("Video: ")
            append(if (videoFound) "Dikesan" else "TIADA TREK VIDEO")
            append("\nAudio: ")
            append(if (audioFound) "Dikesan" else "TIADA TREK AUDIO")
        }

        return summary + "\n\n" +
            if (details.isEmpty()) {
                "Tiada maklumat trek diterima daripada stream."
            } else {
                details.joinToString("\n")
            }
    }

    private val errorListener = object : Player.Listener {

        override fun onPlaybackStateChanged(playbackState: Int) {
            playbackStatus.value = when (playbackState) {
                Player.STATE_IDLE -> "Pemain sedia"
                Player.STATE_BUFFERING -> "Sedang memuatkan saluran..."
                Player.STATE_READY ->
                    if (player?.isPlaying == true) "Sedang dimainkan" else "Saluran sedia"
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

        override fun onTracksChanged(tracks: Tracks) {
            playbackDiagnostics.value =
                formatTrackInfo(tracks) +
                    "\n\n" +
                    activeDrmDiagnostic
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                playbackDiagnostics.value +=
                    "\n\nSaiz video sebenar: " +
                    "${videoSize.width} x ${videoSize.height}"
            }
        }

        override fun onRenderedFirstFrame() {
            playbackDiagnostics.value +=
                "\n\nFrame video pertama berjaya dipaparkan."
        }

        override fun onPlayerError(error: PlaybackException) {
            var cause: Throwable? = error
            var httpCode: Int? = null
            val detail = error.message ?: error.errorCodeName
            val causes = mutableListOf<String>()

            while (cause != null) {
                cause.message
                    ?.takeIf { it.isNotBlank() }
                    ?.let { causes.add(it) }

                if (cause is HttpDataSource.InvalidResponseCodeException) {
                    httpCode = cause.responseCode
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

            if (causes.isNotEmpty()) {
                playbackDiagnostics.value +=
                    "\n\nButiran teknikal:\n" +
                    causes.distinct().joinToString("\n")
            }

            appContext?.let {
                Toast.makeText(it, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun buildHeaders(channel: M3uChannel): Map<String, String> {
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

            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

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

    fun play(context: Context, channel: M3uChannel) {
        try {
            val url = channel.url.trim()
            if (
                !url.startsWith("http://", true) &&
                !url.startsWith("https://", true)
            ) {
                playbackStatus.value = "URL tidak sah"
                playbackError.value = "URL mesti bermula dengan http:// atau https://"
                return
            }

            playbackError.value = ""
            activeDrmDiagnostic = buildDrmDiagnostic(channel)
            playbackDiagnostics.value =
                "Sedang mengesan format stream...\n\n" +
                    activeDrmDiagnostic
            playbackStatus.value = "Sedang menyediakan saluran..."

            activeHeaders = buildHeaders(channel)
            httpFactory?.setDefaultRequestProperties(activeHeaders)

            var customSessionManager: DrmSessionManager? = null
            val mediaItem = buildMediaItem(url, channel, activeHeaders) { mgr ->
                customSessionManager = mgr
            }

            val exoPlayer = getPlayer(context)
            exoPlayer.stop()
            exoPlayer.clearMediaItems()

            if (customSessionManager != null && appContext != null) {
                val http = httpFactory ?: DefaultHttpDataSource.Factory()
                    .setDefaultRequestProperties(activeHeaders)
                val mediaSource = DefaultMediaSourceFactory(
                    DefaultDataSource.Factory(appContext!!, http)
                )
                    .setDrmSessionManagerProvider { customSessionManager!! }
                    .createMediaSource(mediaItem)

                exoPlayer.setMediaSource(mediaSource)
            } else {
                exoPlayer.setMediaItem(mediaItem)
            }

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
        activeDrmDiagnostic = ""
        playbackStatus.value = "Pemain dihentikan"
        playbackError.value = ""
        playbackDiagnostics.value = "Pemain dihentikan."
    }

    fun release() {
        player?.removeListener(errorListener)
        player?.release()
        player = null
        httpFactory = null
        appContext = null
        activeHeaders = emptyMap()
        activeDrmDiagnostic = ""
        playbackStatus.value = "Pemain sedia"
        playbackError.value = ""
        playbackDiagnostics.value = "Belum ada maklumat trek."
    }
}
