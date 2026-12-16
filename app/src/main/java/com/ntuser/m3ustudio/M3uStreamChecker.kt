package com.ntuser.m3ustudio

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object M3uStreamChecker {

    suspend fun check(url: String): Boolean? {
        return check(
            M3uChannel(
                name = "",
                url = url
            )
        )
    }

    // true = LIVE, false = DEAD, null = keputusan tidak pasti.
    suspend fun check(channel: M3uChannel): Boolean? {
        return withContext(Dispatchers.IO) {
            val cleanUrl = channel.url.substringBefore('|').trim()
            if (!cleanUrl.startsWith("http://", true) &&
                !cleanUrl.startsWith("https://", true)
            ) {
                return@withContext false
            }

            var receivedHttpResponse = false
            var hadNetworkError = false

            repeat(3) { attempt ->
                var connection: HttpURLConnection? = null
                try {
                    connection = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 12000
                        readTimeout = 12000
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
                    val responseCode = connection.responseCode
                    receivedHttpResponse = true
                    if (responseCode in 200..399) {
                        return@withContext true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    hadNetworkError = true
                } finally {
                    connection?.disconnect()
                }

                if (attempt < 2) delay(700)
            }

            // Hanya tandakan DEAD jika ketiga-tiga cubaan menerima respons HTTP gagal.
            if (receivedHttpResponse && !hadNetworkError) false else null
        }
    }
}
