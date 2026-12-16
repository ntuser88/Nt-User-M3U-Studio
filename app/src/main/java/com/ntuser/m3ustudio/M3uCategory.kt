package com.ntuser.m3ustudio

object M3uCategory {

    data class CategoryReport(
        val total: Int,
        val changed: Int,
        val unchanged: Int,
        val others: Int
    )

    private val categoryKeywords = linkedMapOf(
        "Sports" to listOf(
            "sport", "sports", "football", "soccer", "bola", "futsal",
            "cricket", "tennis", "badminton", "golf", "racing", "motogp",
            "moto gp", "formula 1", "f1", "wrestling", "ufc", "mma",
            "nba", "nfl", "mlb", "live sport", "bein sports", "beinsports",
            "supersport", "super sport", "espn", "fox sports", "astro arena",
            "arena sport", "skysports", "sky sports", "eurosport"
        ),
        "Movies" to listOf(
            "movie", "movies", "cinema", "film", "films", "box office",
            "hollywood", "action movie", "horror movie", "thriller",
            "cinemax", "hbo hits", "hbo signature", "movie channel"
        ),
        "Series" to listOf(
            "series", "tv series", "drama", "dramas", "siri", "episod",
            "episode", "telenovela", "kdrama", "k drama", "korean drama",
            "tvn", "one drama"
        ),
        "News" to listOf(
            "news", "berita", "breaking news", "world news",
            "international news", "al jazeera", "cnn", "bbc news",
            "cnbc", "bloomberg", "astro awani", "bernama"
        ),
        "Kids" to listOf(
            "kids", "kid", "children", "child", "cartoon", "animation",
            "animasi", "disney junior", "nick jr", "nickelodeon",
            "boomerang", "cartoon network", "baby tv", "cbeebies"
        ),
        "Music" to listOf(
            "music", "muzik", "mtv", "melody", "hits", "radio music",
            "music video", "trace urban", "stingray"
        ),
        "Documentary" to listOf(
            "documentary", "documentaries", "dokumentari", "discovery",
            "history channel", "national geographic", "nat geo",
            "animal planet", "wildlife", "science channel"
        ),
        "Entertainment" to listOf(
            "entertainment", "variety", "reality show", "reality",
            "comedy", "lifestyle", "variety show", "food network",
            "travel channel", "tlc", "asian food network"
        ),
        "Religious" to listOf(
            "religious", "islam", "islamic", "muslim", "quran",
            "al quran", "dakwah", "ceramah", "ustaz", "hijrah",
            "tv alhijrah", "alhijrah", "madani channel"
        ),
        "Radio" to listOf(
            "radio", "hot fm", "sinar fm", "era fm", "hitz fm",
            "suria fm", "mix fm", "lite fm", "988 fm", "fly fm",
            "zayan", "ikim fm", "my fm"
        ),
        "Local" to listOf(
            "local", "malaysia", "malaysian", "singapore", "indonesia",
            "brunei", "astro", "rtm", "tv1", "tv2", "tv3", "tv6",
            "didik tv", "didik", "sukan rtm", "tv okey", "okei",
            "ntv7", "8tv", "tv9", "tv alhijrah", "awani", "bernama",
            "mediacorp", "rcti", "sctv", "indosiar", "trans tv",
            "trans7", "tvri"
        )
    )

    private val categoryAliases = mapOf(
        "sport" to "Sports", "sports" to "Sports", "sport tv" to "Sports",
        "sports hd" to "Sports", "movie" to "Movies", "movies" to "Movies",
        "cinema" to "Movies", "films" to "Movies", "series" to "Series",
        "drama" to "Series", "tv series" to "Series", "news" to "News",
        "berita" to "News", "kid" to "Kids", "kids" to "Kids",
        "cartoons" to "Kids", "children" to "Kids", "music" to "Music",
        "muzik" to "Music", "documentaries" to "Documentary",
        "dokumentari" to "Documentary", "religion" to "Religious",
        "religious" to "Religious", "islamic" to "Religious",
        "entertainment" to "Entertainment", "radio" to "Radio",
        "local" to "Local", "malaysia" to "Local"
    )

    private fun normalize(value: String): String =
        value.lowercase()
            .replace("_", " ")
            .replace("-", " ")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun containsKeyword(text: String, keyword: String): Boolean {
        val normalizedText = " $text "
        val normalizedKeyword = normalize(keyword)
        if (normalizedKeyword.isBlank()) return false
        return normalizedText.contains(" $normalizedKeyword ")
    }

    private fun detectFromText(value: String): String {
        val text = normalize(value)
        if (text.isBlank()) return "Others"

        // Kata kunci lebih khusus diperiksa dahulu supaya saluran sukan
        // seperti Astro Arena tidak tersalah diletakkan sebagai Local.
        for ((category, keywords) in categoryKeywords) {
            if (keywords.any { containsKeyword(text, it) }) return category
        }
        return "Others"
    }

    fun detect(channelName: String): String = detectFromText(channelName)

    fun normalizeCategory(category: String): String {
        val value = normalize(category)
        if (value.isBlank() || value in setOf(
                "uncategorized", "undefined", "null", "none", "n a"
            )
        ) return "Others"

        categoryAliases[value]?.let { return it }
        return detectFromText(value).takeIf { it != "Others" }
            ?: category.trim().ifBlank { "Others" }
    }

    fun organize(channels: List<M3uChannel>): List<M3uChannel> =
        organizeWithReport(channels).first

    fun organizeWithReport(
        channels: List<M3uChannel>
    ): Pair<List<M3uChannel>, CategoryReport> {
        var changed = 0
        var others = 0

        val organized = channels.map { channel ->
            val nameCategory = detect(channel.name)
            val metadataCategory = normalizeCategory(channel.category)

            // Nama saluran yang jelas diberi keutamaan. Jika tiada padanan,
            // kekalkan kategori asal yang masih bermakna.
            val finalCategory = when {
                nameCategory != "Others" -> nameCategory
                channel.category.isBlank() ||
                    normalize(channel.category) in setOf(
                        "uncategorized", "undefined", "null", "none", "n a"
                    ) -> "Others"
                else -> metadataCategory
            }

            if (channel.category.trim() != finalCategory) changed++
            if (finalCategory == "Others") others++

            channel.copy(category = finalCategory)
        }

        return organized to CategoryReport(
            total = channels.size,
            changed = changed,
            unchanged = channels.size - changed,
            others = others
        )
    }
}
