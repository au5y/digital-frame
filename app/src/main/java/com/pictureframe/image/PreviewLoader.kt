package com.pictureframe.image

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.pictureframe.data.dropbox.MediaSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Small folder-preview thumbnails, kept in memory only. */
class PreviewLoader(private val source: MediaSource) {
    private val cache = LruCache<String, ImageBitmap>(300)
    private val limit = Semaphore(4)

    fun clear() = cache.evictAll()

    suspend fun load(path: String): ImageBitmap? {
        cache.get(path)?.let { return it }
        return try {
            limit.withPermit {
                val bytes = source.previewThumbnail(path)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }?.also { cache.put(path, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
