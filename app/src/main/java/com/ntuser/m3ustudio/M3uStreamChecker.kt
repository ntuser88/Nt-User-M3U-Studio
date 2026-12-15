package com.ntuser.m3ustudio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object M3uStreamChecker {

    suspend fun check(url: String): Boolean {
        return check(
            M3uChannel(
                name = "",
                url = url
            )
        )
    }

    suspend fun check(channel: M3uChannel): Boolean {
        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null

            try {
                val cleanUrl = channel.url.substringBefore('|').trim()
                if (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true)) {
                    return@withContext false
                }

                connection = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    setRequestProperty("Range", "bytes=0-0")

                    channel.customHeaders.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) {
                            setRequestProperty(k.trim(), v.trim())
                        }
                    }
                    if (channel.referer.isNotBlank()) {
                        setRequestProperty("Referer", channel.referer.trim())
                    }
                    if (channel.userAgent.isNotBlank()) {
                        setRequestProperty("User-Agent", channel.userAgent.trim())
                    }
                }

                connection.connect()
                connection.responseCode in 200..399
            } catch (_: Exception) {
                false
            } finally {
                connection?.disconnect()
            }
        }
    }
}
