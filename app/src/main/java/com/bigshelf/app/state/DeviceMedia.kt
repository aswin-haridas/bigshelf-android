package com.bigshelf.app.state

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.Photo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.coroutines.coroutineContext

/**
 * Reads local device images and videos via MediaStore, hashes them once (cached in SQLite by
 * MediaStore fingerprint), and checks `/api/v1/photos/uploads/known` so Home can show every
 * device photo and video that isn't backed up to BigShelf yet.
 */
object DeviceMedia {
    var unbackedUp by mutableStateOf<List<Photo>>(emptyList())
        private set
    var isScanning by mutableStateOf(false)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var scanJob: Job? = null
    private var debounceJob: Job? = null
    private var activeUserId: String? = null
    private var observerRegistered = false
    private var byId = emptyMap<String, Photo>()

    private val db by lazy {
        object : SQLiteOpenHelper(BigShelfApp.instance, "device-media.db", null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE hashes(media_uri TEXT PRIMARY KEY, fingerprint TEXT NOT NULL, sha256 TEXT NOT NULL)")
                db.execSQL("CREATE TABLE known_hashes(account TEXT NOT NULL, sha256 TEXT NOT NULL, PRIMARY KEY(account, sha256))")
                db.execSQL("CREATE TABLE synced_accounts(account TEXT PRIMARY KEY)")
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
    }

    init {
        scope.launch {
            PhotoEvents.invalidations
                .filter { keys -> keys.any { it in REFRESH_KEYS } }
                .collect { activeUserId?.let(::scheduleRefresh) }
        }
    }

    fun find(id: String): Photo? = byId[id]

    fun start(userId: String?) {
        activeUserId = userId
        if (userId == null || !hasAccess(BigShelfApp.instance)) {
            scanJob?.cancel()
            debounceJob?.cancel()
            unbackedUp = emptyList()
            byId = emptyMap()
            isScanning = false
            return
        }
        registerObserver()
        scheduleRefresh(userId, immediate = true)
    }

    fun refreshNow() {
        activeUserId?.let { start(it) }
    }

    fun clear() {
        activeUserId = null
        scanJob?.cancel()
        debounceJob?.cancel()
        unbackedUp = emptyList()
        byId = emptyMap()
        isScanning = false
    }

    private fun registerObserver() {
        if (observerRegistered) return
        observerRegistered = true
        val resolver = BigShelfApp.instance.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                activeUserId?.let { scheduleRefresh(it) }
            }
        }
        resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
    }

    private fun scheduleRefresh(userId: String, immediate: Boolean = false) {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            if (!immediate) delay(350)
            if (activeUserId != userId || !hasAccess(BigShelfApp.instance)) return@launch
            scanJob?.cancel()
            scanJob = scope.launch { runScan(userId) }
        }
    }

    private suspend fun runScan(userId: String) {
        val context = BigShelfApp.instance
        val api = BigShelfApp.api
        val account = "${api.baseUrl}|$userId"
        isScanning = true
        try {
            val scanned = withContext(Dispatchers.IO) { queryMediaStore(context) }
            if (scanned.isEmpty()) {
                publish(emptyList())
                return
            }

            val cachedHashes = withContext(Dispatchers.IO) { loadCachedHashes() }
            val (cachedKnown, everSynced) = withContext(Dispatchers.IO) { loadCachedKnown(account) }

            val hashed = HashMap<String, String>(scanned.size)
            val needHash = ArrayList<ScannedItem>()
            for (item in scanned) {
                val entry = cachedHashes[item.uriKey]
                if (entry != null && entry.first == item.fingerprint) {
                    hashed[item.uriKey] = entry.second
                } else {
                    needHash += item
                }
            }

            val known = if (everSynced) cachedKnown.toMutableSet() else HashSet()
            if (everSynced && hashed.isNotEmpty()) {
                publishUnbacked(scanned, hashed, known)
            }

            var serverSynced = true
            if (hashed.isNotEmpty()) {
                try {
                    val serverKnown = api.knownUploads(hashed.values.distinct())
                    known.clear()
                    known.addAll(serverKnown)
                    publishUnbacked(scanned, hashed, known)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    serverSynced = false
                }
            }

            for (batch in needHash.chunked(HASH_BATCH_SIZE)) {
                coroutineContext.ensureActive()
                val batchHashes = withContext(Dispatchers.IO) {
                    val computed = ArrayList<Pair<ScannedItem, String>>(batch.size)
                    for (item in batch) {
                        coroutineContext.ensureActive()
                        val digest = runCatching { sha256(item.uri) }.getOrNull() ?: continue
                        computed += item to digest
                    }
                    if (computed.isNotEmpty()) saveHashes(computed)
                    computed
                }
                if (batchHashes.isEmpty()) continue
                for ((item, digest) in batchHashes) hashed[item.uriKey] = digest
                if (serverSynced) {
                    try {
                        val batchKnown = api.knownUploads(batchHashes.map { it.second }.distinct())
                        known.addAll(batchKnown)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        serverSynced = false
                    }
                }
                if (serverSynced || everSynced) publishUnbacked(scanned, hashed, known)
            }

            if (serverSynced) {
                withContext(Dispatchers.IO) {
                    saveKnown(account, known)
                    pruneHashes(scanned.mapTo(HashSet()) { it.uriKey })
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            isScanning = false
        }
    }

    private fun publishUnbacked(scanned: List<ScannedItem>, hashed: Map<String, String>, known: Set<String>) {
        val list = scanned.mapNotNull { item ->
            val digest = hashed[item.uriKey] ?: return@mapNotNull null
            if (digest in known) null else item.photo
        }
        publish(list)
    }

    private fun publish(list: List<Photo>) {
        byId = list.associateBy { it.id }
        unbackedUp = list
    }

    private data class ScannedItem(
        val uri: Uri,
        val uriKey: String,
        val fingerprint: String,
        val takenMillis: Long,
        val photo: Photo,
    )

    private fun queryMediaStore(context: Context): List<ScannedItem> {
        if (!hasAccess(context)) return emptyList()
        val hasLocation = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED
        val projection = buildList {
            add(FileColumns._ID)
            add(FileColumns.MEDIA_TYPE)
            add(FileColumns.DISPLAY_NAME)
            add(FileColumns.MIME_TYPE)
            add(FileColumns.SIZE)
            add(FileColumns.DATE_MODIFIED)
            add(FileColumns.WIDTH)
            add(FileColumns.HEIGHT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(FileColumns.VOLUME_NAME)
                add(MediaStore.MediaColumns.DATE_TAKEN)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(FileColumns.GENERATION_MODIFIED)
            }
        }.toTypedArray()

        val selection = buildString {
            append("${FileColumns.MEDIA_TYPE} IN (${FileColumns.MEDIA_TYPE_IMAGE}, ${FileColumns.MEDIA_TYPE_VIDEO})")
            append(" AND ${FileColumns.SIZE} > 0")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) append(" AND ${MediaStore.MediaColumns.IS_PENDING} = 0")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) append(" AND ${MediaStore.MediaColumns.IS_TRASHED} = 0")
        }

        val zone = ZoneId.systemDefault()
        val items = ArrayList<ScannedItem>()
        context.contentResolver.query(
            MediaStore.Files.getContentUri("external"),
            projection,
            selection,
            null,
            "${FileColumns.DATE_MODIFIED} DESC, ${FileColumns._ID} DESC",
        )?.use { c ->
            val colId = c.getColumnIndexOrThrow(FileColumns._ID)
            val colType = c.getColumnIndexOrThrow(FileColumns.MEDIA_TYPE)
            val colName = c.getColumnIndexOrThrow(FileColumns.DISPLAY_NAME)
            val colMime = c.getColumnIndexOrThrow(FileColumns.MIME_TYPE)
            val colSize = c.getColumnIndexOrThrow(FileColumns.SIZE)
            val colMod = c.getColumnIndexOrThrow(FileColumns.DATE_MODIFIED)
            val colW = c.getColumnIndexOrThrow(FileColumns.WIDTH)
            val colH = c.getColumnIndexOrThrow(FileColumns.HEIGHT)
            val colVol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(FileColumns.VOLUME_NAME) else -1
            val colTaken = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN) else -1
            val colGen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(FileColumns.GENERATION_MODIFIED) else -1

            while (c.moveToNext()) {
                val id = c.getLong(colId)
                val mediaType = c.getInt(colType)
                val isVideo = mediaType == FileColumns.MEDIA_TYPE_VIDEO
                val volume = if (colVol >= 0) c.getString(colVol) ?: "external" else "external"
                val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    if (isVideo) MediaStore.Video.Media.getContentUri(volume) else MediaStore.Images.Media.getContentUri(volume)
                } else if (isVideo) {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                } else {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
                val uri = ContentUris.withAppendedId(collection, id)
                val size = c.getLong(colSize)
                val modified = c.getLong(colMod)
                val dateTaken = if (colTaken >= 0 && !c.isNull(colTaken)) c.getLong(colTaken) else 0L
                val generation = if (colGen >= 0) c.getLong(colGen) else 0L
                val takenMillis = when {
                    dateTaken > 0L -> dateTaken
                    modified > 0L -> modified * 1000L
                    else -> 0L
                }
                val iso = takenMillis.takeIf { it > 0L }?.let {
                    OffsetDateTime.ofInstant(Instant.ofEpochMilli(it), zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                }
                val filename = c.getString(colName) ?: "${if (isVideo) "video" else "photo"}_$id"
                val mime = c.getString(colMime) ?: if (isVideo) "video/*" else "image/*"
                val width = c.getInt(colW).takeIf { it > 0 }
                val height = c.getInt(colH).takeIf { it > 0 }
                val safeVol = volume.replace('/', '_')
                val localId = "local:${if (isVideo) 'v' else 'i'}:$safeVol:$id"
                val uriStr = uri.toString()
                items += ScannedItem(
                    uri = uri,
                    uriKey = uriStr,
                    fingerprint = "$size:$modified:$generation:$hasLocation",
                    takenMillis = takenMillis,
                    photo = Photo(
                        id = localId,
                        filename = filename,
                        thumbnailUrl = uriStr,
                        url = uriStr,
                        createdAt = iso,
                        takenAt = iso,
                        width = width,
                        height = height,
                        mimeType = mime,
                        sizeBytes = size,
                        isVideo = isVideo,
                    ),
                )
            }
        }
        items.sortByDescending { it.takenMillis }
        return items
    }

    private fun sha256(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        BigShelfApp.api.openOriginal(uri).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun loadCachedHashes(): Map<String, Pair<String, String>> {
        val map = HashMap<String, Pair<String, String>>()
        db.readableDatabase.rawQuery("SELECT media_uri,fingerprint,sha256 FROM hashes", null).use { c ->
            while (c.moveToNext()) map[c.getString(0)] = c.getString(1) to c.getString(2)
        }
        return map
    }

    private fun saveHashes(entries: List<Pair<ScannedItem, String>>) {
        val writable = db.writableDatabase
        writable.beginTransaction()
        try {
            val stmt = writable.compileStatement("INSERT OR REPLACE INTO hashes(media_uri,fingerprint,sha256) VALUES(?,?,?)")
            for ((item, digest) in entries) {
                stmt.clearBindings()
                stmt.bindString(1, item.uriKey)
                stmt.bindString(2, item.fingerprint)
                stmt.bindString(3, digest)
                stmt.executeInsert()
            }
            writable.setTransactionSuccessful()
        } finally {
            writable.endTransaction()
        }
    }

    private fun pruneHashes(liveUris: Set<String>) {
        val stale = ArrayList<String>()
        db.readableDatabase.rawQuery("SELECT media_uri FROM hashes", null).use { c ->
            while (c.moveToNext()) {
                val uri = c.getString(0)
                if (uri !in liveUris) stale += uri
            }
        }
        if (stale.isEmpty()) return
        val writable = db.writableDatabase
        writable.beginTransaction()
        try {
            for (uri in stale) writable.delete("hashes", "media_uri=?", arrayOf(uri))
            writable.setTransactionSuccessful()
        } finally {
            writable.endTransaction()
        }
    }

    private fun loadCachedKnown(account: String): Pair<Set<String>, Boolean> {
        val readable = db.readableDatabase
        val everSynced = readable.rawQuery("SELECT 1 FROM synced_accounts WHERE account=?", arrayOf(account)).use { it.moveToFirst() }
        val known = HashSet<String>()
        readable.rawQuery("SELECT sha256 FROM known_hashes WHERE account=?", arrayOf(account)).use { c ->
            while (c.moveToNext()) known += c.getString(0)
        }
        return known to everSynced
    }

    private fun saveKnown(account: String, known: Set<String>) {
        val writable = db.writableDatabase
        writable.beginTransaction()
        try {
            writable.delete("known_hashes", "account=?", arrayOf(account))
            val stmt = writable.compileStatement("INSERT OR REPLACE INTO known_hashes(account,sha256) VALUES(?,?)")
            for (hash in known) {
                stmt.clearBindings()
                stmt.bindString(1, account)
                stmt.bindString(2, hash)
                stmt.executeInsert()
            }
            writable.execSQL("INSERT OR REPLACE INTO synced_accounts(account) VALUES(?)", arrayOf<Any>(account))
            writable.setTransactionSuccessful()
        } finally {
            writable.endTransaction()
        }
    }

    private const val HASH_BATCH_SIZE = 25
    private val REFRESH_KEYS = setOf("photos", "bin-photos", "archive-photos", "photo")

    val requestedPermissions: Array<String> = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.ACCESS_MEDIA_LOCATION,
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> arrayOf(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.ACCESS_MEDIA_LOCATION,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun hasAccess(context: Context): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
            granted(context, Manifest.permission.READ_MEDIA_IMAGES) ||
                granted(context, Manifest.permission.READ_MEDIA_VIDEO) ||
                granted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
            granted(context, Manifest.permission.READ_MEDIA_IMAGES) ||
                granted(context, Manifest.permission.READ_MEDIA_VIDEO)
        else -> granted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

internal fun photoInstant(iso: String?): Instant? = iso?.let {
    runCatching { OffsetDateTime.parse(it).toInstant() }
        .getOrElse { _ -> runCatching { LocalDateTime.parse(it).atOffset(ZoneOffset.UTC).toInstant() }.getOrNull() }
}

/**
 * Merges [local] unbacked-up device items into [cloud] feed photos chronologically by
 * capture/creation time while preserving [cloud] order. When [gateByOldestCloud] is true
 * (more cloud pages exist), local items older than [oldestCloud] wait until cloud paging
 * reaches their dates so scrolling still triggers page fetches cleanly.
 */
internal fun mergeHomePhotos(
    cloud: List<Photo>,
    local: List<Photo>,
    oldestCloud: Instant?,
    gateByOldestCloud: Boolean,
): List<Photo> {
    if (local.isEmpty()) return cloud
    val eligible = if (gateByOldestCloud) {
        if (oldestCloud == null) return cloud
        local.filter { (photoInstant(it.takenAt ?: it.createdAt) ?: Instant.EPOCH) >= oldestCloud }
    } else {
        local
    }
    if (eligible.isEmpty()) return cloud
    if (cloud.isEmpty()) return eligible

    val result = ArrayList<Photo>(cloud.size + eligible.size)
    var li = 0
    for (c in cloud) {
        val ct = photoInstant(c.takenAt ?: c.createdAt) ?: Instant.EPOCH
        while (li < eligible.size) {
            val lt = photoInstant(eligible[li].takenAt ?: eligible[li].createdAt) ?: Instant.EPOCH
            if (lt < ct) break
            result += eligible[li++]
        }
        result += c
    }
    while (li < eligible.size) result += eligible[li++]
    return result
}
