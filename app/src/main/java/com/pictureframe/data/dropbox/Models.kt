package com.pictureframe.data.dropbox

import java.time.LocalDate

enum class MediaKind { IMAGE, VIDEO }

object MediaTypes {
    private val IMAGE = setOf("jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "bmp")
    private val VIDEO = setOf("mp4", "mov", "m4v", "3gp", "webm", "mkv")

    fun extension(name: String) = name.substringAfterLast('.', "").lowercase()

    fun kindOf(name: String): MediaKind? = when (extension(name)) {
        in IMAGE -> MediaKind.IMAGE
        in VIDEO -> MediaKind.VIDEO
        else -> null
    }
}

data class FolderEntry(val name: String, val path: String, val display: String)

data class FolderListing(
    val folders: List<FolderEntry>,
    val imageCount: Int,
    val videoCount: Int,
    /** Photos and videos directly in this folder, newest first (for previews). */
    val media: List<RemoteFile> = emptyList(),
)

/** A media file as listed by Dropbox. */
data class RemoteFile(
    val id: String,
    val path: String, // path_lower
    val displayPath: String,
    val name: String,
    val kind: MediaKind,
    val size: Long,
    val modified: Long, // client_modified, epoch millis
)

/** The change cursor is no longer valid; the caller should list everything again. */
class CursorResetException : java.io.IOException("Change cursor expired")

/** The service can't make a thumbnail for this file; the original can be used instead. */
class NoThumbnailException(cause: Throwable? = null) : java.io.IOException("No thumbnail available", cause)

data class Snapshot(val files: List<RemoteFile>, val cursor: String)

data class Changes(val upserts: List<RemoteFile>, val deletedPaths: List<String>, val cursor: String)

/** Capture date and GPS for a photo or video, when known. */
data class PhotoMeta(val takenDate: LocalDate?, val lat: Double?, val lon: Double?) {
    val isEmpty get() = takenDate == null && lat == null
}
