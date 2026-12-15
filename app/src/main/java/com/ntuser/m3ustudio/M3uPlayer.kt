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

        val
