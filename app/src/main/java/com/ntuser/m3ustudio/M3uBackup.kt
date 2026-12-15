
package com.ntuser.m3ustudio

import org.json.JSONArray
import org.json.JSONObject

object M3uBackup {

    fun createBackup(
        channels: List<M3uChannel>
    ): String {

        val root = JSONObject()
        val array = JSONArray()

        channels.forEach { channel ->
            val item = JSONObject()

            item.put("name", channel.name)
            item.put("url", channel.url)
            item.put("category", channel.category)
            item.put("logo", channel.logo)
            item.put("tvgId", channel.tvgId)

            array.put(item)
        }

        root.put("app", "Nt-User M3U Studio")
        root.put("version", 1)
        root.put("channels", array)

        return root.toString(2)
    }

    fun restoreBackup(
        json: String
    ): List<M3uChannel> {

        return try {
            val root = JSONObject(json)
            val array = root.getJSONArray("channels")
            val channels = mutableListOf<M3uChannel>()

            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)

                channels.add(
                    M3uChannel(
                        name = item.optString("name"),
                        url = item.optString("url"),
                        category = item.optString(
                            "category",
                            "Uncategorized"
                        ),
                        logo = item.optString("logo"),
                        tvgId = item.optString("tvgId")
                    )
                )
            }

            channels

        } catch (e: Exception) {
            emptyList()
        }
    }
}
