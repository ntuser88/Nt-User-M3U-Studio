package com.ntuser.m3ustudio

/**
 * Groups different stream URLs that appear to represent the same TV channel.
 * A shared tvg-id is the strongest signal; otherwise use a conservative
 * normalized channel name with common quality/source suffixes removed.
 */
object M3uFeedGroups {

    private val removableLabels = listOf(
        "4k", "uhd", "fhd", "1080p", "720p", "hd", "sd",
        "backup", "bkp", "alternate", "alternative", "alt",
        "main", "primary", "backup1", "backup2", "backup3",
        "stream1", "stream2", "stream3"
    )

    private fun normalize(value: String): String {
        var result = value.lowercase()
            .replace(Regex("\\[[^]]*]"), " ")
            .replace(Regex("\\([^)]*\\)"), " ")
        removableLabels.forEach { label ->
            result = result.replace(
                Regex("(^|[^a-z0-9])" + Regex.escape(label) + "($|[^a-z0-9])"),
                " "
            )
        }
        return result.replace(Regex("[^a-z0-9]"), "")
    }

    private fun groupKey(channel: M3uChannel): String {
        val tvg = channel.tvgId.trim().lowercase()
        if (tvg.isNotBlank()) return "id:$tvg"
        val name = normalize(channel.name)
        return if (name.length >= 3) "name:$name" else ""
    }

    fun alternativesFor(
        channel: M3uChannel,
        channels: List<M3uChannel>
    ): List<M3uChannel> {
        val key = groupKey(channel)
        if (key.isBlank()) return emptyList()
        return channels.filter {
            it.id != channel.id &&
                it.url.trim() != channel.url.trim() &&
                groupKey(it) == key
        }.sortedWith(
            compareBy<M3uChannel> { it.channelNumber.takeIf { n -> n > 0 } ?: Int.MAX_VALUE }
                .thenBy { it.name.lowercase() }
        )
    }
}
