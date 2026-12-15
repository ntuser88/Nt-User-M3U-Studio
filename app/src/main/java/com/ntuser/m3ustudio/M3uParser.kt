package com.ntuser.m3ustudio

import android.net.Uri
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
    val drmHeaders: Map<String, String> = emptyMap(),
    val drmLicenseType: String = "",
    val drmLicenseKey: String = ""
) {
    val drmLicenseKeyPresent: Boolean
        get() = drmLicenseKey.isNotBlank()
}

object M3uParser {

    private data class ChannelBuilder(
        var id: String = UUID.randomUUID().toString(),
        var name: String = "",
        var url: String = "",
        var category: String = "Uncategorized",
        var logo: String = "",
        var tvgId: String = "",
        var userAgent: String = "",
        var referer: String = "",
        val customHeaders: MutableMap<String, String> = linkedMapOf(),
        val drmHeaders: MutableMap<String, String> = linkedMapOf(),
        var drmLicenseType: String = "",
        var drmLicenseKey: String = ""
    ) {
        fun build(): M3uChannel? {
            val cleanUrl = url.trim()
            if (cleanUrl.isBlank()) return null

            return M3uChannel(
                id = id.ifBlank { UUID.randomUUID().toString() },
                name = name.ifBlank { "Unknown Channel" },
                url = cleanUrl,
                category = category.ifBlank { "Uncategorized" },
                logo = logo.trim(),
                tvgId = tvgId.trim(),
                userAgent = userAgent.trim(),
                referer = referer.trim(),
                customHeaders = customHeaders.toMap(),
                drmHeaders = drmHeaders.toMap(),
                drmLicenseType = drmLicenseType.trim(),
                drmLicenseKey = drmLicenseKey.trim()
            )
        }
    }

    private fun parseHeaderString(rawHeaders: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val entries = rawHeaders.split("|", "&", ";")
        for (entry in entries) {
            val trimmed = entry.trim()
            if (trimmed.isEmpty()) continue
            val sepIndex = when {
                trimmed.contains(":") -> trimmed.indexOf(":")
                trimmed.contains("=") -> trimmed.indexOf("=")
                else -> -1
            }
            if (sepIndex > 0) {
                val k = trimmed.substring(0, sepIndex).trim()
                val v = trimmed.substring(sepIndex + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) {
                    result[k] = v
                }
            }
        }
        return result
    }

