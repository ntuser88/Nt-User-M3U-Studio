
package com.ntuser.m3ustudio

object M3uCategory {

    private val categoryKeywords = mapOf(

        "Sports" to listOf(
            "sport", "sports", "football", "soccer",
            "bola", "futsal", "cricket", "tennis",
            "badminton", "golf", "racing", "motogp",
            "formula 1", "f1", "wrestling", "ufc",
            "nba", "nfl", "mlb", "live sport"
        ),

        "Movies" to listOf(
            "movie", "movies", "cinema", "film",
            "box office", "hollywood", "action movie",
            "horror movie", "thriller"
        ),

        "Series" to listOf(
            "series", "tv series", "drama",
            "dramas", "siri", "episod", "episode",
            "telenovela", "kdrama", "k-drama"
        ),

        "News" to listOf(
            "news", "berita", "breaking news",
            "world news", "international news"
        ),

        "Kids" to listOf(
            "kids", "kid", "children", "child",
            "cartoon", "animation", "animasi",
            "disney junior", "nick jr"
        ),

        "Music" to listOf(
            "music", "muzik", "mtv", "melody",
            "hits", "radio music"
        ),

        "Documentary" to listOf(
            "documentary", "documentaries",
            "dokumentari", "discovery",
            "history channel", "nature"
        ),

        "Entertainment" to listOf(
            "entertainment", "variety",
            "reality show", "reality",
            "comedy", "lifestyle", "variety show"
        ),

        "Religious" to listOf(
            "religious", "islam", "islamic",
            "muslim", "quran", "al quran",
            "dakwah", "ceramah", "ustaz",
            "hijrah", "tv alhijrah", "tv9"
        ),

        "Local" to listOf(
            "local", "malaysia", "malaysian",
            "singapore", "indonesia",
            "brunei", "astro", "rtm",
            "tv1", "tv2", "tv3", "tv6",
            "didik tv", "sukan rtm"
        ),

        "Radio" to listOf(
            "radio", "fm", "hot fm",
            "sinar fm", "era fm", "hitz fm",
            "suria fm", "mix fm"
        )
    )

    private val categoryAliases = mapOf(

        "sport" to "Sports",
        "sports" to "Sports",
        "sport tv" to "Sports",
        "sports hd" to "Sports",

        "movie" to "Movies",
        "movies" to "Movies",
        "cinema" to "Movies",
        "films" to "Movies",

        "series" to "Series",
        "drama" to "Series",
        "tv series" to "Series",

        "news" to "News",
        "berita" to "News",

        "kid" to "Kids",
        "kids" to "Kids",
        "cartoons" to "Kids",
        "children" to "Kids",

        "music" to "Music",
        "muzik" to "Music",

        "documentaries" to "Documentary",
        "dokumentari" to "Documentary",

        "religion" to "Religious",
        "religious" to "Religious",
        "islamic" to "Religious",

        "radio" to "Radio"
    )

    private fun normalize(value: String): String {
        return value
            .lowercase()
            .replace("_", " ")
            .replace("-", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun detect(channelName: String): String {

        val name = normalize(channelName)

        for ((category, keywords) in categoryKeywords) {

            if (keywords.any { keyword ->
                    name.contains(normalize(keyword))
                }
            ) {
                return category
            }
        }

        return "Others"
    }

    fun normalizeCategory(category: String): String {

        val value = normalize(category)

        if (value.isBlank() ||
            value == "uncategorized" ||
            value == "undefined" ||
            value == "null"
        ) {
            return "Others"
        }

        categoryAliases[value]?.let {
            return it
        }

        for ((standardCategory, keywords) in categoryKeywords) {

            if (
                keywords.any { keyword ->
                    value == normalize(keyword)
                }
            ) {
                return standardCategory
            }
        }

        return category.trim()
    }

    fun organize(
        channels: List<M3uChannel>
    ): List<M3uChannel> {

        return channels.map { channel ->

            val detectedCategory = detect(channel.name)

            val originalCategory = normalizeCategory(
                channel.category
            )

            val finalCategory = when {

                // Kategori asal kosong atau tidak diketahui
                channel.category.isBlank() ||
                normalize(channel.category) == "uncategorized" ||
                normalize(channel.category) == "undefined" ||
                normalize(channel.category) == "null" ->
                    detectedCategory

                // Nama saluran memberikan petunjuk kategori yang jelas
                detectedCategory != "Others" ->
                    detectedCategory

                // Kekalkan kategori asal yang masih berguna
                else ->
                    originalCategory
            }

            channel.copy(
                category = finalCategory
            )
        }
    }
}
