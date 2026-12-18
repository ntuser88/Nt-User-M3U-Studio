package com.ntuser.m3ustudio

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DefaultDrmSessionManagerProvider
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import org.json.JSONObject
import java.util.UUID

@UnstableApi
object M3uPlayer {

    private var player: ExoPlayer? = null
    private var multiViewPlayer: ExoPlayer? = null
    private var appContext: Context? = null
    private var mediaHttpFactory: DefaultHttpDataSource.Factory? = null
    private var drmHttpFactory: DefaultHttpDataSource.Factory? = null

    private var activeMediaHeaders: Map<String, String> = emptyMap()
    private var activeDrmHeaders: Map<String, String> = emptyMap()
    private var activeDrmDiagnostic = ""
    private var baseTrackDiagnostic = ""
    private var videoMetaDiagnostic = ""
    private var firstFrameRendered = false
    private var errorDetailDiagnostic = ""

    val playbackStatus = mutableStateOf("Pemain sedia")
    val playbackError = mutableStateOf("")
    val playbackDiagnostics = mutableStateOf("Belum ada maklumat trek.")

    // ---------------------------------------------------------
    // DIAGNOSTIK
    // ---------------------------------------------------------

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

    private fun httpStatusDescription(code: Int): String {
        return when (code) {
            400 -> "Permintaan tidak sah. Pelayan tidak dapat memproses permintaan."
            401 -> "Pengesahan diperlukan. Akses tidak disahkan oleh pelayan."
            402 -> "Akses memerlukan kebenaran atau pembayaran tertentu."
            403 -> "Akses ditolak oleh pelayan. Sebab khusus perlu disahkan dengan penyedia kandungan."
            404 -> "Sumber tidak ditemui. Alamat atau kandungan mungkin tidak tersedia."
            405 -> "Kaedah permintaan tidak dibenarkan oleh pelayan."
            406 -> "Format kandungan yang diminta tidak diterima oleh pelayan."
            408 -> "Permintaan tamat masa ketika menunggu pelayan."
            409 -> "Permintaan bercanggah dengan keadaan semasa sumber."
            410 -> "Sumber telah dikeluarkan atau tidak lagi tersedia."
            412 -> "Syarat permintaan tidak dipenuhi oleh pelayan."
            413 -> "Permintaan terlalu besar untuk diproses."
            414 -> "Alamat permintaan terlalu panjang."
            415 -> "Format media atau permintaan tidak disokong oleh pelayan."
            416 -> "Julat data yang diminta tidak tersedia."
            422 -> "Pelayan tidak dapat memproses kandungan permintaan."
            423 -> "Sumber sedang dikunci."
            429 -> "Terlalu banyak permintaan. Cuba semula kemudian."
            500 -> "Ralat dalaman pelayan."
            501 -> "Fungsi yang diminta tidak disokong oleh pelayan."
            502 -> "Gateway menerima respons yang tidak sah daripada pelayan lain."
            503 -> "Perkhidmatan sementara tidak tersedia."
            504 -> "Gateway tamat masa ketika menunggu pelayan."
            else -> when (code) {
                in 400..499 -> "Ralat permintaan atau akses. Pelayan menolak permintaan."
                in 500..599 -> "Ralat pada pelayan atau perkhidmatan berkaitan."
                else -> "Pelayan memberikan kod respons HTTP $code."
            }
        }
    }

    private fun identifyHttpResource(uri: Uri?): String {
        val path = uri?.lastPathSegment?.lowercase().orEmpty()
        return when {
            "license" in path -> "Pelayan lesen DRM"
            path.endsWith(".mpd") -> "Manifest DASH"
            path.endsWith(".m3u8") -> "Playlist HLS"
            path.endsWith(".m4s") ||
                path.endsWith(".mp4") ||
                path.endsWith(".ts") -> "Segmen media"
            else -> "Sumber media atau lesen (jenis tidak dapat dipastikan)"
        }
    }

    // ---------------------------------------------------------
    // DRM
    // ---------------------------------------------------------

