package com.bigshelf.app.state

import android.util.AtomicFile
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.PhotoPage
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Short-lived, account-specific first page. Only read after session verification. */
internal class HomeCache(userId: String, stacked: Boolean) {
    private val key = MessageDigest.getInstance("SHA-256")
        .digest("${BigShelfApp.api.baseUrl}|$userId|$stacked".toByteArray())
        .joinToString("") { "%02x".format(it) }
    private val file = AtomicFile(File(BigShelfApp.instance.cacheDir, "home-$key.json"))

    suspend fun read(): PhotoPage? = withContext(Dispatchers.IO) {
        if (System.currentTimeMillis() - file.baseFile.lastModified() !in 0L..900_000L) return@withContext null
        try {
            Json.decodeFromString(PhotoPage.serializer(), file.readFully().decodeToString())
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        }
    }

    suspend fun save(page: PhotoPage) = withContext(Dispatchers.IO) {
        try {
            val bytes = Json.encodeToString(PhotoPage.serializer(), page).toByteArray()
            val output = file.startWrite()
            try {
                output.write(bytes)
                file.finishWrite(output)
            } catch (e: IOException) {
                file.failWrite(output)
                throw e
            }
        } catch (_: IOException) {
            // Cache eviction or low storage should never turn a successful fetch into an error.
        }
    }
}