    private fun applyPipeHeadersToChannel(
        rawLine: String,
        channel: ChannelBuilder
    ): String {
        val pipeIndex = rawLine.indexOf('|')
        if (pipeIndex < 0) {
            return rawLine.trim()
        }

        val cleanUrl = rawLine.substring(0, pipeIndex).trim()
        val rawParams = rawLine.substring(pipeIndex + 1).trim()
        if (rawParams.isEmpty()) {
            return cleanUrl
        }

        rawParams.split("&").forEach { part ->
            val trimmedPart = part.trim()
            if (trimmedPart.isEmpty()) return@forEach

            val sepIndex = when {
                trimmedPart.contains("=") -> trimmedPart.indexOf("=")
                trimmedPart.contains(":") -> trimmedPart.indexOf(":")
                else -> -1
            }

            if (sepIndex > 0) {
                val key = Uri.decode(trimmedPart.substring(0, sepIndex)).trim()
                val value = Uri.decode(trimmedPart.substring(sepIndex + 1)).trim()

                if (key.isNotEmpty() && value.isNotEmpty()) {
                    when (key.lowercase()) {
                        "user-agent", "useragent" -> {
                            if (channel.userAgent.isBlank()) {
                                channel.userAgent = value
                            }
                        }
                        "referer", "referrer" -> {
                            if (channel.referer.isBlank()) {
                                channel.referer = value
                            }
                        }
                        else -> {
                            channel.customHeaders.putIfAbsent(key, value)
                        }
                    }
                }
            }
        }

        return cleanUrl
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
                    channel.name = line.substringAfter(",", "").trim()
                    channel.category = Regex("""group-title="([^"]*)"""")
                        .find(line)?.groupValues?.get(1)?.trim() ?: "Uncategorized"
                    channel.logo = Regex("""tvg-logo="([^"]*)"""")
                        .find(line)?.groupValues?.get(1)?.trim() ?: ""
                    channel.tvgId = Regex("""tvg-id="([^"]*)"""")
                        .find(line)?.groupValues?.get(1)?.trim() ?: ""

                    current = channel
                }

                line.startsWith("#EXTVLCOPT:", true) -> {
                    val channel = current ?: return@forEach
                    val option = line.substringAfter(":")
                    val key = option.substringBefore("=").trim().lowercase()
                    val value = option.substringAfter("=", "").trim()

                    when (key) {
                        "http-user-agent" -> channel.userAgent = value
                        "http-referrer", "http-referer" -> channel.referer = value
                        "http-header" -> {
                            val sep = value.indexOf(":")
                            if (sep > 0) {
                                val hKey = value.substring(0, sep).trim()
                                val hVal = value.substring(sep + 1).trim()
                                if (hKey.isNotEmpty() && hVal.isNotEmpty()) {
                                    channel.customHeaders[hKey] = hVal
                                }
                            }
                        }
                    }
                }

                line.startsWith("#KODIPROP:", true) -> {
                    val channel = current ?: return@forEach
                    val property = line.substringAfter(":").trim()
                    val key = property.substringBefore("=").trim().lowercase()
                    val value = property.substringAfter("=", "").trim()

                    when {
                        key.endsWith("license_type") -> channel.drmLicenseType = value
                        key.endsWith("license_key") -> channel.drmLicenseKey = value
                        key.endsWith("drm_headers") || key.endsWith("license_headers") -> {
                            channel.drmHeaders.putAll(parseHeaderString(value))
                        }
                        key.endsWith("stream_headers") -> {
                            channel.customHeaders.putAll(parseHeaderString(value))
                        }
                    }
                }

                line.startsWith("http://", true) ||
                line.startsWith("https://", true) -> {
                    val channel = current ?: return@forEach
                    channel.url = applyPipeHeadersToChannel(line, channel)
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
                result.append(""" tvg-id="${safe(channel.tvgId)}"""")
            }
            if (channel.logo.isNotBlank()) {
                result.append(""" tvg-logo="${safe(channel.logo)}"""")
            }
            result.append(""" group-title="${safe(channel.category)}"""")
            result.appendLine(",${safe(channel.name)}")

            if (channel.userAgent.isNotBlank()) {
                result.appendLine("#EXTVLCOPT:http-user-agent=${channel.userAgent.trim()}")
            }
            if (channel.referer.isNotBlank()) {
                result.appendLine("#EXTVLCOPT:http-referrer=${channel.referer.trim()}")
            }
            channel.customHeaders.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) {
                    result.appendLine("#EXTVLCOPT:http-header=${k.trim()}: ${v.trim()}")
                }
            }
            if (channel.drmLicenseType.isNotBlank()) {
                result.appendLine("#KODIPROP:inputstream.adaptive.license_type=${channel.drmLicenseType.trim()}")
            }
            if (channel.drmLicenseKey.isNotBlank()) {
                result.appendLine("#KODIPROP:inputstream.adaptive.license_key=${channel.drmLicenseKey.trim()}")
            }
            if (channel.drmHeaders.isNotEmpty()) {
                val serializedDrmHeaders = channel.drmHeaders
                    .filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
                    .entries
                    .joinToString("|") { (k, v) -> "${k.trim()}:${v.trim()}" }
                if (serializedDrmHeaders.isNotBlank()) {
                    result.appendLine("#KODIPROP:inputstream.adaptive.drm_headers=$serializedDrmHeaders")
                }
            }

            result.appendLine(channel.url.trim())
        }

        return result.toString()
    }

    fun merge(playlists: List<List<M3uChannel>>): List<M3uChannel> {
        return M3uMerger.merge(playlists)
    }

    fun removeDuplicates(channels: List<M3uChannel>): List<M3uChannel> {
        return channels.distinctBy { it.url.trim() }
    }

    private fun safe(value: String): String {
        return value.replace("\"", "'")
    }
}
