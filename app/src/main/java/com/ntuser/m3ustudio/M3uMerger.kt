
package com.ntuser.m3ustudio

object M3uMerger {

    // =====================================================
    // MERGE PLAYLIST
    // =====================================================

    fun merge(
        playlists: List<List<M3uChannel>>
    ): List<M3uChannel> {

        val mergedMap = linkedMapOf<String, M3uChannel>()

        playlists.forEach { playlist ->
            playlist.forEach channelLoop@ { incoming ->

            val key = incoming.url.trim()

            // Abaikan URL kosong
            if (key.isEmpty()) return@channelLoop

            val existing = mergedMap[key]

            if (existing == null) {

                mergedMap[key] = incoming.copy(
                    url = key
                )

            } else {

                // Gabungkan custom HTTP headers
                val combinedCustomHeaders =
                    linkedMapOf<String, String>().apply {
                        putAll(incoming.customHeaders)
                        putAll(existing.customHeaders)
                    }

                // Gabungkan DRM headers
                val combinedDrmHeaders =
                    linkedMapOf<String, String>().apply {
                        putAll(incoming.drmHeaders)
                        putAll(existing.drmHeaders)
                    }

                mergedMap[key] = existing.copy(

                    name = existing.name.ifBlank {
                        incoming.name
                    },

                    category = existing.category.ifBlank {
                        incoming.category
                    },

                    logo = existing.logo.ifBlank {
                        incoming.logo
                    },

                    tvgId = existing.tvgId.ifBlank {
                        incoming.tvgId
                    },

                    drmLicenseType =
                        existing.drmLicenseType.ifBlank {
                            incoming.drmLicenseType
                        },

                    drmLicenseKey =
                        existing.drmLicenseKey.ifBlank {
                            incoming.drmLicenseKey
                        },

                    userAgent = existing.userAgent.ifBlank {
                        incoming.userAgent
                    },

                    referer = existing.referer.ifBlank {
                        incoming.referer
                    },

                    customHeaders = combinedCustomHeaders,

                    drmHeaders = combinedDrmHeaders
                )
            }
            }
        }

        return mergedMap.values.toList()
    }


    // =====================================================
    // MERGE + AUTO CATEGORY
    // =====================================================

    fun mergeAndOrganize(
        playlists: List<List<M3uChannel>>
    ): List<M3uChannel> {

        val merged = merge(playlists)

        return M3uCategory.organize(merged)
    }


    // =====================================================
    // COUNT DUPLICATES
    // =====================================================

    fun countDuplicates(
        playlists: List<List<M3uChannel>>
    ): Int {

        val seenUrls = HashSet<String>()
        var total = 0

        playlists.forEach { playlist ->
            playlist.forEach { channel ->
                val url = channel.url.trim()
                if (url.isNotEmpty()) {
                    total++
                    seenUrls.add(url)
                }
            }
        }

        return total - seenUrls.size
    }
}
