
package com.ntuser.m3ustudio

import android.content.Context
import android.net.Uri

object M3uFileManager {

    fun readFromUri(context: Context, uri: Uri): String {
        return context.contentResolver
            .openInputStream(uri)
            ?.bufferedReader()
            ?.use { it.readText() }
            ?: ""
    }

    fun writeToUri(
        context: Context,
        uri: Uri,
        content: String
    ): Boolean {
        return try {
            context.contentResolver
                .openOutputStream(uri)
                ?.bufferedWriter()
                ?.use { it.write(content) }
            true
        } catch (e: Exception) {
            false
        }
    }
}
