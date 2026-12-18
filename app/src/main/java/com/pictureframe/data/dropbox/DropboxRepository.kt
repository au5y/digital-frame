package com.pictureframe.data.dropbox

import com.dropbox.core.DbxException
import com.dropbox.core.InvalidAccessTokenException
import com.dropbox.core.RetryException
import com.dropbox.core.oauth.DbxOAuthException
import com.dropbox.core.v2.DbxClientV2
import com.dropbox.core.v2.files.DeletedMetadata
import com.dropbox.core.v2.files.FileCategory
import com.dropbox.core.v2.files.FileMetadata
import com.dropbox.core.v2.files.FolderMetadata
import com.dropbox.core.v2.files.ListFolderContinueErrorException
import com.dropbox.core.v2.files.SearchOptions
import com.pictureframe.data.auth.DropboxAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

class DropboxRepository(private val auth: DropboxAuth) : MediaSource {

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

    override suspend fun accountName(): String = call { it.users().currentAccount.name.displayName }

    /** Direct children of [path] ("" is the Dropbox root). */
    override suspend fun listFolder(path: String): FolderListing = call { c ->
        val folders = mutableListOf<FolderEntry>()
        val media = mutableListOf<RemoteFile>()
        var images = 0
        var videos = 0
        var r = c.files().listFolder(path)
        while (true) {
            for (m in r.entries) when (m) {
                is FolderMetadata -> folders += FolderEntry(m.name, m.pathLower ?: continue, m.pathDisplay ?: m.name)
                is FileMetadata -> m.toRemote()?.let { file ->
                    media += file
                    if (file.kind == MediaKind.IMAGE) images++ else videos++
                }
            }
            if (!r.hasMore) break
            r = c.files().listFolderContinue(r.cursor)
        }
        FolderListing(
            folders.sortedBy { it.name.lowercase() }, images, videos,
            media.sortedByDescending { it.modified },
        )
    }

    /** Folders whose name matches [query], anywhere under [under] ("" = all of Dropbox). */
    override suspend fun searchFolders(query: String, under: String): List<FolderEntry> = call { c ->
        val options = SearchOptions.newBuilder()
            .withFileCategories(listOf(FileCategory.FOLDER))
            .withFilenameOnly(true)
            .withMaxResults(100L)
            .apply { if (under.isNotEmpty()) withPath(under) }
            .build()
        c.files().searchV2Builder(query).withOptions(options).start().matches
            .mapNotNull { it.metadata?.takeIf { m -> m.isMetadata }?.metadataValue as? FolderMetadata }
            .mapNotNull { m -> m.pathLower?.let { FolderEntry(m.name, it, m.pathDisplay ?: it) } }
    }

    override suspend fun listMedia(path: String, recursive: Boolean): Snapshot = call { c ->
        val out = mutableListOf<RemoteFile>()
        var r = c.files().listFolderBuilder(path).withRecursive(recursive).withLimit(2000L).start()
        while (true) {
            r.entries.forEach { m -> (m as? FileMetadata)?.toRemote()?.let(out::add) }
            if (!r.hasMore) break
            r = c.files().listFolderContinue(r.cursor)
        }
        Snapshot(out, r.cursor)
    }

    override suspend fun changes(cursor: String): Changes = try {
        changesRaw(cursor)
    } catch (e: ListFolderContinueErrorException) {
        if (e.errorValue.isReset) throw CursorResetException() else throw e
    }

    private suspend fun changesRaw(cursor: String): Changes = call { c ->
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
    override suspend fun thumbnail(path: String, large: Boolean): Pair<ByteArray, PhotoMeta?> = try {
        rawThumbnail(path, if (large) "w3200h2400" else "w2048h1536", "bestfit")
    } catch (e: ThumbnailApi.HttpError) {
        // 409 = Dropbox can't thumbnail this file (very large or unusual).
        if (e.code == 409) throw NoThumbnailException(e) else throw e
    }

    override suspend fun previewThumbnail(path: String): ByteArray =
        rawThumbnail(path, "w256h256", "fitone_bestfit").first

    /** See [ThumbnailApi]: bypasses the SDK, with token refresh and 429 back-off. */
    private suspend fun rawThumbnail(path: String, size: String, mode: String): Pair<ByteArray, PhotoMeta?> =
        withContext(Dispatchers.IO) {
            var forceRefresh = false
            var last: Exception? = null
            repeat(4) {
                try {
                    val token = try {
                        auth.accessToken(forceRefresh)
                    } catch (e: InvalidAccessTokenException) {
                        auth.signOutLocal(); throw e
                    } catch (e: DbxOAuthException) {
                        auth.signOutLocal(); throw e
                    }
                    return@withContext ThumbnailApi.fetch(token, path, size, mode)
                } catch (e: ThumbnailApi.HttpError) {
                    last = e
                    when (e.code) {
                        401 -> forceRefresh = true
                        429, 503 -> delay((e.retryAfterSeconds ?: 2L).coerceIn(1L, 60L) * 1000L)
                        else -> throw e
                    }
                }
            }
            throw last!!
        }

    /** Whole file into memory. */
    override suspend fun download(path: String): ByteArray = call { c ->
        c.files().download(path).use { it.inputStream.readBytes() }
    }

    /** First [length] bytes, enough for EXIF in most photos. */
    override suspend fun head(path: String, length: Long): ByteArray = call { c ->
        c.files().downloadBuilder(path).range(0, length).start().use { it.inputStream.readBytes() }
    }

    override suspend fun downloadTo(path: String, target: File) {
        call { c -> c.files().download(path).use { d -> target.outputStream().use { d.inputStream.copyTo(it) } } }
    }

    override suspend fun temporaryLink(path: String): String = call { it.files().getTemporaryLink(path).link }

    private fun FileMetadata.toRemote(): RemoteFile? {
        val kind = MediaTypes.kindOf(name) ?: return null
        val path = pathLower ?: return null
        return RemoteFile(id, path, pathDisplay ?: path, name, kind, size, clientModified.time)
    }

}
