
package com.ntuser.m3ustudio

import java.util.UUID

data class M3uChannel(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val category: String = "Uncategorized",
    val logo: String = "",
    val tvgId: String = "",
    val userAgent: String = "",
    val referer: String = "",
    val customHeaders: Map<String, String> = emptyMap(),
    val drmLicenseType: String = "",
    val drmLicenseKey: String = "",
    val drmHeaders: Map<String, String> = emptyMap(),
    val channelNumber: Int = 0
) {
    val drmLicenseKeyPresent: Boolean
        get() = drmLicenseKey.isNotBlank()

    val streamType: String
        get() {
            if (drmLicenseType.isNotBlank() || drmLicenseKey.isNotBlank() || drmHeaders.isNotEmpty()) {
                return "DRM"
            }
            val source = url.substringBefore('?').substringBefore('#').lowercase()
            return when {
                source.endsWith(".m3u8") -> "HLS"
                source.endsWith(".mpd") -> "DASH"
                source.startsWith("rtmp://") || source.startsWith("rtmps://") -> "RTMP"
                source.endsWith(".mp4") || source.endsWith(".m4v") -> "MP4"
                source.endsWith(".ts") -> "MPEG-TS"
                source.endsWith(".mkv") -> "MKV"
                source.endsWith(".mp3") || source.endsWith(".aac") -> "AUDIO"
                else -> "OTHER"
            }
        }
}
