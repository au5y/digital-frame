package com.pictureframe.data.dropbox

import java.io.File

/** Everything the app reads from Dropbox. [DropboxRepository] is the real implementation. */
interface MediaSource {
    suspend fun accountName(): String
    suspend fun listFolder(path: String): FolderListing
    suspend fun searchFolders(query: String, under: String): List<FolderEntry>
    suspend fun listMedia(path: String, recursive: Boolean): Snapshot
    suspend fun changes(cursor: String): Changes
    suspend fun thumbnail(path: String, large: Boolean): Pair<ByteArray, PhotoMeta?>
    /** Small (256px) JPEG for folder previews. */
    suspend fun previewThumbnail(path: String): ByteArray
    suspend fun download(path: String): ByteArray
    suspend fun head(path: String, length: Long): ByteArray
    suspend fun downloadTo(path: String, target: File)
    suspend fun temporaryLink(path: String): String
}
