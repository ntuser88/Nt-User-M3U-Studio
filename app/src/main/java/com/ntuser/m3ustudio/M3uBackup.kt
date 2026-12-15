package com.ntuser.m3ustudio

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object M3uBackup {

    fun createBackup(
        channels: List<M3uChannel>
    ): String {

        val root = JSONObject()
        val array = JSONArray()

        channels.forEach { channel ->

            val item = JSONObject()

            item.put("id", channel.id)
            item.put("name", channel.name)
            item.put("url", channel.url)
            item.put("category", channel.category)
            item.put("logo", channel.logo)
            item.put("tvgId", channel.tvgId)

            item.put("userAgent", channel.userAgent)
            item.put("referer", channel.referer)

            item.put("drmLicenseType", channel.drmLicenseType)
            item.put("drmLicenseKey", channel.drmLicenseKey)

            val headers = JSONObject()

            channel.customHeaders.forEach { (key, value) ->
                headers.put(key, value)
            }

            item.put("customHeaders", headers)

            array.put(item)
        }

        root.put("app", "Nt-User M3U Studio")
        root.put("version", 3)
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

                val headersObject = item.optJSONObject(
                    "customHeaders"
                )

                val headers = mutableMapOf<String, String>()

                if (headersObject != null) {
                    val keys = headersObject.keys()

                    while (keys.hasNext()) {
                        val key = keys.next()
                        headers[key] = headersObject.optString(key)
                    }
                }

                val restoredId = item.optString("id").trim().ifBlank {
                    UUID.randomUUID().toString()
                }

                channels.add(
                    M3uChannel(
                        id = restoredId,
                        name = item.optString("name"),
                        url = item.optString("url"),
                        category = item.optString(
                            "category",
                            "Uncategorized"
                        ),
                        logo = item.optString("logo"),
                        tvgId = item.optString("tvgId"),
                        userAgent = item.optString("userAgent"),
                        referer = item.optString("referer"),
                        customHeaders = headers,
                        drmLicenseType = item.optString("drmLicenseType"),
                        drmLicenseKey = item.optString("drmLicenseKey")
                    )
                )
            }

            channels

        } catch (e: Exception) {
            emptyList()
        }
    }
}
