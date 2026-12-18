package com.pictureframe

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.pictureframe.data.dropbox.Changes
import com.pictureframe.data.dropbox.FolderEntry
import com.pictureframe.data.dropbox.FolderListing
import com.pictureframe.data.dropbox.MediaKind
import com.pictureframe.data.dropbox.MediaSource
import com.pictureframe.data.dropbox.PhotoMeta
import com.pictureframe.data.dropbox.RemoteFile
import com.pictureframe.data.dropbox.Snapshot
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate

/** In-memory stand-in for Dropbox. */
class FakeSource(
    private val videos: Boolean = false,
    private val failDownloads: Boolean = false,
) : MediaSource {
    val calls: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    private val folders = mapOf(
        "" to listOf(FolderEntry("Family", "/family", "/Family"), FolderEntry("Trips", "/trips", "/Trips")),
        "/family" to listOf(FolderEntry("2024", "/family/2024", "/Family/2024")),
        "/family/2024" to emptyList(),
        "/trips" to emptyList(),
    )

    private fun files(path: String): List<RemoteFile> {
        val photos = (1..4).map { i ->
            RemoteFile("id:$path/$i", "$path/photo$i.jpg", "$path/photo$i.jpg", "photo$i.jpg", MediaKind.IMAGE, 1000, i * 1000L)
        }
        val clip = RemoteFile("id:$path/clip", "$path/clip.mp4", "$path/clip.mp4", "clip.mp4", MediaKind.VIDEO, 5000, 9000)
        return if (videos) photos + clip else photos
    }

    override suspend fun accountName() = "Test User"

    override suspend fun listFolder(path: String): FolderListing {
        calls += "listFolder $path"
        return FolderListing(folders[path] ?: error("no folder $path"), 4, if (videos) 1 else 0, files(path))
    }

    override suspend fun searchFolders(query: String, under: String): List<FolderEntry> {
        calls += "search $query in '$under'"
        return folders.values.flatten().filter {
            it.name.contains(query, ignoreCase = true) && it.path.startsWith(under)
        }
    }

    override suspend fun listMedia(path: String, recursive: Boolean): Snapshot {
        calls += "listMedia $path recursive=$recursive"
        return Snapshot(files(path), "cursor-1")
    }

    override suspend fun changes(cursor: String) = Changes(emptyList(), emptyList(), cursor)

    override suspend fun thumbnail(path: String, large: Boolean): Pair<ByteArray, PhotoMeta?> {
        calls += "thumbnail $path"
        if (failDownloads) throw java.io.IOException("missing_scope: files.content.read")
        val bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.rgb(path.hashCode() and 0xFF, 120, 200))
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return out.toByteArray() to PhotoMeta(LocalDate.of(2024, 7, 4), 40.7, -74.0)
    }

    override suspend fun previewThumbnail(path: String): ByteArray {
        calls += "preview $path"
        return thumbnail(path, false).first
    }

    override suspend fun download(path: String) = thumbnail(path, false).first.also {
        if (failDownloads) throw java.io.IOException("missing_scope: files.content.read")
    }
    override suspend fun head(path: String, length: Long) = ByteArray(0)
    override suspend fun downloadTo(path: String, target: File) = target.writeBytes(ByteArray(10))
    override suspend fun temporaryLink(path: String) = "https://example.invalid/$path"
}
