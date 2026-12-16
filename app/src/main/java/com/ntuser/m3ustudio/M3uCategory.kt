package com.ntuser.m3ustudio

object M3uCategory {

    data class CategoryReport(
        val total: Int,
        val changed: Int,
        val unchanged: Int,
        val others: Int
    )

    // Susunan kategori utama mengikut senarai yang ditetapkan.
    private val categoryKeywords = linkedMapOf(
        "Movies" to listOf(
            "movie", "movies", "cinema", "film", "films", "filem",
            "box office", "hollywood", "action movie", "horror movie",
            "thriller", "cinemax", "hbo hits", "hbo signature",
            "movie channel", "vod movie", "movies hd"
        ),
        "Series" to listOf(
            "series", "tv series", "drama", "dramas", "siri", "episod",
            "episode", "telenovela", "kdrama", "k drama", "korean drama",
            "tvn", "one drama"
        ),
        "Sports" to listOf(
            "sport", "sports", "football", "soccer", "bola", "futsal",
            "cricket", "tennis", "badminton", "golf", "racing", "motogp",
            "moto gp", "formula 1", "f1", "wrestling", "ufc", "mma",
            "nba", "nfl", "mlb", "live sport", "bein sports", "beinsports",
            "supersport", "super sport", "espn", "fox sports", "astro arena",
            "arena sport", "skysports", "sky sports", "eurosport", "sukan"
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
            "music", "muzik", "mtv", "melody", "radio music",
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
            "religi", "religious", "religion", "agama", "islam",
            "islamic", "muslim", "quran", "al quran", "dakwah",
            "ceramah", "ustaz", "hijrah", "nasyid", "zikir",
            "kuliah", "sirah", "fiqh", "hadith", "hadis", "doa",
            "solat", "ramadan", "ramadhan", "tazkirah",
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

    private val whitespaceRegex = Regex("\\s+")
    private val invalidCharacterRegex = Regex("[^a-z0-9 ]")

    private val categoryAliases = mapOf(
        "sport" to "Sports", "sports" to "Sports", "sport tv" to "Sports",
        "sports hd" to "Sports", "sukan" to "Sports",
        "movie" to "Movies", "movies" to "Movies", "cinema" to "Movies",
        "film" to "Movies", "films" to "Movies", "filem" to "Movies",
        "series" to "Series", "drama" to "Series", "tv series" to "Series",
        "siri" to "Series", "news" to "News", "berita" to "News",
        "kid" to "Kids", "kids" to "Kids", "cartoons" to "Kids",
        "children" to "Kids", "music" to "Music", "muzik" to "Music",
        "documentaries" to "Documentary", "dokumentari" to "Documentary",
        "religion" to "Religious", "religious" to "Religious",
        "religi" to "Religious", "agama" to "Religious",
        "islam" to "Religious", "islamic" to "Religious",
        "entertainment" to "Entertainment", "radio" to "Radio",
        "local" to "Local", "malaysia" to "Local"
    )

    private val normalizedCategoryKeywords = categoryKeywords.mapValues { (_, keywords) ->
        keywords.map(::normalize).filter { it.isNotBlank() }
    }

    private fun normalize(value: String): String =
        value.lowercase()
            .replace("_", " ")
            .replace("-", " ")
            .replace(invalidCharacterRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()

    private fun detectFromText(value: String): String {
        val text = " ${normalize(value)} "
        if (text == "  ") return "Others"

        for ((category, keywords) in normalizedCategoryKeywords) {
            if (keywords.any { text.contains(" $it ") }) return category
        }
        return "Others"
    }

    fun detect(channelName: String): String = detectFromText(channelName)

    // Hanya pulangkan salah satu daripada 11 kategori utama atau Others.
    fun normalizeCategory(category: String): String {
        val value = normalize(category)
        if (value.isBlank() || value in setOf(
                "uncategorized", "undefined", "null", "none", "n a",
                "others", "other"
            )
        ) return "Others"

        categoryAliases[value]?.let { return it }
        return detectFromText(value)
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

            // Utamakan nama saluran; jika tiada padanan, gunakan group-title
            // daripada playlist jika ia sepadan dengan kategori yang disokong.
            val finalCategory = if (nameCategory != "Others") {
                nameCategory
            } else {
                metadataCategory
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
