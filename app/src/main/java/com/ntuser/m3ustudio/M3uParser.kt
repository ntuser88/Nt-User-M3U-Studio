package com.ntuser.m3ustudio

data class M3uChannel(
    val name: String,
    val url: String,
    val category: String = "Uncategorized",
    val logo: String = "",
    val tvgId: String = "",
    val userAgent: String = "",
    val referer: String = "",
    val customHeaders: Map<String, String> = emptyMap(),

    // Maklumat DRM sahaja. Nilai kunci tidak disimpan.
    val drmLicenseType: String = "",
    val drmLicenseKeyPresent: Boolean = false
)

object M3uParser {

    private data class ChannelBuilder(
        var name: String = "",
        var url: String = "",
        var category: String = "Uncategorized",
        var logo: String = "",
        var tvgId: String = "",
        var userAgent: String = "",
        var referer: String = "",
        var drmLicenseType: String = "",
        var drmLicenseKeyPresent: Boolean = false
    ) {
        fun build(): M3uChannel? {
            if (url.isBlank()) return null

            return M3uChannel(
                name = name.ifBlank { "Unknown Channel" },
                url = url,
                category = category,
                logo = logo,
                tvgId = tvgId,
                userAgent = userAgent,
                referer = referer,
                drmLicenseType = drmLicenseType,
                drmLicenseKeyPresent = drmLicenseKeyPresent
            )
        }
    }

    fun parse(content: String): List<M3uChannel> {

        val channels = mutableListOf<M3uChannel>()
        var current: ChannelBuilder? = null

        fun saveCurrent() {
            current?.build()?.let { channels.add(it) }
        }

        content.lineSequence().forEach { raw ->

            val line = raw.trim()

            if (line.isBlank()) return@forEach

            when {
                line.startsWith("#EXTINF", true) -> {

                    saveCurrent()

                    val channel = ChannelBuilder()

                    channel.name =
                        line.substringAfter(",", "").trim()

                    channel.category =
                        Regex("""group-title="([^"]*)"""")
                            .find(line)
                            ?.groupValues
                            ?.get(1)
                            ?: "Uncategorized"

                    channel.logo =
                        Regex("""tvg-logo="([^"]*)"""")
                            .find(line)
                            ?.groupValues
                            ?.get(1)
                            ?: ""

                    channel.tvgId =
                        Regex("""tvg-id="([^"]*)"""")
                            .find(line)
                            ?.groupValues
                            ?.get(1)
                            ?: ""

                    current = channel
                }

                line.startsWith("#EXTVLCOPT:", true) -> {

                    val channel = current ?: return@forEach
                    val option = line.substringAfter(":")
                    val key = option.substringBefore("=")
                        .trim()
                        .lowercase()

                    val value = option.substringAfter("=", "").trim()

                    when (key) {
                        "http-user-agent" ->
                            channel.userAgent = value

                        "http-referrer",
                        "http-referer" ->
                            channel.referer = value
                    }
                }

                line.startsWith("#KODIPROP:", true) -> {

                    val channel = current ?: return@forEach
                    val property = line.substringAfter(":").trim()

                    val key = property.substringBefore("=")
                        .trim()
                        .lowercase()

                    val value = property.substringAfter("=", "").trim()

                    when {
                        key.endsWith("license_type") -> {
                            channel.drmLicenseType = value
                        }

                        key.endsWith("license_key") -> {
                            // Hanya rekod kewujudan kunci.
                            // Nilai kunci tidak disimpan.
                            channel.drmLicenseKeyPresent =
                                value.isNotBlank()
                        }
                    }
                }

                line.startsWith("http://", true) ||
                line.startsWith("https://", true) -> {

                    val channel = current ?: return@forEach
                    channel.url = line
                }
            }
        }

        saveCurrent()

        return channels
    }

    fun generate(channels: List<M3uChannel>): String {

        val result = StringBuilder()

        result.appendLine("#EXTM3U")

        channels.forEach { channel ->

            result.append("#EXTINF:-1")

            if (channel.tvgId.isNotBlank()) {
                result.append(
                    """ tvg-id="${safe(channel.tvgId)}""""
                )
            }

            if (channel.logo.isNotBlank()) {
                result.append(
                    """ tvg-logo="${safe(channel.logo)}""""
                )
            }

            result.append(
                """ group-title="${safe(channel.category)}""""
            )

            result.appendLine(",${safe(channel.name)}")

            if (channel.userAgent.isNotBlank()) {
                result.appendLine(
                    "#EXTVLCOPT:http-user-agent=${channel.userAgent}"
                )
            }

            if (channel.referer.isNotBlank()) {
                result.appendLine(
                    "#EXTVLCOPT:http-referrer=${channel.referer}"
                )
            }

            result.appendLine(channel.url)

            if (channel.drmLicenseType.isNotBlank()) {
                result.appendLine(
                    "#KODIPROP:inputstream.adaptive.license_type=" +
                        channel.drmLicenseType
                )
            }

            if (channel.drmLicenseKeyPresent) {
                result.appendLine(
                    "#NTUSER:DRM_LICENSE_KEY_NOT_EXPORTED=1"
                )
            }
        }

        return result.toString()
    }

    fun merge(
        playlists: List<List<M3uChannel>>
    ): List<M3uChannel> {

        return playlists
            .flatten()
            .distinctBy { it.url }
    }

    fun removeDuplicates(
        channels: List<M3uChannel>
    ): List<M3uChannel> {

        return channels.distinctBy { it.url }
    }

    private fun safe(value: String): String {
        return value.replace("\"", "'")
    }
                              }
