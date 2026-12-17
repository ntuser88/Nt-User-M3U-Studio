package com.ntuser.m3ustudio

/**
 * Builds alternative-feed groups once per channel-list update.
 * UI rows then perform a constant-time lookup instead of rescanning all channels.
 */
object M3uFeedGroups {

    private val bracketContent = Regex("\\[[^]]*]|\\([^)]*\\)")
    private val nonAlphaNumeric = Regex("[^a-z0-9]")
    private val removableLabelPatterns = listOf(
        "4k", "uhd", "fhd", "1080p", "720p", "hd", "sd",
        "backup", "bkp", "alternate", "alternative", "alt",
        "main", "primary", "backup1", "backup2", "backup3",
        "stream1", "stream2", "stream3"
    ).map { label ->
        Regex("(^|[^a-z0-9])" + Regex.escape(label) + "($|[^a-z0-9])")
    }

    private fun normalize(value: String): String {
        var result = value.lowercase().replace(bracketContent, " ")
        removableLabelPatterns.forEach { pattern ->
            result = pattern.replace(result, " ")
        }
        return result.replace(nonAlphaNumeric, "")
    }

    private fun groupKey(channel: M3uChannel): String {
        val tvg = channel.tvgId.trim().lowercase()
        if (tvg.isNotBlank()) return "id:$tvg"
        val name = normalize(channel.name)
        return if (name.length >= 3) "name:$name" else ""
    }

    fun groupedAlternatives(channels: List<M3uChannel>): Map<String, List<M3uChannel>> {
        val groups = channels
            .mapNotNull { channel ->
                groupKey(channel).takeIf { it.isNotBlank() }?.let { key -> key to channel }
            }
            .groupBy({ it.first }, { it.second })

        return buildMap {
            groups.values.forEach { group ->
                if (group.size > 1) {
                    val ordered = group.sortedWith(
                        compareBy<M3uChannel> {
                            it.channelNumber.takeIf { number -> number > 0 } ?: Int.MAX_VALUE
                        }.thenBy { it.name.lowercase() }
                    )
                    ordered.forEach { channel ->
                        val alternatives = ordered.filter {
                            it.id != channel.id && it.url.trim() != channel.url.trim()
                        }
                        if (alternatives.isNotEmpty()) put(channel.id, alternatives)
                    }
                }
            }
        }
    }
}
