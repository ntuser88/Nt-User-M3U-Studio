package com.ntuser.m3ustudio

import android.content.Context
import android.media.MediaDrm
import android.net.Uri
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
    private var baseTrackDiagnostic: String = ""
    private var videoMetaDiagnostic: String = ""
    private var firstFrameRendered: Boolean = false
    private var errorDetailDiagnostic: String = ""

    val playbackStatus = mutableStateOf("Pemain sedia")
    val playbackError = mutableStateOf("")
    val playbackDiagnostics = mutableStateOf("Belum ada maklumat trek.")

    private fun refreshDiagnostics() {
        val videoSection = buildString {
            if (videoMetaDiagnostic.isNotBlank()) {
                append(videoMetaDiagnostic)
            }
            if (firstFrameRendered) {
                if (isNotEmpty()) append("\n")
                append("Frame video pertama berjaya dipaparkan.")
            }
        }

        val parts = listOfNotNull(
            baseTrackDiagnostic.takeIf { it.isNotBlank() },
            videoSection.takeIf { it.isNotBlank() },
            activeDrmDiagnostic.takeIf { it.isNotBlank() },
            errorDetailDiagnostic.takeIf { it.isNotBlank() }
        )
        if (parts.isNotEmpty()) {
            playbackDiagnostics.value = parts.joinToString("\n\n")
        }
    }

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

    private fun isValidHex32(value: String): Boolean {
        val clean = value.trim().replace("-", "")
        return clean.length == 32 && clean.all {
            it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F'
        }
    }

    private fun hexToBase64Url(hex: String): String {
        val clean = hex.trim().replace("-", "").lowercase()
        val bytes = clean.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
    }

    private fun parseClearKeyPairs(rawKey: String): List<Pair<String, String>> {
        return rawKey.split(",", ";", "\n", " ")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { entry ->
                val parts = entry.split(":")
                if (parts.size != 2) return@mapNotNull null
                val kid = parts[0].trim()
                val key = parts[1].trim()
                if (!isValidHex32(kid) || !isValidHex32(key)) return@mapNotNull null
                kid to key
            }
    }

    private fun buildClearKeyJson(pairs: List<Pair<String, String>>): ByteArray {
        val keysJson = pairs.joinToString(",") { (kidHex, keyHex) ->
            val kidB64 = hexToBase64Url(kidHex)
            val keyB64 = hexToBase64Url(keyHex)
            """{"kty":"oct","k":"$keyB64","kid":"$kidB64"}"""
        }
        val json = """{"keys":[$keysJson],"type":"temporary"}"""
        return json.toByteArray(Charsets.UTF_8)
    }

    private fun splitPipeUrlAndHeaders(rawUrl: String): Pair<String, Map<String, String>> {
        val pipeIndex = rawUrl.indexOf('|')
        if (pipeIndex < 0) return rawUrl.trim() to emptyMap()

        val cleanUrl = rawUrl.substring(0, pipeIndex).trim()
        val rawParams = rawUrl.substring(pipeIndex + 1).trim()
        if (rawParams.isEmpty()) return cleanUrl to emptyMap()

        val parsed = linkedMapOf<String, String>()
        rawParams.split("&").forEach { part ->
            val eqIndex = part.indexOf('=')
            if (eqIndex > 0) {
                val key = Uri.decode(part.substring(0, eqIndex)).trim()
                val value = Uri.decode(part.substring(eqIndex + 1)).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    parsed[key] = value
                }
            }
        }
        return cleanUrl to parsed
    }

    private fun buildDrmDiagnostic(channel: M3uChannel): String {
        if (
            channel.drmLicenseType.isBlank() &&
            !channel.drmLicenseKeyPresent
        ) {
            return "Maklumat DRM: Tiada arahan DRM dikesan (sesuai untuk MP3 / strim biasa)."
        }

        val pairs = parseClearKeyPairs(channel.drmLicenseKey)
        val keyModeText = when {
            channel.drmLicenseKey.isBlank() -> "Tiada nilai kunci"
            channel.drmLicenseKey.startsWith("http://", true) ||
                channel.drmLicenseKey.startsWith("https://", true) ->
                "URI Pelayan Lesen (${channel.drmLicenseKey})"
            pairs.isNotEmpty() ->
                "${pairs.size} pasangan ClearKey (kid:key) sah dimuatkan"
            else -> "Format kunci tidak sah atau bukan pasangan hex 32-aksara"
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

    private fun buildMediaItemAndSessionManager(
        url: String,
        channel: M3uChannel,
        headers: Map<String, String>
    ): Pair<MediaItem, DrmSessionManager?> {
        val keyValue = channel.drmLicenseKey.trim()
        val clearKeyPairs = if (keyValue.isNotBlank()) parseClearKeyPairs(keyValue) else emptyList()
        val uuid = resolveDrmUuid(channel.drmLicenseType)
            ?: if (clearKeyPairs.isNotEmpty()) C.CLEARKEY_UUID else null

        if (uuid == null && keyValue.isBlank()) {
            return MediaItem.fromUri(url) to null
        }

        // Mod ClearKey tempatan (kid:key) menggunakan LocalMediaDrmCallback
        if (uuid == C.CLEARKEY_UUID && clearKeyPairs.isNotEmpty()) {
            val callback = LocalMediaDrmCallback(buildClearKeyJson(clearKeyPairs))
            val sessionManager = DefaultDrmSessionManager.Builder()
                .setPlayClearSamplesWithoutKeys(true)
                .setMultiSession(true)
                .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                .build(callback)

            // Jangan set DrmConfiguration licenseUri pada MediaItem supaya tidak menimpa LocalMediaDrmCallback
            return MediaItem.fromUri(url) to sessionManager
        }

        val targetUuid = uuid ?: C.WIDEVINE_UUID
        val drmBuilder = MediaItem.DrmConfiguration.Builder(targetUuid)
            .setMultiSession(true)

        if (
            keyValue.startsWith("http://", true) ||
            keyValue.startsWith("https://", true)
        ) {
            drmBuilder.setLicenseUri(keyValue)
            if (headers.isNotEmpty()) {
                drmBuilder.setLicenseRequestHeaders(headers)
            }
        }

        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setDrmConfiguration(drmBuilder.build())
            .build()

        return mediaItem to null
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
            append(if (videoFound) "Dikesan" else "Tiada trek video (Audio / MP3)")
            append("\nAudio: ")
            append(if (audioFound) "Dikesan" else "TIADA TREK AUDIO")
        }

        return summary + "\n\n" +
            if (details.isEmpty()) {
                "Tiada maklumat trek diterima daripada sumber."
            } else {
                details.joinToString("\n")
            }
    }

    private val errorListener = object : Player.Listener {

        override fun onPlaybackStateChanged(playbackState: Int) {
            playbackStatus.value = when (playbackState) {
                Player.STATE_IDLE -> "Pemain sedia"
                Player.STATE_BUFFERING -> "Sedang memuatkan..."
                Player.STATE_READY ->
                    if (player?.isPlaying == true) "Sedang dimainkan" else "Sedia dimainkan"
                Player.STATE_ENDED -> "Main balik tamat"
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
            baseTrackDiagnostic = formatTrackInfo(tracks)
            refreshDiagnostics()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                videoMetaDiagnostic = "Saiz video sebenar: ${videoSize.width} x ${videoSize.height}"
                refreshDiagnostics()
            }
        }

        override fun onRenderedFirstFrame() {
            firstFrameRendered = true
            refreshDiagnostics()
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

            playbackStatus.value = "Gagal memainkan"
            playbackError.value = message

            if (causes.isNotEmpty()) {
                errorDetailDiagnostic = "Butiran teknikal:\n" + causes.distinct().joinToString("\n")
                refreshDiagnostics()
            }

            appContext?.let {
                Toast.makeText(it, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun buildHeaders(channel: M3uChannel, pipeHeaders: Map<String, String>): Map<String, String> {
        val headers = mutableMapOf<String, String>()

        pipeHeaders.forEach { (key, value) ->
            if (key.isNotBlank() && value.isNotBlank()) {
                headers[key.trim()] = value.trim()
            }
        }
        channel.customHeaders.forEach { (key, value) ->
            if (key.isNotBlank() && value.isNotBlank()) {
                headers[key.trim()] = value.trim()
            }
        }
        if (channel.userAgent.isNotBlank()) {
            headers["User-Agent"] = channel.userAgent.trim()
        }
        if (channel.referer.isNotBlank()) {
            headers["Referer"] = channel.referer.trim()
        }
        return headers
    }

    private fun createHttpFactory(headers: Map<String, String>): DefaultHttpDataSource.Factory {
        val factory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000)
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(headers)

        val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
        if (!ua.isNullOrBlank()) {
            factory.setUserAgent(ua)
        }
        return factory
    }

    fun getPlayer(context: Context): ExoPlayer {
        if (player == null) {
            appContext = context.applicationContext
            val factory = createHttpFactory(activeHeaders)
            httpFactory = factory

            val dataSourceFactory = DefaultDataSource.Factory(appContext!!, factory)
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
            val (url, pipeHeaders) = splitPipeUrlAndHeaders(channel.url)
            if (
                !url.startsWith("http://", true) &&
                !url.startsWith("https://", true) &&
                !url.startsWith("file://", true) &&
                !url.startsWith("content://", true)
            ) {
                playbackStatus.value = "URI tidak sah"
                playbackError.value = "URI mesti bermula dengan http://, https://, file:// atau content://"
                return
            }

            playbackError.value = ""
            videoMetaDiagnostic = ""
            firstFrameRendered = false
            errorDetailDiagnostic = ""
            baseTrackDiagnostic = "Sedang mengesan format audio/stream..."
            activeDrmDiagnostic = buildDrmDiagnostic(channel)
            refreshDiagnostics()
            playbackStatus.value = "Sedang menyediakan..."

            activeHeaders = buildHeaders(channel, pipeHeaders)
            val factory = createHttpFactory(activeHeaders)
            httpFactory = factory

            val (mediaItem, customSessionManager) = buildMediaItemAndSessionManager(
                url = url,
                channel = channel,
                headers = activeHeaders
            )

            val exoPlayer = getPlayer(context)
            exoPlayer.stop()
            exoPlayer.clearMediaItems()

            val dataSourceFactory = DefaultDataSource.Factory(
                context.applicationContext,
                factory
            )

            val mediaSource = if (customSessionManager != null) {
                DefaultMediaSourceFactory(dataSourceFactory)
                    .setDrmSessionManagerProvider { customSessionManager }
                    .createMediaSource(mediaItem)
            } else {
                DefaultMediaSourceFactory(dataSourceFactory)
                    .createMediaSource(mediaItem)
            }

            exoPlayer.setMediaSource(mediaSource)
            exoPlayer.prepare()
            exoPlayer.play()
        } catch (e: Exception) {
            val message = e.message ?: "Ralat tidak diketahui"
            playbackStatus.value = "Gagal memainkan"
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
        baseTrackDiagnostic = ""
        videoMetaDiagnostic = ""
        firstFrameRendered = false
        errorDetailDiagnostic = ""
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
        baseTrackDiagnostic = ""
        videoMetaDiagnostic = ""
        firstFrameRendered = false
        errorDetailDiagnostic = ""
        playbackStatus.value = "Pemain sedia"
        playbackError.value = ""
        playbackDiagnostics.value = "Belum ada maklumat trek."
    }
}
