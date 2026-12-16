
package com.ntuser.m3ustudio

object M3uParser {

    fun parse(content: String): List<M3uChannel> {
        val channels = mutableListOf<M3uChannel>()

        var name = ""
        var url = ""
        var category = "Uncategorized"
        var logo = ""
        var tvgId = ""
        var userAgent = ""
        var referer = ""
        var drmLicenseType = ""
        var drmLicenseKey = ""

        val customHeaders = linkedMapOf<String, String>()

        fun resetChannel() {
            name = ""
            url = ""
            category = "Uncategorized"
            logo = ""
            tvgId = ""
            userAgent = ""
            referer = ""
            drmLicenseType = ""
            drmLicenseKey = ""
            customHeaders.clear()
        }

        fun saveChannel() {
            if (name.isNotBlank() && url.isNotBlank()) {
                channels.add(
                    M3uChannel(
                        name = name.trim(),
                        url = url.trim(),
                        category = category.trim()
                            .ifBlank { "Uncategorized" },
                        logo = logo.trim(),
                        tvgId = tvgId.trim(),
                        userAgent = userAgent.trim(),
                        referer = referer.trim(),
                        customHeaders = customHeaders.toMap(),
                        drmLicenseType = drmLicenseType.trim(),
                        drmLicenseKey = drmLicenseKey.trim()
                    )
                )
            }

            resetChannel()
        }

        for (rawLine in content.lines()) {
            val line = rawLine.trim()

            if (line.isBlank()) continue

            when {
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    if (name.isNotBlank() || url.isNotBlank()) {
                        saveChannel()
                    }

                    val info = line.substringAfter("#EXTINF:", "")

                    val commaIndex = info.indexOf(',')

                    val attributes = if (commaIndex >= 0) {
                        info.substring(0, commaIndex)
                    } else {
                        info
                    }

                    name = if (commaIndex >= 0) {
                        info.substring(commaIndex + 1).trim()
                    } else {
                        "Unknown Channel"
                    }

                    fun getAttribute(attribute: String): String {
                        val regex = Regex(
                            """(?:^|\s)$attribute\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s]+))""",
                            RegexOption.IGNORE_CASE
                        )

                        val match = regex.find(attributes) ?: return ""

                        return match.groupValues
                            .drop(1)
                            .firstOrNull { it.isNotEmpty() }
                            .orEmpty()
                    }

                    tvgId = getAttribute("tvg-id")
                    logo = getAttribute("tvg-logo")

                    category = getAttribute("group-title")
                        .ifBlank { "Uncategorized" }
                }

                line.startsWith(
                    "#EXTVLCOPT:",
                    ignoreCase = true
                ) -> {
                    val option = line.substringAfter(":", "")

                    val key = option.substringBefore("=")
                        .trim()
                        .lowercase()

                    val value = option.substringAfter("=", "").trim()

                    when (key) {
                        "http-user-agent",
                        "http-useragent" -> {
                            userAgent = value
                        }

                        "http-referrer",
                        "http-referer" -> {
                            referer = value
                        }

                        "http-header" -> {
                            val headerName = value.substringBefore(":").trim()
                            val headerValue = value.substringAfter(":", "").trim()

                            if (headerName.isNotBlank()) {
                                customHeaders[headerName] = headerValue
                            }
                        }
                    }
                }

                line.startsWith(
                    "#KODIPROP:",
                    ignoreCase = true
                ) -> {
                    val property = line.substringAfter(":", "")
                    val key = property.substringBefore("=").trim()
                    val value = property.substringAfter("=", "").trim()

                    when {
                        key.endsWith(
                            "license_type",
                            ignoreCase = true
                        ) -> {
                            drmLicenseType = value
                        }

                        key.endsWith(
                            "license_key",
                            ignoreCase = true
                        ) -> {
                            drmLicenseKey = value
                        }
                    }
                }

                line.startsWith(
                    "#EXTHTTP:",
                    ignoreCase = true
                ) -> {
                    val headerText = line.substringAfter(":", "")

                    val headerRegex = Regex(
                        """"([^"]+)"\s*:\s*"([^"]*)""""
                    )

                    headerRegex.findAll(headerText).forEach { match ->
                        val headerName = match.groupValues[1]
                        val headerValue = match.groupValues[2]

                        when (headerName.lowercase()) {
                            "user-agent" -> userAgent = headerValue
                            "referer", "referrer" -> referer = headerValue
                            else -> customHeaders[headerName] = headerValue
                        }
                    }
                }

                line.startsWith("#") -> {
                    // Abaikan arahan M3U lain yang tidak diperlukan.
                }

                line.startsWith("http://", ignoreCase = true) ||
                line.startsWith("https://", ignoreCase = true) -> {
                    url = line
                    saveChannel()
                }
            }
        }

        if (name.isNotBlank() && url.isNotBlank()) {
            saveChannel()
        }

        return channels
    }

    fun generate(channels: List<M3uChannel>): String {
        val output = StringBuilder()

        output.appendLine("#EXTM3U")

        for (channel in channels) {
            output.append("#EXTINF:-1")

            if (channel.tvgId.isNotBlank()) {
                output.append(
                    """ tvg-id="${escapeAttribute(channel.tvgId)}""""
                )
            }

            if (channel.logo.isNotBlank()) {
                output.append(
                    """ tvg-logo="${escapeAttribute(channel.logo)}""""
                )
            }

            if (channel.category.isNotBlank()) {
                output.append(
                    """ group-title="${escapeAttribute(channel.category)}""""
                )
            }

            output.append(",")
            output.appendLine(channel.name)

            if (channel.userAgent.isNotBlank()) {
                output.appendLine(
                    "#EXTVLCOPT:http-user-agent=${channel.userAgent}"
                )
            }

            if (channel.referer.isNotBlank()) {
                output.appendLine(
                    "#EXTVLCOPT:http-referrer=${channel.referer}"
                )
            }

            for ((headerName, headerValue) in channel.customHeaders) {
                output.appendLine(
                    "#EXTVLCOPT:http-header=$headerName: $headerValue"
                )
            }

            if (channel.drmLicenseType.isNotBlank()) {
                output.appendLine(
                    "#KODIPROP:inputstream.adaptive.license_type=${channel.drmLicenseType}"
                )
            }

            if (channel.drmLicenseKey.isNotBlank()) {
                output.appendLine(
                    "#KODIPROP:inputstream.adaptive.license_key=${channel.drmLicenseKey}"
                )
            }

            output.appendLine(channel.url)
        }

        return output.toString()
    }

    private fun escapeAttribute(value: String): String {
        return value
            .replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("\n", " ")
            .replace("\r", " ")
    }
}
