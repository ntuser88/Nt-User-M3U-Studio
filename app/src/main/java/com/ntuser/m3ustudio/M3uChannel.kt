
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
}
