package com.pictureframe.data.onedrive

import com.pictureframe.data.auth.OneDriveAuth
import com.pictureframe.data.dropbox.Changes
import com.pictureframe.data.dropbox.CursorResetException
import com.pictureframe.data.dropbox.FolderEntry
import com.pictureframe.data.dropbox.FolderListing
import com.pictureframe.data.dropbox.MediaKind
import com.pictureframe.data.dropbox.MediaSource
import com.pictureframe.data.dropbox.NoThumbnailException
import com.pictureframe.data.dropbox.PhotoMeta
import com.pictureframe.data.dropbox.RemoteFile
import com.pictureframe.data.dropbox.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** An error response from Microsoft Graph. */
class GraphException(val code: Int, message: String) : IOException("OneDrive error $code: $message")

/** OneDrive through Microsoft Graph. Items are addressed by their path, like Dropbox. */
class OneDriveRepository(private val auth: OneDriveAuth) : MediaSource {

    override val serviceName = "OneDrive"
    // Graph download URLs last about an hour.
    override val linkTtlMs = 45 * 60_000L

    /** Capture date and GPS from listings, so thumbnails don't need a second request. */
    private val metaByPath = ConcurrentHashMap<String, PhotoMeta>()

    override suspend fun accountName(): String {
        val me = json("${Graph.BASE}/me?\$select=displayName,userPrincipalName")
        return me.optString("displayName").ifBlank { me.optString("userPrincipalName") }
    }

    override suspend fun listFolder(path: String): FolderListing {
        val folders = mutableListOf<FolderEntry>()
        val media = mutableListOf<RemoteFile>()
        children(path) { item ->
            if (Graph.isFolder(item)) folders += Graph.folder(item, path)
            else Graph.file(item, path)?.let { media += remember(it, item) }
        }
        return FolderListing(
            folders.sortedBy { it.name.lowercase() },
            media.count { it.kind == MediaKind.IMAGE },
            media.count { it.kind == MediaKind.VIDEO },
            media.sortedByDescending { it.modified },
        )
    }

