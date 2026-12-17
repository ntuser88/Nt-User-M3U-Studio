
package com.ntuser.m3ustudio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class M3uImportedPlaylist(
    val id: String,
    val name: String,
    val channelIds: Set<String>
) {
    val channelCount: Int
        get() = channelIds.size
}

object M3uStorage {

    private const val PREFS = "m3u_studio_storage"
    private const val KEY_CHANNELS = "saved_channels"
    private const val KEY_PLAYLISTS = "saved_playlists"
    private const val KEY_MANUAL_IDS = "manual_channel_ids"
    private const val KEY_TRACKING_INITIALIZED = "playlist_tracking_initialized"
    private const val KEY_SEQUENTIAL_CATEGORY_NUMBERING = "sequential_category_numbering"

    fun isSequentialCategoryNumberingEnabled(context: Context): Boolean =
        preferences(context).getBoolean(KEY_SEQUENTIAL_CATEGORY_NUMBERING, false)

    fun setSequentialCategoryNumberingEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit()
            .putBoolean(KEY_SEQUENTIAL_CATEGORY_NUMBERING, enabled)
            .apply()
    }

    private fun preferences(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(context: Context, channels: List<M3uChannel>) {
        val backup = M3uBackup.createBackup(channels)

        preferences(context).edit()
            .putString(KEY_CHANNELS, backup)
            .apply()
    }

    fun load(context: Context): List<M3uChannel> {
        val backup = preferences(context).getString(KEY_CHANNELS, null)
            ?: return emptyList()

        return M3uBackup.restoreBackup(backup)
    }

    fun initializeTracking(
        context: Context,
        existingChannels: List<M3uChannel>
    ) {
        val prefs = preferences(context)

        if (!prefs.getBoolean(KEY_TRACKING_INITIALIZED, false)) {
            val manualIds = JSONArray()

            existingChannels.forEach {
                manualIds.put(it.id)
            }

            prefs.edit()
                .putString(KEY_MANUAL_IDS, manualIds.toString())
                .putBoolean(KEY_TRACKING_INITIALIZED, true)
                .apply()
        }
    }

    fun loadPlaylists(context: Context): List<M3uImportedPlaylist> {
        return try {
            val json = preferences(context).getString(
                KEY_PLAYLISTS,
                "[]"
            ) ?: "[]"

            val array = JSONArray(json)
            val result = mutableListOf<M3uImportedPlaylist>()

            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val idsArray = item.optJSONArray("channelIds")
                    ?: JSONArray()

                val ids = mutableSetOf<String>()

                for (j in 0 until idsArray.length()) {
                    ids.add(idsArray.optString(j))
                }

                result.add(
                    M3uImportedPlaylist(
                        id = item.optString("id"),
                        name = item.optString("name"),
                        channelIds = ids
                    )
                )
            }

            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun savePlaylists(
        context: Context,
        playlists: List<M3uImportedPlaylist>
    ) {
        val array = JSONArray()

        playlists.forEach { playlist ->
            val item = JSONObject()
            val ids = JSONArray()

            playlist.channelIds.forEach { ids.put(it) }

            item.put("id", playlist.id)
            item.put("name", playlist.name)
            item.put("channelIds", ids)

            array.put(item)
        }

        preferences(context).edit()
            .putString(KEY_PLAYLISTS, array.toString())
            .apply()
    }

    // FUNGSI BAHARU: MENAMAKAN SEMULA PLAYLIST
    fun renamePlaylist(
        context: Context,
        playlistId: String,
        newName: String
    ): Boolean {
        val cleanName = newName.trim()

        if (cleanName.isBlank()) return false

        val playlists = loadPlaylists(context)

        if (playlists.none { it.id == playlistId }) {
            return false
        }

        val updatedPlaylists = playlists.map { playlist ->
            if (playlist.id == playlistId) {
                playlist.copy(name = cleanName)
            } else {
                playlist
            }
        }

        savePlaylists(context, updatedPlaylists)

        return true
    }

    private fun loadManualIds(context: Context): MutableSet<String> {
        val json = preferences(context).getString(
            KEY_MANUAL_IDS,
            "[]"
        ) ?: "[]"

        val array = JSONArray(json)
        val result = mutableSetOf<String>()

        for (i in 0 until array.length()) {
            result.add(array.optString(i))
        }

        return result
    }

    private fun saveManualIds(
        context: Context,
        ids: Set<String>
    ) {
        val array = JSONArray()
        ids.forEach { array.put(it) }

        preferences(context).edit()
            .putString(KEY_MANUAL_IDS, array.toString())
            .apply()
    }

    fun loadManualChannelIds(context: Context): Set<String> =
        loadManualIds(context)

    // Playlist channels bukan saluran manual. Buang ID playlist daripada
    // rekod manual lama yang mungkin terbentuk semasa tracking mula diperkenalkan.
    fun reconcileManualChannels(
        context: Context,
        playlists: List<M3uImportedPlaylist>
    ) {
        val playlistChannelIds = playlists.flatMap { it.channelIds }.toSet()
        val manualIds = loadManualIds(context)
        if (manualIds.removeAll(playlistChannelIds)) {
            saveManualIds(context, manualIds)
        }
    }

    fun markManualChannel(
        context: Context,
        channelId: String
    ) {
        val ids = loadManualIds(context)
        ids.add(channelId)
        saveManualIds(context, ids)
    }

    fun registerImportedPlaylist(
        context: Context,
        name: String,
        importedChannels: List<M3uChannel>,
        mergedChannels: List<M3uChannel>
    ) {
        val importedUrls = importedChannels
            .map { it.url.trim() }
            .filter { it.isNotBlank() }
            .toSet()

        val channelIds = mergedChannels
            .filter { it.url.trim() in importedUrls }
            .map { it.id }
            .toSet()

        val playlist = M3uImportedPlaylist(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "Playlist tanpa nama" },
            channelIds = channelIds
        )

        savePlaylists(
            context,
            loadPlaylists(context) + playlist
        )
    }

    fun deletePlaylist(
        context: Context,
        playlistId: String,
        currentChannels: List<M3uChannel>
    ): List<M3uChannel> {
        val remainingPlaylists = loadPlaylists(context)
            .filterNot { it.id == playlistId }

        val referencedIds = remainingPlaylists
            .flatMap { it.channelIds }
            .toSet()

        val manualIds = loadManualIds(context)

        val keptChannels = currentChannels.filter { channel ->
            channel.id in manualIds || channel.id in referencedIds
        }

        val keptIds = keptChannels.map { it.id }.toSet()

        savePlaylists(context, remainingPlaylists)
        saveManualIds(context, manualIds.intersect(keptIds))
        save(context, keptChannels)

        return keptChannels
    }

    fun clear(context: Context) {
        preferences(context).edit()
            .remove(KEY_CHANNELS)
            .remove(KEY_PLAYLISTS)
            .remove(KEY_MANUAL_IDS)
            .remove(KEY_TRACKING_INITIALIZED)
            .apply()
    }
}
