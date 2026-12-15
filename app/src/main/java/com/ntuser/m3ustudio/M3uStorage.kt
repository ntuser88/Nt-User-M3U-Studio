
package com.ntuser.m3ustudio

import android.content.Context

object M3uStorage {

    private const val PREFS = "m3u_studio_storage"
    private const val KEY_CHANNELS = "saved_channels"

    fun save(
        context: Context,
        channels: List<M3uChannel>
    ) {
        val backup = M3uBackup.createBackup(channels)

        context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        ).edit()
            .putString(KEY_CHANNELS, backup)
            .apply()
    }

    fun load(context: Context): List<M3uChannel> {
        val preferences = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        val backup = preferences.getString(
            KEY_CHANNELS,
            null
        ) ?: return emptyList()

        return M3uBackup.restoreBackup(backup)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        ).edit()
            .remove(KEY_CHANNELS)
            .apply()
    }
}
