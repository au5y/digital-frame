package com.pictureframe.data.media

import com.pictureframe.data.dropbox.MediaKind
import com.pictureframe.data.dropbox.MediaTypes
import com.pictureframe.data.dropbox.RemoteFile

/** One slide. A Live Photo is an IMAGE with [motionPath] pointing at its paired .mov. */
data class MediaItem(
    val id: String,
    val path: String,
    val displayPath: String,
    val name: String,
    val kind: MediaKind,
    val size: Long,
    val modified: Long,
    val motionPath: String? = null,
)

object LibraryBuilder {
    private const val MAX_MOTION_BYTES = 25L * 1024 * 1024
    private val LIVE_STILL = setOf("heic", "heif", "jpg", "jpeg")

    fun build(files: Collection<RemoteFile>): List<MediaItem> {
        val out = ArrayList<MediaItem>(files.size)
        for (group in files.groupBy { it.path.substringBeforeLast('.') }.values) {
            val still = group.singleOrNull { it.kind == MediaKind.IMAGE }
            val motion = group.singleOrNull { it.kind == MediaKind.VIDEO }
            val isLive = group.size == 2 && still != null && motion != null &&
                MediaTypes.extension(still.name) in LIVE_STILL &&
                MediaTypes.extension(motion.name) == "mov" &&
                motion.size <= MAX_MOTION_BYTES
            if (isLive) {
                out += still.toItem(motionPath = motion.path)
            } else {
                group.mapTo(out) { it.toItem() }
            }
        }
        return out
    }

    private fun RemoteFile.toItem(motionPath: String? = null) =
        MediaItem(id, path, displayPath, name, kind, size, modified, motionPath)
}
