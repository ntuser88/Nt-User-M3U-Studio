
package com.ntuser.m3ustudio

object M3uMerger {

    fun merge(
        playlists: List<List<M3uChannel>>
    ): List<M3uChannel> {

        return playlists
            .flatten()
            .distinctBy { it.url.trim() }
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

        val allChannels = playlists.flatten()

        return allChannels.size -
            allChannels.distinctBy { it.url.trim() }.size
    }
}
