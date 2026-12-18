package com.pictureframe.data.offline

import android.content.Context
import com.pictureframe.data.dropbox.DropboxRepository
import com.pictureframe.data.dropbox.MediaKind
import com.pictureframe.data.dropbox.PhotoMeta
import com.pictureframe.data.media.ExifReader
import com.pictureframe.data.media.MediaItem
import com.pictureframe.image.ScreenInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/**
 * Opt-in Offline Mode. Saves screen-sized stills and full videos into app-private storage
 * (excluded from backup). Nothing is written here unless Offline Mode is on.
 */
class OfflineStore(
    private val context: Context,
    private val dropbox: DropboxRepository,
    private val scope: CoroutineScope,
) {
    data class Progress(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val failed: Int = 0)

    private val dir = File(context.filesDir, "offline")
    private val metaFile get() = File(dir, META)
    private val manifestFile get() = File(dir, MANIFEST)
    private val meta = ConcurrentHashMap<String, PhotoMeta>()
    private var job: Job? = null

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()
    private val _usedBytes = MutableStateFlow(0L)
    val usedBytes: StateFlow<Long> = _usedBytes.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            loadMeta()
            _usedBytes.value = measure()
        }
    }

    fun stillFile(item: MediaItem) = File(dir, key(item.path) + ".jpg")
    fun videoFile(path: String) = File(dir, key(path) + ".vid")
    fun meta(item: MediaItem): PhotoMeta? = meta[item.path]

    fun startSync(items: List<MediaItem>, sourceKey: String) {
        val previous = job
        job = scope.launch(Dispatchers.IO) {
            previous?.cancelAndJoin()
            sync(items, sourceKey)
        }
    }

    /** Turns Offline Mode off: stops any download and deletes every saved file. */
    suspend fun disable() {
        job?.cancelAndJoin()
        job = null
        withContext(Dispatchers.IO) { dir.deleteRecursively() }
        meta.clear()
        _usedBytes.value = 0
        _progress.value = Progress()
    }

    /** Items saved by the last sync of [sourceKey], for starting without a network. */
    suspend fun manifest(sourceKey: String): List<MediaItem>? = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(manifestFile.readText())
            if (root.getString("source") != sourceKey) return@runCatching null
            val arr = root.getJSONArray("items")
            (0 until arr.length()).map { arr.getJSONObject(it).toItem() }
                .filter { stillFile(it).exists() || (it.kind == MediaKind.VIDEO && videoFile(it.path).exists()) }
        }.getOrNull()
    }

    private suspend fun sync(items: List<MediaItem>, sourceKey: String) {
        dir.mkdirs()
        val large = ScreenInfo.largeThumbnails(context)
        val keep = hashSetOf(META, MANIFEST)
        var failed = 0
        _progress.value = Progress(true, 0, items.size, 0)
        for ((i, item) in items.withIndex()) {
            currentCoroutineContext().ensureActive()
            val still = stillFile(item)
            keep += still.name
            try {
                if (!still.exists()) {
                    val (bytes, m) = dropbox.thumbnail(item.path, large)
                    writeAtomic(still) { it.writeBytes(bytes) }
                    val resolved = m ?: if (item.kind == MediaKind.IMAGE) {
                        runCatching { ExifReader.read(dropbox.head(item.path, ExifReader.HEAD_BYTES)) }.getOrNull()
                    } else null
                    resolved?.let { meta[item.path] = it }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (item.kind == MediaKind.IMAGE) failed++
            }
            val videoPath = if (item.kind == MediaKind.VIDEO) item.path else item.motionPath
            if (videoPath != null) {
                val video = videoFile(videoPath)
                keep += video.name
                try {
                    if (!video.exists()) writeAtomic(video) { dropbox.downloadTo(videoPath, it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                }
            }
            _progress.value = Progress(true, i + 1, items.size, failed)
            if (i % 10 == 0) _usedBytes.value = measure()
        }
        dir.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
        val paths = items.mapTo(HashSet()) { it.path }
        meta.keys.retainAll(paths)
        saveMeta()
        saveManifest(items, sourceKey)
        _usedBytes.value = measure()
        _progress.value = Progress(false, items.size, items.size, failed)
    }

    private suspend fun writeAtomic(target: File, write: suspend (File) -> Unit) {
        val tmp = File(dir, target.name + ".part")
        try {
            write(tmp)
            if (!tmp.renameTo(target)) error("rename failed")
        } finally {
            tmp.delete()
        }
    }

    private fun measure(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun loadMeta() = runCatching {
        val root = JSONObject(metaFile.readText())
        root.keys().forEach { path ->
            val o = root.getJSONObject(path)
            meta[path] = PhotoMeta(
                takenDate = if (o.has("d")) LocalDate.ofEpochDay(o.getLong("d")) else null,
                lat = if (o.has("lat")) o.getDouble("lat") else null,
                lon = if (o.has("lon")) o.getDouble("lon") else null,
            )
        }
    }

    private fun saveMeta() {
        val root = JSONObject()
        meta.forEach { (path, m) ->
            root.put(path, JSONObject().apply {
                m.takenDate?.let { put("d", it.toEpochDay()) }
                m.lat?.let { put("lat", it) }
                m.lon?.let { put("lon", it) }
            })
        }
        metaFile.writeText(root.toString())
    }

    private fun saveManifest(items: List<MediaItem>, sourceKey: String) {
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        manifestFile.writeText(JSONObject().put("source", sourceKey).put("items", arr).toString())
    }

    private fun MediaItem.toJson() = JSONObject()
        .put("id", id).put("path", path).put("display", displayPath).put("name", name)
        .put("kind", kind.name).put("size", size).put("modified", modified)
        .apply { motionPath?.let { put("motion", it) } }

    private fun JSONObject.toItem() = MediaItem(
        id = getString("id"), path = getString("path"), displayPath = getString("display"),
        name = getString("name"), kind = MediaKind.valueOf(getString("kind")),
        size = getLong("size"), modified = getLong("modified"),
        motionPath = optString("motion").ifEmpty { null },
    )

    private companion object {
        const val META = "meta.json"
        const val MANIFEST = "manifest.json"

        fun key(path: String): String =
            MessageDigest.getInstance("SHA-1").digest(path.toByteArray())
                .joinToString("") { "%02x".format(it) }
    }
}