    private fun resolveDrmUuid(licenseType: String): UUID? {
        val normalized = licenseType.trim().lowercase()
        return when {
            normalized.isBlank() -> null
            "widevine" in normalized -> C.WIDEVINE_UUID
            "clearkey" in normalized || "clear_key" in normalized || "clear-key" in normalized ->
                C.CLEARKEY_UUID
            "playready" in normalized -> C.PLAYREADY_UUID
            else -> null
        }
    }

    private fun cleanHex(value: String): String {
        val trimmed = value.trim().replace("-", "")
        return if (trimmed.startsWith("0x", ignoreCase = true)) {
            trimmed.substring(2)
        } else {
            trimmed
        }
    }

    private fun isValidHex32(value: String): Boolean {
        val clean = cleanHex(value)
        return clean.length == 32 && clean.all {
            it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F'
        }
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = cleanHex(hex).lowercase()
        return clean.chunked(2)
            .map { it.toInt(16).toByte() }
            .toByteArray()
    }

    private fun bytesToBase64Url(bytes: ByteArray): String {
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
    }

    private fun hexToBase64Url(hex: String): String {
        return bytesToBase64Url(hexToBytes(hex))
    }

    private fun decodeBase64Any(input: String): ByteArray? {
        val clean = input.trim()
            .replace('-', '+')
            .replace('_', '/')

        val padded = when (clean.length % 4) {
            2 -> "$clean=="
            3 -> "$clean="
            else -> clean
        }

        return try {
            Base64.decode(padded, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun normalizeKeyComponentToB64Url(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return when {
            isValidHex32(trimmed) -> hexToBase64Url(trimmed)
            else -> decodeBase64Any(trimmed)
                ?.takeIf { it.isNotEmpty() }
                ?.let(::bytesToBase64Url)
        }
    }

    private fun parseClearKeyPairsB64Url(
        rawKey: String
    ): List<Pair<String, String>> {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return emptyList()

        if (trimmed.startsWith("{")) {
            try {
                val obj = JSONObject(trimmed)
                val keysArr = obj.optJSONArray("keys")
                if (keysArr != null && keysArr.length() > 0) {
                    val jsonPairs = mutableListOf<Pair<String, String>>()
                    for (i in 0 until keysArr.length()) {
                        val item = keysArr.optJSONObject(i) ?: continue
                        val kidB64 = normalizeKeyComponentToB64Url(item.optString("kid", ""))
                        val keyB64 = normalizeKeyComponentToB64Url(item.optString("k", ""))
                        if (kidB64 != null && keyB64 != null) {
                            jsonPairs.add(kidB64 to keyB64)
                        }
                    }
                    if (jsonPairs.isNotEmpty()) return jsonPairs
                }
            } catch (_: Exception) {
            }
        }

        return trimmed.split(",", ";", "\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { entry ->
                val parts = entry.split(":")
                if (parts.size != 2) return@mapNotNull null

                val kidB64 = normalizeKeyComponentToB64Url(parts[0])
                val keyB64 = normalizeKeyComponentToB64Url(parts[1])

                if (kidB64 != null && keyB64 != null) {
                    kidB64 to keyB64
                } else {
                    null
                }
            }
    }

    private fun buildClearKeyJsonFromB64Pairs(
        pairs: List<Pair<String, String>>
    ): ByteArray {
        val keysJson = pairs.joinToString(",") { (kidB64, keyB64) ->
            """{"kty":"oct","k":"$keyB64","kid":"$kidB64"}"""
        }
        val json = """{"keys":[$keysJson],"type":"temporary"}"""
        return json.toByteArray(Charsets.UTF_8)
    }

    // ---------------------------------------------------------
    // URL DAN HEADER
    // ---------------------------------------------------------

    private fun splitPipeUrlAndHeaders(
        rawUrl: String
    ): Pair<String, Map<String, String>> {
        val pipeIndex = rawUrl.indexOf('|')
        if (pipeIndex < 0) {
            return rawUrl.trim() to emptyMap()
        }

        val cleanUrl = rawUrl.substring(0, pipeIndex).trim()
        val rawParams = rawUrl.substring(pipeIndex + 1).trim()
        if (rawParams.isEmpty()) {
            return cleanUrl to emptyMap()
        }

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

    private fun isLicenseServerUrl(value: String): Boolean {
        return value.startsWith("http://", true) ||
            value.startsWith("https://", true)
    }

    // Saluran yang diketahui boleh menyebabkan crash pada sesetengah peranti.
    // Tolak sebelum ExoPlayer menerima sumber media tersebut.
    private fun isKnownUnstableChannel(channel: M3uChannel, url: String): Boolean {
        val name = channel.name.trim().lowercase()
        val source = url.lowercase()
        return name == "history us" ||
            name == "nat geo sharks" ||
            "corus-history.isml" in source ||
            "c9sshqw4lf" in source
    }

    private fun rejectKnownUnstableChannel(
        context: Context,
        channel: M3uChannel,
        url: String
    ): Boolean {
        if (!isKnownUnstableChannel(channel, url)) return false

        val message = "Saluran ini ditandakan bermasalah dan tidak dimainkan untuk melindungi kestabilan aplikasi."
        playbackStatus.value = "Saluran disekat"
        playbackError.value = message
        errorDetailDiagnostic = "Main balik tidak dimulakan. Saluran ini berada dalam senarai sumber tidak stabil."
        refreshDiagnostics()
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        return true
    }

    // ---------------------------------------------------------
    // DIAGNOSTIK DRM
    // ---------------------------------------------------------

    private fun buildDrmDiagnostic(channel: M3uChannel): String {
        if (channel.drmLicenseType.isBlank() && !channel.drmLicenseKeyPresent) {
            return "Maklumat DRM: Tiada arahan DRM dikesan."
        }

        val keyValue = channel.drmLicenseKey.trim()
        val pairs = if (keyValue.isNotBlank() && !isLicenseServerUrl(keyValue)) {
            parseClearKeyPairsB64Url(keyValue)
        } else {
            emptyList()
        }

        val keyModeText = when {
            keyValue.isBlank() -> "Tiada nilai kunci"
            isLicenseServerUrl(keyValue) -> "URI pelayan lesen dikesan (alamat dirahsiakan)"
            pairs.isNotEmpty() -> "${pairs.size} pasangan ClearKey dalam format yang boleh dibaca"
            else -> "Format kunci tidak dapat dikenal pasti"
        }

        return buildString {
            append("PENGESANAN DRM\n")
            append("Jenis lesen: ")
            append(channel.drmLicenseType.ifBlank { "Tidak dinyatakan" })
            append("\nKehadiran maklumat kunci: ")
            append(
                if (channel.drmLicenseKeyPresent || keyValue.isNotBlank()) {
                    "Dikesan"
                } else {
                    "Tidak dikesan"
                }
            )
            append("\nMod kunci: ")
            append(keyModeText)
            append("\nNota: Pengesanan format tidak mengesahkan kesahihan lesen.")
        }
    }

    // ---------------------------------------------------------
    // MEDIA ITEM DAN DRM PROVIDER
    // ---------------------------------------------------------

    private data class PreparedDrmTarget(
        val mediaItem: MediaItem,
        val localClearKeySessionManager: DrmSessionManager?
    )

    private fun prepareDrmTarget(
        url: String,
        channel: M3uChannel,
        drmHeaders: Map<String, String>
    ): PreparedDrmTarget {
        val keyValue = channel.drmLicenseKey.trim()
        val clearKeyPairs = if (keyValue.isNotBlank() && !isLicenseServerUrl(keyValue)) {
            parseClearKeyPairsB64Url(keyValue)
        } else {
            emptyList()
        }

        val uuid = resolveDrmUuid(channel.drmLicenseType)
            ?: if (clearKeyPairs.isNotEmpty()) C.CLEARKEY_UUID else null

        if (uuid == null && keyValue.isBlank()) {
            return PreparedDrmTarget(
                mediaItem = MediaItem.fromUri(url),
                localClearKeySessionManager = null
            )
        }

        // 1. ClearKey tempatan (pasangan kid:key / JWK)
        if (uuid == C.CLEARKEY_UUID && clearKeyPairs.isNotEmpty()) {
            val callback = LocalMediaDrmCallback(
                buildClearKeyJsonFromB64Pairs(clearKeyPairs)
            )
            val sessionManager = DefaultDrmSessionManager.Builder()
                .setPlayClearSamplesWithoutKeys(false)
                .setMultiSession(true)
                .setUuidAndExoMediaDrmProvider(
                    C.CLEARKEY_UUID,
                    FrameworkMediaDrm.DEFAULT_PROVIDER
                )
                .build(callback)

            val mediaItem = MediaItem.Builder()
                .setUri(url)
                .setDrmConfiguration(
                    MediaItem.DrmConfiguration.Builder(C.CLEARKEY_UUID)
                        .setMultiSession(true)
                        .build()
                )
                .build()

            return PreparedDrmTarget(
                mediaItem = mediaItem,
                localClearKeySessionManager = sessionManager
            )
        }

        // 2. Pelayan lesen jauh (Widevine / PlayReady / ClearKey URI)
        val targetUuid = uuid ?: C.WIDEVINE_UUID
        val drmBuilder = MediaItem.DrmConfiguration.Builder(targetUuid)
            .setMultiSession(true)

        if (isLicenseServerUrl(keyValue)) {
            drmBuilder.setLicenseUri(keyValue)
            if (drmHeaders.isNotEmpty()) {
                drmBuilder.setLicenseRequestHeaders(drmHeaders)
            }
        }

        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setDrmConfiguration(drmBuilder.build())
            .build()

        return PreparedDrmTarget(
            mediaItem = mediaItem,
            localClearKeySessionManager = null
        )
    }

    // ---------------------------------------------------------
    // PENGESANAN TREK
    // ---------------------------------------------------------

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
                val codec = format.codecs ?: format.sampleMimeType ?: "Tidak diketahui"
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

    // ---------------------------------------------------------
    // PENGELASAN RALAT
    // ---------------------------------------------------------

    private fun classifyPlaybackError(
        error: PlaybackException,
        causes: List<String>
    ): String {
        val allText = (
            error.errorCodeName + " " +
                error.message.orEmpty() + " " +
                causes.joinToString(" ")
            ).uppercase()

        return when {
            "NO_LICENSE" in allText ||
                "LICENSE_ACQUISITION_FAILED" in allText ||
                ("LICENSE" in allText && "DRM" in allText) ->
                "Ralat DRM: Lesen tidak diperoleh atau tidak diterima oleh sistem DRM. Semak konfigurasi lesen yang sah daripada penyedia kandungan."

            "PROVISIONING" in allText && "DRM" in allText ->
                "Ralat DRM: Proses peruntukan peranti (provisioning) gagal."

            "DRM" in allText || "MediaDrm" in causes || "DrmSessionException" in causes ->
                "Ralat DRM: Sistem perlindungan kandungan gagal memproses strim."

            "DECODER" in allText || "CODEC" in allText ->
                "Ralat codec: Peranti mungkin tidak menyokong format audio atau video ini."

            causes.any { it.contains("UnknownHostException") || it.contains("ConnectException") } ->
                "Ralat rangkaian: Pelayan tidak dapat dicapai. Semak sambungan internet atau alamat pelayan."

            causes.any { it.contains("SocketTimeoutException") } ->
                "Ralat rangkaian: Sambungan mengambil masa terlalu lama dan tamat masa."

            causes.any { it.contains("SSLException") } ->
                "Ralat keselamatan SSL/TLS: Sambungan selamat dengan pelayan gagal."

            "TIMEOUT" in allText ->
                "Ralat rangkaian: Sambungan tamat masa."

            "IO_" in allText || "NETWORK" in allText ->
                "Ralat I/O rangkaian: Data tidak dapat diterima daripada sumber."

            else ->
                "Ralat ${error.errorCodeName}: Main balik gagal. Semak diagnostik."
        }
    }

    // ---------------------------------------------------------
    // PEMANTAU PEMAIN
    // ---------------------------------------------------------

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
            var httpResource = ""
            val causes = mutableListOf<String>()

            while (cause != null) {
                val causeName = cause.javaClass.simpleName
                if (causeName.isNotBlank()) {
                    causes.add(causeName)
                }

                if (cause is HttpDataSource.InvalidResponseCodeException) {
                    httpCode = cause.responseCode
                    httpResource = identifyHttpResource(cause.dataSpec.uri)
                }

                cause = cause.cause
            }

            val message = if (httpCode != null) {
                "HTTP $httpCode: ${httpStatusDescription(httpCode)}"
            } else {
                classifyPlaybackError(error, causes)
            }

            playbackStatus.value = "Gagal memainkan"
            playbackError.value = message

            errorDetailDiagnostic = buildString {
                append("DIAGNOSTIK RALAT\n")
                append("Kod ralat pemain: ")
                append(error.errorCodeName)
                append("\n")
                append(message)

                if (httpCode != null) {
                    append("\n\nMAKLUMAT HTTP")
                    append("\nKod HTTP: ")
                    append(httpCode)
                    append("\nPeringkat sumber: ")
                    append(httpResource)
                    append("\nKategori: ")
                    append(
                        when (httpCode) {
                            in 400..499 -> "Ralat permintaan atau akses"
                            in 500..599 -> "Ralat pelayan"
                            else -> "Respons HTTP lain"
                        }
                    )
                }

                if (causes.isNotEmpty()) {
                    append("\n\nKelas ralat teknikal:\n")
                    append(causes.distinct().joinToString("\n"))
                }

                append("\n\nNota keselamatan: URL penuh, token, cookie dan nilai header tidak dipaparkan.")
            }

            refreshDiagnostics()

            appContext?.let {
                Toast.makeText(it, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---------------------------------------------------------
    // HEADER
    // ---------------------------------------------------------

    private fun buildMediaHeaders(
        channel: M3uChannel,
        pipeHeaders: Map<String, String>
    ): Map<String, String> {
        val headers = linkedMapOf<String, String>()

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

    private fun buildDrmLicenseHeaders(
        channel: M3uChannel
    ): Map<String, String> {
        val headers = linkedMapOf<String, String>()

        channel.drmHeaders.forEach { (key, value) ->
            if (key.isNotBlank() && value.isNotBlank()) {
                headers[key.trim()] = value.trim()
            }
        }

        if ("User-Agent" !in headers && channel.userAgent.isNotBlank()) {
            headers["User-Agent"] = channel.userAgent.trim()
        }

        return headers
    }

    private fun createHttpFactory(
        headers: Map<String, String>
    ): DefaultHttpDataSource.Factory {
        val factory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000)
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(headers)

        val ua = headers.entries.firstOrNull {
            it.key.equals("User-Agent", ignoreCase = true)
        }?.value

        if (!ua.isNullOrBlank()) {
            factory.setUserAgent(ua)
        }

        return factory
    }

    // ---------------------------------------------------------
    // PEMAIN EXOPLAYER
    // ---------------------------------------------------------

    fun getPlayer(context: Context): ExoPlayer {
        if (player == null) {
            appContext = context.applicationContext
            val mFactory = createHttpFactory(activeMediaHeaders)
            val lFactory = createHttpFactory(activeDrmHeaders)
            mediaHttpFactory = mFactory
            drmHttpFactory = lFactory

            val dataSourceFactory = DefaultDataSource.Factory(appContext!!, mFactory)
            val drmProvider = DefaultDrmSessionManagerProvider().apply {
                setDrmHttpDataSourceFactory(lFactory)
            }
            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
                .setDrmSessionManagerProvider(drmProvider)

            // Cuba decoder alternatif jika codec utama peranti gagal dimulakan.
            // Ini membantu keserasian DASH pada peranti dengan sokongan codec terhad.
            val renderersFactory = DefaultRenderersFactory(appContext!!)
                .setEnableDecoderFallback(true)

            player = ExoPlayer.Builder(appContext!!)
                .setRenderersFactory(renderersFactory)
                .setMediaSourceFactory(mediaSourceFactory)
                .build()
                .apply {
                    repeatMode = Player.REPEAT_MODE_OFF
                    addListener(errorListener)
                }
        }
        return player!!
    }

    // ---------------------------------------------------------
    // MAIN SALURAN
    // ---------------------------------------------------------

    fun play(
        context: Context,
        channel: M3uChannel
    ) {
        try {
            val (url, pipeHeaders) = splitPipeUrlAndHeaders(channel.url)

            if (
                !url.startsWith("http://", true) &&
                !url.startsWith("https://", true) &&
                !url.startsWith("file://", true) &&
                !url.startsWith("content://", true)
            ) {
                playbackStatus.value = "URI tidak sah"
                playbackError.value =
                    "URI mesti bermula dengan http://, https://, file:// atau content://"
                return
            }

            if (rejectKnownUnstableChannel(context, channel, url)) return

            playbackError.value = ""
            videoMetaDiagnostic = ""
            firstFrameRendered = false
            errorDetailDiagnostic = ""
            baseTrackDiagnostic = "Sedang mengesan format audio/stream..."
            activeDrmDiagnostic = buildDrmDiagnostic(channel)
            refreshDiagnostics()
            playbackStatus.value = "Sedang menyediakan..."

            activeMediaHeaders = buildMediaHeaders(channel, pipeHeaders)
            activeDrmHeaders = buildDrmLicenseHeaders(channel)

            val mFactory = createHttpFactory(activeMediaHeaders)
            val lFactory = createHttpFactory(activeDrmHeaders)
            mediaHttpFactory = mFactory
            drmHttpFactory = lFactory

            val exoPlayer = getPlayer(context)
            val dataSourceFactory = DefaultDataSource.Factory(context.applicationContext, mFactory)
            val defaultDrmProvider = DefaultDrmSessionManagerProvider().apply {
                setDrmHttpDataSourceFactory(lFactory)
            }

            val prepared = prepareDrmTarget(
                url = url,
                channel = channel,
                drmHeaders = activeDrmHeaders
            )

            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory).apply {
                if (prepared.localClearKeySessionManager != null) {
                    setDrmSessionManagerProvider { prepared.localClearKeySessionManager }
                } else {
                    setDrmSessionManagerProvider(defaultDrmProvider)
                }
            }

            val mediaItemWithMetadata = prepared.mediaItem.buildUpon()
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(channel.name)
                        .setArtist("NT-User M3U Studio")
                        .build()
                )
                .build()
            val mediaSource = mediaSourceFactory.createMediaSource(mediaItemWithMetadata)

            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.setMediaSource(mediaSource)
            exoPlayer.prepare()
            exoPlayer.play()

        } catch (_: Exception) {
            try {
                player?.stop()
                player?.clearMediaItems()
            } catch (_: Exception) {
            }

            val message =
                "Pemain gagal menyediakan saluran. Semak URL, rangkaian dan konfigurasi akses yang dibenarkan."

            playbackStatus.value = "Gagal memainkan"
            playbackError.value = message

            errorDetailDiagnostic = buildString {
                append("DIAGNOSTIK RALAT\n")
                append("Jenis ralat: Persediaan pemain gagal")
                append("\n")
                append("Mesej: Maklumat teknikal terperinci dirahsiakan untuk keselamatan.")
            }

            refreshDiagnostics()

            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    // ---------------------------------------------------------
    // PEMAIN KEDUA UNTUK MOD MULTI-VIEW
    // ---------------------------------------------------------

    fun getMultiViewPlayer(context: Context): ExoPlayer {
        if (multiViewPlayer == null) {
            val app = context.applicationContext
            val httpFactory = createHttpFactory(emptyMap())
            val dataSourceFactory = DefaultDataSource.Factory(app, httpFactory)
            val drmProvider = DefaultDrmSessionManagerProvider().apply {
                setDrmHttpDataSourceFactory(httpFactory)
            }
            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
                .setDrmSessionManagerProvider(drmProvider)

            // Gunakan fallback decoder yang sama untuk pemain kedua.
            val renderersFactory = DefaultRenderersFactory(app)
                .setEnableDecoderFallback(true)

            multiViewPlayer = ExoPlayer.Builder(app)
                .setRenderersFactory(renderersFactory)
                .setMediaSourceFactory(mediaSourceFactory)
                .build()
                .apply {
                    repeatMode = Player.REPEAT_MODE_OFF
                    volume = 0f
                    trackSelectionParameters = trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        .build()
                }
        }
        return multiViewPlayer!!
    }

    fun playMultiView(context: Context, channel: M3uChannel) {
        try {
            val (url, pipeHeaders) = splitPipeUrlAndHeaders(channel.url)
            if (
                !url.startsWith("http://", true) &&
                !url.startsWith("https://", true) &&
                !url.startsWith("file://", true) &&
                !url.startsWith("content://", true)
            ) {
                Toast.makeText(context, "URI saluran kedua tidak sah", Toast.LENGTH_SHORT).show()
                return
            }

            if (rejectKnownUnstableChannel(context, channel, url)) return

            val mediaHeaders = buildMediaHeaders(channel, pipeHeaders)
            val drmHeaders = buildDrmLicenseHeaders(channel)
            val mediaHttp = createHttpFactory(mediaHeaders)
            val drmHttp = createHttpFactory(drmHeaders)
            val dataSourceFactory = DefaultDataSource.Factory(context.applicationContext, mediaHttp)
            val drmProvider = DefaultDrmSessionManagerProvider().apply {
                setDrmHttpDataSourceFactory(drmHttp)
            }
            val prepared = prepareDrmTarget(url, channel, drmHeaders)
            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory).apply {
                if (prepared.localClearKeySessionManager != null) {
                    setDrmSessionManagerProvider { prepared.localClearKeySessionManager }
                } else {
                    setDrmSessionManagerProvider(drmProvider)
                }
            }
            val mediaItem = prepared.mediaItem.buildUpon()
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(channel.name)
                        .setArtist("NT-User M3U Studio • Multi-View")
                        .build()
                )
                .build()

            val secondPlayer = getMultiViewPlayer(context)
            secondPlayer.volume = 0f
            secondPlayer.trackSelectionParameters =
                secondPlayer.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .build()
            secondPlayer.stop()
            secondPlayer.clearMediaItems()
            secondPlayer.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem))
            secondPlayer.prepare()
            secondPlayer.play()
        } catch (_: Exception) {
            Toast.makeText(
                context,
                "Pemain kedua gagal menyediakan saluran.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun stopMultiView() {
        try {
            multiViewPlayer?.stop()
            multiViewPlayer?.clearMediaItems()
        } catch (_: Exception) {
        }
    }

    // ---------------------------------------------------------
    // KAWALAN PEMAIN
    // ---------------------------------------------------------

    fun pause() {
        player?.pause()
        multiViewPlayer?.pause()
    }

    fun stop() {
        stopMultiView()
        try {
            player?.stop()
            player?.clearMediaItems()
        } catch (_: Exception) {
        }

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
        try {
            multiViewPlayer?.stop()
            multiViewPlayer?.clearMediaItems()
            multiViewPlayer?.release()
        } catch (_: Exception) {
        }
        multiViewPlayer = null
        try {
            player?.stop()
            player?.clearMediaItems()
            player?.removeListener(errorListener)
            player?.release()
        } catch (_: Exception) {
        }

        player = null
        mediaHttpFactory = null
        drmHttpFactory = null
        appContext = null
        activeMediaHeaders = emptyMap()
        activeDrmHeaders = emptyMap()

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
