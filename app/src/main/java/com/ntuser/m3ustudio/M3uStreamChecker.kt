
package com.ntuser.m3ustudio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object M3uStreamChecker {

    suspend fun check(url: String): Boolean {
        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null

            try {
                connection = URL(url).openConnection()
                    as HttpURLConnection

                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                connection.requestMethod = "GET"
                connection.setRequestProperty(
                    "Range",
                    "bytes=0-0"
                )
                connection.instanceFollowRedirects = true
                connection.connect()

                connection.responseCode in 200..399

            } catch (e: Exception) {
                false
            } finally {
                connection?.disconnect()
            }
        }
    }
}
