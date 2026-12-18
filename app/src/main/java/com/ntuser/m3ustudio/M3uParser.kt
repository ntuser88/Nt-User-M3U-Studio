
package com.ntuser.m3ustudio

import org.json.JSONObject

object M3uParser {

    private val attributeRegexes = mapOf(
        "tvg-id" to Regex("""(?:^|\s)tvg-id\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s]+))""", RegexOption.IGNORE_CASE),
        "tvg-logo" to Regex("""(?:^|\s)tvg-logo\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s]+))""", RegexOption.IGNORE_CASE),
        "group-title" to Regex("""(?:^|\s)group-title\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s]+))""", RegexOption.IGNORE_CASE)
    )

    private val extHttpHeaderRegex = Regex(""" "([^"]+)"\s*:\s*"([^"]*)" """.trim())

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
        val drmHeaders = linkedMapOf<String, String>()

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
            drmHeaders.clear()
        }

        fun saveChannel() {
            if (url.isNotBlank()) {
                channels.add(
                    M3uChannel(
                        name = name.ifBlank { "Unknown Channel" }.trim(),
                        url = url.trim(),
                        category = category.ifBlank { "Uncategorized" }.trim(),
                        logo = logo.trim(),
                        tvgId = tvgId.trim(),
                        userAgent = userAgent.trim(),
                        referer = referer.trim(),
                        customHeaders = customHeaders.toMap(),
                        drmLicenseType = drmLicenseType.trim(),
                        drmLicenseKey = drmLicenseKey.trim(),
                        drmHeaders = drmHeaders.toMap()
                    )
                )
            }
            resetChannel()
        }

        fun getAttribute(attributes: String, attribute: String): String {
            val regex = attributeRegexes[attribute] ?: return ""
            val match = regex.find(attributes) ?: return ""

            return match.groupValues.drop(1)
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()
        }

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isBlank()) continue

            when {
                line.startsWith("#EXTINF:", true) -> {
                    if (url.isNotBlank()) saveChannel()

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

                    tvgId = getAttribute(attributes, "tvg-id")
                    logo = getAttribute(attributes, "tvg-logo")
                    category = getAttribute(attributes, "group-title")
                        .ifBlank { "Uncategorized" }
                }

                line.startsWith("#EXTVLCOPT:", true) -> {
                    val option = line.substringAfter(":", "")
                    val key = option.substringBefore("=").trim().lowercase()
                    val value = option.substringAfter("=", "").trim()

                    when (key) {
                        "http-user-agent",
                        "http-useragent" -> userAgent = value

                        "http-referrer",
                        "http-referer" -> referer = value

                        "http-header" -> {
                            val headerName = value.substringBefore(":").trim()
                            val headerValue = value.substringAfter(":", "").trim()
                            if (headerName.isNotBlank()) {
                                customHeaders[headerName] = headerValue
                            }
                        }
                    }
                }

                line.startsWith("#KODIPROP:", true) -> {
                    val property = line.substringAfter(":", "")
                    val key = property.substringBefore("=").trim()
                    val value = property.substringAfter("=", "").trim()

                    when {
                        key.endsWith("license_type", true) ->
                            drmLicenseType = value

                        key.endsWith("license_key", true) ->
                            drmLicenseKey = value
                    }
                }

                line.startsWith("#EXTHTTP:", true) -> {
                    val headerText = line.substringAfter(":", "")
                    extHttpHeaderRegex.findAll(headerText).forEach { match ->
                        val headerName = match.groupValues[1]
                        val headerValue = match.groupValues[2]

                        when (headerName.lowercase()) {
                            "user-agent" -> userAgent = headerValue
                            "referer", "referrer" -> referer = headerValue
                            else -> customHeaders[headerName] = headerValue
                        }
                    }
                }

                line.startsWith("#EXTDRMHTTP:", true) -> {
                    val headerText = line.substringAfter(":", "")
                    extHttpHeaderRegex.findAll(headerText).forEach { match ->
                        drmHeaders[match.groupValues[1]] = match.groupValues[2]
                    }
                }

                line.startsWith("#") -> {
                    // Abaikan arahan M3U lain.
                }

                line.startsWith("http://", true) ||
                line.startsWith("https://", true) ||
                line.startsWith("file://", true) ||
                line.startsWith("content://", true) -> {
                    // Simpan saluran apabila #EXTINF seterusnya ditemui atau di hujung fail.
                    // Ini membolehkan arahan seperti #EXTVLCOPT yang diletakkan selepas URL
                    // masih dikaitkan dengan saluran yang betul.
                    url = line
                }
            }
        }

        if (url.isNotBlank()) saveChannel()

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

            channel.customHeaders.forEach { (key, value) ->
                if (key.isNotBlank() && value.isNotBlank()) {
                    output.appendLine(
                        "#EXTVLCOPT:http-header=$key: $value"
                    )
                }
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

            if (channel.drmHeaders.isNotEmpty()) {
                val json = JSONObject()
                channel.drmHeaders.forEach { (key, value) ->
                    json.put(key, value)
                }

                output.appendLine("#EXTDRMHTTP:$json")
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
