package com.bigshelf.app

import android.app.Application
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Size
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.intercept.Interceptor
import coil3.key.Keyer
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.Options
import coil3.request.crossfade
import com.bigshelf.app.data.Api
import androidx.core.app.NotificationManagerCompat
import androidx.work.WorkManager
import com.bigshelf.app.data.Updater
import com.bigshelf.app.data.ViewSettings

class BigShelfApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        instance = this
        api = Api(this, BuildConfig.API_URL)
        settings = ViewSettings(this)
        // Existing installs can have a periodic gallery backup scheduled by an older version.
        WorkManager.getInstance(this).cancelUniqueWork("backup")
        NotificationManagerCompat.from(this).apply {
            cancel(1)
            cancel(2)
        }
        Updater.schedule(this)
    }

    // Images go through the API client so media served by the backend gets the auth header;
    // presigned storage URLs are on another host and are sent without it.
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(LocalVideoThumbnailFetcherFactory(context))
                add(OkHttpNetworkFetcherFactory(callFactory = { api.client }))
                // Presigned URLs get a fresh signature every ~30 min (backend presign cache), so
                // keying on the full URL misses both caches and refetches every image. Key on the
                // path instead: storage keys never get new bytes under the same name.
                add(Keyer<Uri> { data, _ -> data.toString().substringBefore('?') })
                add(Interceptor { chain ->
                    val url = chain.request.data as? String
                    if (url == null || '?' !in url) chain.proceed()
                    else chain.withRequest(chain.request.newBuilder().diskCacheKey(url.substringBefore('?')).build()).proceed()
                })
            }
            .crossfade(120)
            .build()

    companion object {
        lateinit var instance: BigShelfApp
            private set
        lateinit var api: Api
            private set
        lateinit var settings: ViewSettings
            private set
    }
}

/** Decodes thumbnails for local `content://` video URIs using the platform thumbnailer. */
private class LocalVideoThumbnailFetcherFactory(private val appContext: PlatformContext) : Fetcher.Factory<Uri> {
    override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
        if (data.scheme != "content") return null
        val androidUri = android.net.Uri.parse(data.toString())
        val mime = appContext.contentResolver.getType(androidUri) ?: return null
        if (!mime.startsWith("video/")) return null
        return Fetcher {
            val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appContext.contentResolver.loadThumbnail(androidUri, Size(480, 640), null)
            } else {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(appContext, androidUri)
                    retriever.getFrameAtTime(-1)
                } finally {
                    retriever.release()
                }
            } ?: error("Couldn't decode video thumbnail for $androidUri")
            ImageFetchResult(bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
        }
    }
}
