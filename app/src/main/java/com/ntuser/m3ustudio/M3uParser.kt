
package com.ntuser.m3ustudio

data class M3uChannel(
    val name: String,
    val url: String,
    val category: String = "Uncategorized",
    val logo: String = "",
    val tvgId: String = ""
)

object M3uParser {

    fun parse(content: String): List<M3uChannel> {

        val channels = mutableListOf<M3uChannel>()

        var name = ""
        var category = "Uncategorized"
        var logo = ""
        var tvgId = ""

        content.lineSequence().forEach { raw ->

            val line = raw.trim()

            if (line.startsWith("#EXTINF", true)) {

                name = line.substringAfterLast(",").trim()

                category = Regex("""group-title="([^"]*)"""")
                    .find(line)?.groupValues?.get(1)
                    ?: "Uncategorized"

                logo = Regex("""tvg-logo="([^"]*)"""")
                    .find(line)?.groupValues?.get(1) ?: ""

                tvgId = Regex("""tvg-id="([^"]*)"""")
                    .find(line)?.groupValues?.get(1) ?: ""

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
                        tvgId = tvgId
                    )
                )

                name = ""
                category = "Uncategorized"
                logo = ""
                tvgId = ""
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
