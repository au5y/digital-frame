package com.pictureframe.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.LruCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import com.pictureframe.data.dropbox.MediaSource
import com.pictureframe.data.dropbox.MediaKind
import com.pictureframe.data.dropbox.PhotoMeta
import com.pictureframe.data.dropbox.NoThumbnailException
import com.pictureframe.data.media.MediaItem
import com.pictureframe.data.offline.OfflineStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.IOException

class LoadedImage(
    val bitmap: ImageBitmap,
    val backdrop: ImageBitmap,
    val meta: PhotoMeta?,
    val byteCount: Int,
    /** Where the faces are, as fractions of width and height; the middle if none. */
    val focus: Offset = FaceFocus.CENTER,
)

/**
 * Fetches screen-sized images into RAM. Nothing is written to disk; the LRU cache holds only
 * the current and next few slides. Offline Mode files are read when present.
 */
class FrameImageLoader(
    private val context: Context,
    private val dropbox: MediaSource,
    private val offline: OfflineStore,
    private val scope: CoroutineScope,
) {
    private val large = ScreenInfo.largeThumbnails(context)
    private val maxDim = if (large) 3200 else 2048

    private val cache = object : LruCache<String, LoadedImage>(cacheBytes()) {
        override fun sizeOf(key: String, value: LoadedImage) = value.byteCount
    }
    private val inflight = HashMap<String, Deferred<LoadedImage>>()

    suspend fun load(item: MediaItem): LoadedImage {
        cache.get(item.id)?.let { return it }
        val deferred = synchronized(inflight) {
            inflight[item.id] ?: scope.async(Dispatchers.IO, start = CoroutineStart.LAZY) { fetch(item) }.also { d ->
                inflight[item.id] = d
                d.invokeOnCompletion { synchronized(inflight) { inflight.remove(item.id) } }
                d.start()
            }
        }
        return deferred.await().also { cache.put(item.id, it) }
    }

    fun clear() = cache.evictAll()

    private suspend fun fetch(item: MediaItem): LoadedImage {
        val saved = offline.stillFile(item)
        val (bytes, meta) = if (saved.exists()) {
            saved.readBytes() to offline.meta(item)
        } else {
            try {
                dropbox.thumbnail(item.path, large)
            } catch (e: NoThumbnailException) {
                // Fall back to the original, in memory only.
                if (item.kind == MediaKind.IMAGE && item.size <= MAX_ORIGINAL_BYTES) {
                    dropbox.download(item.path) to null
                } else throw e
            }
        }
        return withContext(Dispatchers.Default) {
            try {
                decode(bytes, meta)
            } catch (e: OutOfMemoryError) {
                // Skip the slide instead of crashing the frame.
                cache.evictAll()
                throw IOException("Image too large to display", e)
            }
        }
    }

    private fun decode(bytes: ByteArray, meta: PhotoMeta?): LoadedImage {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: throw IOException("Could not decode image")

        val rotation = runCatching { ExifInterface(ByteArrayInputStream(bytes)).rotationDegrees }.getOrDefault(0)
        val bitmap = if (rotation != 0) {
            Bitmap.createBitmap(
                decoded, 0, 0, decoded.width, decoded.height,
                Matrix().apply { postRotate(rotation.toFloat()) }, true,
            )
        } else decoded

        val backdrop = Backdrop.from(bitmap)
        return LoadedImage(
            bitmap.asImageBitmap(), backdrop.asImageBitmap(), meta,
            bitmap.allocationByteCount + backdrop.allocationByteCount,
            FaceFocus.find(bitmap),
        )
    }

    private fun cacheBytes(): Int {
        val max = Runtime.getRuntime().maxMemory()
        return (max / 4).coerceAtMost(160L * 1024 * 1024).toInt()
    }

    private companion object {
        const val MAX_ORIGINAL_BYTES = 40L * 1024 * 1024
    }
}
