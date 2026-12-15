package com.ntuser.m3ustudio

object M3uMerger {

    fun merge(
        playlists: List<List<M3uChannel>>
    ): List<M3uChannel> {

        val mergedMap = linkedMapOf<String, M3uChannel>()

        playlists.flatten().forEach { incoming ->
            val key = incoming.url.trim()
            if (key.isEmpty()) return@forEach

            val existing = mergedMap[key]
            if (existing == null) {
                mergedMap[key] = incoming
            } else {
                mergedMap[key] = existing.copy(
                    drmLicenseType = existing.drmLicenseType.ifBlank {
                        incoming.drmLicenseType
                    },
                    drmLicenseKey = existing.drmLicenseKey.ifBlank {
                        incoming.drmLicenseKey
                    },
                    userAgent = existing.userAgent.ifBlank {
                        incoming.userAgent
                    },
                    referer = existing.referer.ifBlank {
                        incoming.referer
                    },
                    customHeaders = if (existing.customHeaders.isEmpty()) {
                        incoming.customHeaders
                    } else {
                        existing.customHeaders
                    }
                )
            }
        }

        return mergedMap.values.toList()
    }

    fun mergeAndOrganize(
        playlists: List<List<M3uChannel>>
    ): List<M3uChannel> {

        val merged = merge(playlists)

        return M3uCategory.organize(merged)
    }

    fun countDuplicates(
        playlists: List<List<M3uChannel>>
    ): Int {

        val allChannels = playlists.flatten().filter { it.url.isNotBlank() }

        return allChannels.size -
            allChannels.distinctBy { it.url.trim() }.size
    }
}
