
package com.ntuser.m3ustudio

object M3uCategory {

    fun detect(channelName: String): String {
        val name = channelName.lowercase()

        return when {
            name.contains("sport") ||
            name.contains("bola") ||
            name.contains("football") -> "Sports"

            name.contains("movie") ||
            name.contains("cinema") ||
            name.contains("film") -> "Movies"

            name.contains("news") ||
            name.contains("berita") -> "News"

            name.contains("kids") ||
            name.contains("cartoon") ||
            name.contains("animasi") -> "Kids"

            name.contains("music") ||
            name.contains("muzik") -> "Music"

            name.contains("documentary") ||
            name.contains("dokumentari") -> "Documentary"

            else -> "Uncategorized"
        }
    }

    fun organize(
        channels: List<M3uChannel>
    ): List<M3uChannel> {
        return channels.map { channel ->
            if (
                channel.category.isBlank() ||
                channel.category == "Uncategorized"
            ) {
                channel.copy(
                    category = detect(channel.name)
                )
            } else {
                channel
            }
        }
    }
}
