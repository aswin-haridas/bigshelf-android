package com.bigshelf.app.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.state.PhotoEvents
import com.bigshelf.app.ui.components.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Saves photos to Downloads/BigShelf with the system DownloadManager. The web zips
 * multi-photo downloads in the browser; on Android each file is its own download.
 * With Archive on download on, the saved photos are then archived.
 */
object Downloads {
    suspend fun save(context: Context, photos: Collection<Photo>) {
        val api = BigShelfApp.api
        val manager = context.getSystemService(DownloadManager::class.java)
        val archive = BigShelfApp.settings.archiveOnDownload
        val downloads = mutableListOf<Long>()
        for (listed in photos) {
            // Grid items may omit the original's URL; the detail response always has it
            val photo = if (!listed.url.isNullOrBlank()) listed else api.photo(listed.id)
            val url = api.mediaUrl(photo.url?.takeIf { it.isNotBlank() }) ?: error("Original unavailable")
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(photo.filename)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "BigShelf/${photo.filename}")
            // Media served by the API itself (not presigned storage) needs the session
            if (api.origin.sameOrigin(url.toHttpUrl())) api.accessToken?.let { request.addRequestHeader("Authorization", "Bearer $it") }
            downloads += manager.enqueue(request)
        }
        // Settings > Archive on download (web `archiveDownloaded`): applies to every download
        // button, so downloaded photos leave the library wherever they were saved from
        if (archive && downloads.isNotEmpty()) {
            val query = DownloadManager.Query().setFilterById(*downloads.toLongArray())
            withContext(Dispatchers.IO) {
                while (true) {
                    val finished = manager.query(query).use { rows ->
                        val status = rows.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                        downloadsFinished(downloads.size, generateSequence {
                            if (rows.moveToNext()) rows.getInt(status) else null
                        })
                    }
                    if (finished) break
                    delay(1_000)
                }
            }
            try {
                api.flagArchived(photos.map { it.id }, true)
                PhotoEvents.invalidateAll()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                toast.error("Photo downloaded, but failed to move to archive")
            }
        }
    }
}

internal fun downloadsFinished(expected: Int, statuses: Sequence<Int>): Boolean {
    var rows = 0
    var completed = 0
    for (status in statuses) {
        rows++
        when (status) {
            DownloadManager.STATUS_FAILED -> error("Download failed")
            DownloadManager.STATUS_SUCCESSFUL -> completed++
        }
    }
    check(rows == expected) { "Download removed" }
    return completed == expected
}
