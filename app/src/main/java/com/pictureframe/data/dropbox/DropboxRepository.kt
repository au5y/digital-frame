package com.pictureframe.data.dropbox

import com.dropbox.core.DbxException
import com.dropbox.core.InvalidAccessTokenException
import com.dropbox.core.RetryException
import com.dropbox.core.oauth.DbxOAuthException
import com.dropbox.core.v2.DbxClientV2
import com.dropbox.core.v2.files.DeletedMetadata
import com.dropbox.core.v2.files.FileMetadata
import com.dropbox.core.v2.files.FolderMetadata
import com.dropbox.core.v2.files.PathOrLink
import com.dropbox.core.v2.files.ThumbnailFormat
import com.dropbox.core.v2.files.ThumbnailMode
import com.dropbox.core.v2.files.ThumbnailQuality
import com.dropbox.core.v2.files.ThumbnailSize
import com.pictureframe.data.auth.DropboxAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneOffset

class DropboxRepository(private val auth: DropboxAuth) {

    private suspend fun <T> call(block: (DbxClientV2) -> T): T = withContext(Dispatchers.IO) {
        var last: DbxException? = null
        repeat(4) {
            try {
                return@withContext block(auth.client())
            } catch (e: InvalidAccessTokenException) {
                auth.signOutLocal(); throw e
            } catch (e: DbxOAuthException) {
                auth.signOutLocal(); throw e
            } catch (e: RetryException) { // includes 429 RateLimitException
                last = e
                delay(e.backoffMillis.coerceIn(1_000L, 60_000L))
            }
        }
        throw last!!
    }

    suspend fun accountName(): String = call { it.users().currentAccount.name.displayName }

    /** Direct children of [path] ("" is the Dropbox root). */
    suspend fun listFolder(path: String): FolderListing = call { c ->
        val folders = mutableListOf<FolderEntry>()
        var images = 0
        var videos = 0
        var r = c.files().listFolder(path)
        while (true) {
            for (m in r.entries) when (m) {
                is FolderMetadata -> folders += FolderEntry(m.name, m.pathLower ?: continue, m.pathDisplay ?: m.name)
                is FileMetadata -> when (MediaTypes.kindOf(m.name)) {
                    MediaKind.IMAGE -> images++
                    MediaKind.VIDEO -> videos++
                    null -> Unit
                }
            }
            if (!r.hasMore) break
            r = c.files().listFolderContinue(r.cursor)
        }
        FolderListing(folders.sortedBy { it.name.lowercase() }, images, videos)
    }

    suspend fun listMedia(path: String, recursive: Boolean): Snapshot = call { c ->
        val out = mutableListOf<RemoteFile>()
        var r = c.files().listFolderBuilder(path).withRecursive(recursive).withLimit(2000L).start()
        while (true) {
            r.entries.forEach { m -> (m as? FileMetadata)?.toRemote()?.let(out::add) }
            if (!r.hasMore) break
            r = c.files().listFolderContinue(r.cursor)
        }
        Snapshot(out, r.cursor)
    }

    /** Throws ListFolderContinueErrorException with isReset when the cursor expired. */
    suspend fun changes(cursor: String): Changes = call { c ->
        val ups = mutableListOf<RemoteFile>()
        val dels = mutableListOf<String>()
        var r = c.files().listFolderContinue(cursor)
        while (true) {
            for (m in r.entries) when (m) {
                is FileMetadata -> m.toRemote()?.let(ups::add)
                is DeletedMetadata -> m.pathLower?.let(dels::add)
                else -> Unit
            }
            if (!r.hasMore) break
            r = c.files().listFolderContinue(r.cursor)
        }
        Changes(ups, dels, r.cursor)
    }

    /** Screen-sized JPEG (works for HEIC and videos) plus media info when Dropbox has it. */
    suspend fun thumbnail(path: String, large: Boolean): Pair<ByteArray, PhotoMeta?> = call { c ->
        c.files().getThumbnailV2Builder(PathOrLink.path(path))
            .withFormat(ThumbnailFormat.JPEG)
            .withSize(if (large) ThumbnailSize.W3200H2400 else ThumbnailSize.W2048H1536)
            .withMode(ThumbnailMode.BESTFIT)
            .withQuality(ThumbnailQuality.QUALITY_90)
            .start()
            .use { d -> d.inputStream.readBytes() to d.result.fileMetadata?.photoMeta() }
    }

    /** Whole file into memory. */
    suspend fun download(path: String): ByteArray = call { c ->
        c.files().download(path).use { it.inputStream.readBytes() }
    }

    /** First [length] bytes, enough for EXIF in most photos. */
    suspend fun head(path: String, length: Long): ByteArray = call { c ->
        c.files().downloadBuilder(path).range(0, length).start().use { it.inputStream.readBytes() }
    }

    suspend fun downloadTo(path: String, target: File) = call { c ->
        c.files().download(path).use { d -> target.outputStream().use { d.inputStream.copyTo(it) } }
    }

    suspend fun temporaryLink(path: String): String = call { it.files().getTemporaryLink(path).link }

    private fun FileMetadata.toRemote(): RemoteFile? {
        val kind = MediaTypes.kindOf(name) ?: return null
        val path = pathLower ?: return null
        return RemoteFile(id, path, pathDisplay ?: path, name, kind, size, clientModified.time)
    }

    private fun FileMetadata.photoMeta(): PhotoMeta? {
        val info = mediaInfo?.takeIf { it.isMetadata }?.metadataValue ?: return null
        val date = info.timeTaken?.toInstant()?.atOffset(ZoneOffset.UTC)?.toLocalDate()
        return PhotoMeta(date, info.location?.latitude, info.location?.longitude).takeUnless { it.isEmpty }
    }
}
