
package com.ntuser.m3ustudio

data class M3uChannel(
    val name: String,
    val url: String,
    val category: String = "Uncategorized",
    val logo: String = "",
    val tvgId: String = "",
    val userAgent: String = "",
    val referer: String = "",
    val customHeaders: Map<String, String> = emptyMap()
)

object M3uParser {

    fun parse(content: String): List<M3uChannel> {

        val channels = mutableListOf<M3uChannel>()

        var name = ""
        var category = "Uncategorized"
        var logo = ""
        var tvgId = ""
        var userAgent = ""
        var referer = ""

        content.lineSequence().forEach { raw ->

            val line = raw.trim()

            if (line.startsWith("#EXTINF", true)) {

                name = line.substringAfter(",", "").trim()

                category = Regex("""group-title="([^"]*)"""")
                    .find(line)?.groupValues?.get(1)
                    ?: "Uncategorized"

                logo = Regex("""tvg-logo="([^"]*)"""")
                    .find(line)?.groupValues?.get(1) ?: ""

                tvgId = Regex("""tvg-id="([^"]*)"""")
                    .find(line)?.groupValues?.get(1) ?: ""

            } else if (line.startsWith("#EXTVLCOPT:", true)) {

                val option = line.substringAfter(":")
                val key = option.substringBefore("=")
                    .trim()
                    .lowercase()

                val value = option.substringAfter("=", "").trim()

                when (key) {
                    "http-user-agent" -> userAgent = value
                    "http-referrer", "http-referer" -> referer = value
                }

            } else if (
                line.startsWith("http://", true) ||
                line.startsWith("https://", true)
            ) {

                channels.add(
                    M3uChannel(
                        name = name.ifBlank { "Unknown Channel" },
                        url = line,
                        category = category,
                        logo = logo,
                        tvgId = tvgId,
                        userAgent = userAgent,
                        referer = referer
                    )
                )

                name = ""
                category = "Uncategorized"
                logo = ""
                tvgId = ""
                userAgent = ""
                referer = ""
            }
        }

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

            result.append(
                """ group-title="${safe(channel.category)}""""
            )

            result.appendLine(",${channel.name}")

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
