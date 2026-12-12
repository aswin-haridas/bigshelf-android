package com.bigshelf.app.data

import android.app.ActivityManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bigshelf.app.BigShelfApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.longOrNull

/** Launch checks are interactive. Periodic updates require prior permission and unmetered data. */
object Updater {
    private val installMutex = kotlinx.coroutines.sync.Mutex()
    fun lastResult(context: Context): String? = context.getSharedPreferences("bigshelf-updater", Context.MODE_PRIVATE).getString("result", null)
    private const val WORK = "self-update"
    internal val confirmation = MutableStateFlow<Intent?>(null)
    internal val outcome = MutableStateFlow<String?>(null)
    private const val LATEST = "https://api.github.com/repos/aswin-haridas/bigshelf-android/releases/latest"

    fun schedule(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val request = PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun supported() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    /** The system's "Install unknown apps" page for BigShelf, where the one-time switch lives. */
    fun allowIntent(context: Context) =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    // "v1.18.0" -> [1, 18, 0]
    private fun parts(version: String) = version.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }

    fun isNewer(tag: String, current: String): Boolean {
        val a = parts(tag)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    // Visible or foreground: installing now would kill the app under the user
    private fun onScreen() = ActivityManager.RunningAppProcessInfo()
        .also(ActivityManager::getMyMemoryState)
        .importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE

    internal data class Asset(val url: String, val size: Long, val digest: String)
    internal data class Release(val tag: String, val apk: Asset, val patch: Asset?)

    internal fun availableRelease(json: String, current: String): Release? {
        val release = Json.parseToJsonElement(json).jsonObject
        val tag = release["tag_name"]?.jsonPrimitive?.content ?: return null
        if (!Regex("""v[0-9]+\.[0-9]+\.[0-9]+""").matches(tag) || !isNewer(tag, current)) return null
        val base = "https://github.com/aswin-haridas/bigshelf-android/releases/download/$tag/"
        val assets = release["assets"]?.jsonArray ?: return null
        fun asset(name: String): Asset? {
            val item = assets.firstOrNull { it.jsonObject["name"]?.jsonPrimitive?.content == name }?.jsonObject ?: return null
            val url = item["browser_download_url"]?.jsonPrimitive?.content ?: return null
            val size = item["size"]?.jsonPrimitive?.longOrNull ?: return null
            val digest = item["digest"]?.jsonPrimitive?.content ?: return null
            if (url != base + name || size <= 0 || !Regex("sha256:[a-f0-9]{64}").matches(digest)) return null
            return Asset(url, size, digest)
        }
        val apk = asset("bigshelf.apk") ?: asset("bigshelf-${tag.drop(1)}.apk") ?: return null
        val patch = asset("bigshelf-from-v$current.delta")?.takeIf { it.size < apk.size }
        return Release(tag, apk, patch)
    }

    private fun verify(file: File, asset: Asset) {
        check(file.length() == asset.size)
        check(file.sha256().joinToString("", prefix = "sha256:") { "%02x".format(it) } == asset.digest)
    }

    private fun download(asset: Asset, file: File) {
        BigShelfApp.api.bareClient.newCall(Request.Builder().url(asset.url).build()).execute().use { res ->
            check(res.isSuccessful) { "download ${res.code}" }
            file.outputStream().use { res.body!!.byteStream().copyTo(it) }
        }
    }

    internal fun prepare(base: File, release: Release, apk: File, fetch: (Asset, File) -> Unit = ::download) {
        release.patch?.let { patch ->
            val delta = File.createTempFile("update", ".delta", apk.parentFile)
            try {
                fetch(patch, delta)
                verify(delta, patch)
                apk.outputStream().buffered().use { out ->
                    delta.inputStream().use { applyDelta(base, it, out, release.apk.size) }
                }
                verify(apk, release.apk)
                return
            } catch (_: Exception) {
                // A missing patch, a different installed APK or a checksum mismatch needs the full file.
            } finally {
                delta.delete()
            }
        }
        fetch(release.apk, apk)
        verify(apk, release.apk)
    }

    internal suspend fun checkRelease(): Release? = withContext(Dispatchers.IO) {
        BigShelfApp.api.bareClient.newCall(Request.Builder().url(LATEST).build()).execute().use {
            check(it.isSuccessful) { "releases ${it.code}" }
            availableRelease(it.body!!.string(), com.bigshelf.app.BuildConfig.VERSION_NAME)
        }
    }

    internal suspend fun install(context: Context, release: Release, interactive: Boolean) =
        withContext(Dispatchers.IO) {
            installMutex.withLock {
                if (!interactive && onScreen()) return@withLock
                check(canInstall(context))
                val apk = File.createTempFile("update", ".apk", context.cacheDir)
                try {
                    prepare(File(context.applicationInfo.sourceDir), release, apk)
                    if (interactive || !onScreen()) commit(context, apk, interactive)
                } finally {
                    apk.delete()
                }
            }
        }

    private fun commit(context: Context, apk: File, interactive: Boolean) {
        val installer = context.packageManager.packageInstaller
        val prefs = context.getSharedPreferences("bigshelf-updater", Context.MODE_PRIVATE)
        val existing = prefs.getInt("session", -1)
        if (installer.getSessionInfo(existing) != null) {
            val age = System.currentTimeMillis() - prefs.getLong("started", 0)
            if (!interactive && age < TimeUnit.DAYS.toMillis(1)) return
            installer.abandonSession(existing)
        }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(if (interactive) PackageInstaller.SessionParams.USER_ACTION_REQUIRED
                    else PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        prefs.edit().putInt("session", id).putLong("started", System.currentTimeMillis()).apply()
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val status = PendingIntent.getBroadcast(
                    context, id, Intent(context, UpdateStatusReceiver::class.java),
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                session.commit(status.intentSender)
            }
        } catch (e: Exception) {
            installer.abandonSession(id)
            throw e
        }
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Failures (offline, GitHub rate limit) just wait for the next run
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                if (Updater.canInstall(applicationContext)) {
                    Updater.checkRelease()?.let { Updater.install(applicationContext, it, interactive = false) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) { Log.w("Updater", "Update check failed", e) }
        }
        return Result.success()
    }
}


/** Explicit PendingIntent target: installation failures and confirmation requests are observable. */
class UpdateStatusReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = when (status) {
            PackageInstaller.STATUS_SUCCESS -> "Update installed successfully"
            PackageInstaller.STATUS_PENDING_USER_ACTION -> "Waiting for Android installation confirmation"
            else -> "Update could not be installed. Try again."
        }
        val prefs = context.getSharedPreferences("bigshelf-updater", Context.MODE_PRIVATE)
        if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != prefs.getInt("session", -1)) return
        prefs.edit().putString("result", message).apply()
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Updater.confirmation.value = null
            Updater.outcome.value = message
            prefs.edit().remove("session").apply()
            androidx.core.app.NotificationManagerCompat.from(context).cancel(3)
            return
        }
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            Updater.confirmation.value = confirmation
            val manager = androidx.core.app.NotificationManagerCompat.from(context)
            manager.createNotificationChannel(androidx.core.app.NotificationChannelCompat.Builder(
                "updates", androidx.core.app.NotificationManagerCompat.IMPORTANCE_DEFAULT).setName("Updates").build())
            val action = PendingIntent.getActivity(context, 0, confirmation,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            if (Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(context,
                    android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                manager.notify(3, androidx.core.app.NotificationCompat.Builder(context, "updates")
                    .setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("Finish BigShelf update")
                    .setContentText(message).setContentIntent(action).setAutoCancel(true).build())
            }
        }
    }
}
