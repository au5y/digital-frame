package com.pictureframe.data.dropbox

import java.io.File

/**
 * Everything the app reads from a cloud drive: [DropboxRepository] or [OneDriveRepository].
 * Paths are folder paths as the user sees them ("" is the root).
 */
interface MediaSource {
    /** Shown in the UI, e.g. "Dropbox". */
    val serviceName: String get() = "Dropbox"
    /** How long a [temporaryLink] can be reused. */
    val linkTtlMs: Long get() = 3 * 60 * 60_000L

    suspend fun accountName(): String
    suspend fun listFolder(path: String): FolderListing
    suspend fun searchFolders(query: String, under: String): List<FolderEntry>
    suspend fun listMedia(path: String, recursive: Boolean): Snapshot
    /** Throws [CursorResetException] when a full re-list is needed. */
    suspend fun changes(cursor: String): Changes
    /** Throws [NoThumbnailException] when the service can't make one. */
    suspend fun thumbnail(path: String, large: Boolean): Pair<ByteArray, PhotoMeta?>
    /** Small (256px) JPEG for folder previews. */
    suspend fun previewThumbnail(path: String): ByteArray
    suspend fun download(path: String): ByteArray
    suspend fun head(path: String, length: Long): ByteArray
    suspend fun downloadTo(path: String, target: File)
    suspend fun temporaryLink(path: String): String
}