    override suspend fun searchFolders(query: String, under: String): List<FolderEntry> {
        val items = json(Graph.searchUrl(under, query)).optJSONArray("value") ?: return emptyList()
        val out = mutableListOf<FolderEntry>()
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            if (!Graph.isFolder(item)) continue
            // Search results may leave out the folder's path; look it up when they do.
            val parent = Graph.parentPath(item) ?: runCatching {
                Graph.parentPath(json("${Graph.BASE}/me/drive/items/${item.getString("id")}?\$select=id,parentReference"))
            }.getOrNull() ?: continue
            val entry = Graph.folder(item, parent)
            if (under.isEmpty() || entry.path.startsWith("$under/", ignoreCase = true)) out += entry
            if (out.size >= MAX_SEARCH) break
        }
        return out
    }

    override suspend fun listMedia(path: String, recursive: Boolean): Snapshot {
        val out = mutableListOf<RemoteFile>()
        val queue = ArrayDeque(listOf(path))
        while (queue.isNotEmpty() && out.size < MAX_FILES) {
            val dir = queue.removeFirst()
            children(dir) { item ->
                if (Graph.isFolder(item)) {
                    if (recursive) queue.addLast(Graph.folder(item, dir).path)
                } else Graph.file(item, dir)?.let { out += remember(it, item) }
            }
        }
        return Snapshot(out, FULL_LIST)
    }

    /** Graph has no cheap per-folder change feed for every account type: re-list instead. */
    override suspend fun changes(cursor: String): Changes = throw CursorResetException()

    override suspend fun thumbnail(path: String, large: Boolean): Pair<ByteArray, PhotoMeta?> {
        val size = if (large) "c3200x2400" else "c2048x1536"
        return thumb(path, size) to metaByPath[path]
    }

    override suspend fun previewThumbnail(path: String): ByteArray = thumb(path, "c256x256_crop")

    private suspend fun thumb(path: String, size: String): ByteArray = try {
        bytes(Graph.itemUrl(path, "/thumbnails/0/$size/content"))
    } catch (e: GraphException) {
        if (e.code == 404) throw NoThumbnailException(e) else throw e
    }

    override suspend fun download(path: String): ByteArray = bytes(Graph.itemUrl(path, "/content"))

    override suspend fun head(path: String, length: Long): ByteArray =
        request(Graph.itemUrl(path, "/content"), mapOf("Range" to "bytes=0-${length - 1}")) { c ->
            c.inputStream.use { it.readBytes() }
        }

    override suspend fun downloadTo(path: String, target: File) {
        request(Graph.itemUrl(path, "/content")) { c ->
            c.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
        }
    }

    override suspend fun temporaryLink(path: String): String =
        json(Graph.itemUrl(path)).optString("@microsoft.graph.downloadUrl").ifBlank {
            throw IOException("OneDrive gave no download link for $path")
        }

    private fun remember(file: RemoteFile, item: JSONObject): RemoteFile {
        Graph.meta(item)?.let { metaByPath[file.path] = it }
        return file
    }

    /** Every child of [path], following @odata.nextLink pages. */
    private suspend fun children(path: String, each: (JSONObject) -> Unit) {
        var url: String? = Graph.childrenUrl(path)
        while (url != null) {
            currentCoroutineContext().ensureActive()
            val page = json(url)
            val items = page.optJSONArray("value")
            if (items != null) for (i in 0 until items.length()) each(items.getJSONObject(i))
            url = page.optString("@odata.nextLink").takeIf { it.isNotBlank() }
        }
    }

    private suspend fun json(url: String): JSONObject =
        request(url) { c -> JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }) }

    private suspend fun bytes(url: String): ByteArray = request(url) { c -> c.inputStream.use { it.readBytes() } }

    /**
     * GET with the access token. Refreshes the token once on 401, waits on 429/503,
     * and follows download redirects without sending the token to the download host.
     */
    private suspend fun <T> request(
        url: String,
        headers: Map<String, String> = emptyMap(),
        read: (HttpURLConnection) -> T,
    ): T = withContext(Dispatchers.IO) {
        var forceRefresh = false
        var last: IOException? = null
        repeat(4) {
            val token = auth.accessToken(forceRefresh)
            val conn = open(url, headers).apply { setRequestProperty("Authorization", "Bearer $token") }
            try {
                when (val code = conn.responseCode) {
                    in 200..299 -> return@withContext read(conn)
                    301, 302, 303, 307, 308 -> {
                        val location = conn.getHeaderField("Location") ?: throw GraphException(code, "redirect")
                        return@withContext plain(location, headers, read)
                    }
                    401 -> { forceRefresh = true; last = error(conn, code) }
                    429, 503, 509 -> {
                        last = error(conn, code)
                        delay((conn.getHeaderField("Retry-After")?.toLongOrNull() ?: 2L).coerceIn(1L, 60L) * 1000L)
                    }
                    else -> throw error(conn, code)
                }
            } finally {
                conn.disconnect()
            }
        }
        throw last ?: IOException("OneDrive request failed")
    }

    /** Pre-authenticated download URL: no token. */
    private fun <T> plain(url: String, headers: Map<String, String>, read: (HttpURLConnection) -> T): T {
        val conn = open(url, headers)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw error(conn, code)
            return read(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String, headers: Map<String, String>) =
        (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 60_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }

    private fun error(conn: HttpURLConnection, code: Int): GraphException {
        val body = runCatching { conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        val message = body?.let { runCatching { JSONObject(it).getJSONObject("error").optString("message") }.getOrNull() }
        return GraphException(code, message?.takeIf { it.isNotBlank() } ?: conn.responseMessage ?: "request failed")
    }

    private companion object {
        const val FULL_LIST = "full"
        const val MAX_FILES = 50_000
        const val MAX_SEARCH = 50
    }
}
