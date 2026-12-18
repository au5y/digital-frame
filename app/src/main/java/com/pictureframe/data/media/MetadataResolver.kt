package com.pictureframe.data.media

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.util.LruCache
import com.pictureframe.data.dropbox.DropboxRepository
import com.pictureframe.data.dropbox.MediaKind
import com.pictureframe.data.dropbox.MediaTypes
import com.pictureframe.data.dropbox.PhotoMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale
import kotlin.coroutines.resume

data class PhotoInfo(val takenDate: LocalDate?, val place: String?)

/** Resolves capture date and place name for the overlay. Results live in memory only. */
class MetadataResolver(private val context: Context, private val dropbox: DropboxRepository) {

    private val metaCache = LruCache<String, PhotoMeta>(1000)
    private val noMeta = HashSet<String>()
    private val placeCache = LruCache<String, String>(500)

    suspend fun resolve(item: MediaItem, known: PhotoMeta?, wantPlace: Boolean): PhotoInfo {
        val meta = known?.takeUnless { it.isEmpty } ?: lookup(item)
        val place = if (wantPlace && meta?.lat != null && meta.lon != null) geocode(meta.lat, meta.lon) else null
        return PhotoInfo(meta?.takenDate, place)
    }

    private suspend fun lookup(item: MediaItem): PhotoMeta? {
        metaCache.get(item.id)?.let { return it }
        if (item.kind != MediaKind.IMAGE || MediaTypes.extension(item.name) in NO_EXIF) return null
        if (synchronized(noMeta) { item.id in noMeta }) return null
        val meta = runCatching { ExifReader.read(dropbox.head(item.path, ExifReader.HEAD_BYTES)) }.getOrNull()
        if (meta != null) metaCache.put(item.id, meta) else synchronized(noMeta) { noMeta += item.id }
        return meta
    }

    private suspend fun geocode(lat: Double, lon: Double): String? {
        if (!Geocoder.isPresent()) return null
        val key = String.format(Locale.US, "%.2f,%.2f", lat, lon)
        placeCache.get(key)?.let { return it }
        val geocoder = Geocoder(context, Locale.getDefault())
        val address: Address? = if (Build.VERSION.SDK_INT >= 33) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (cont.isActive) cont.resume(addresses.firstOrNull())
                    }

                    override fun onError(errorMessage: String?) {
                        if (cont.isActive) cont.resume(null)
                    }
                })
            }
        } else {
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                runCatching { geocoder.getFromLocation(lat, lon, 1)?.firstOrNull() }.getOrNull()
            }
        }
        val name = address?.let { a ->
            listOfNotNull(a.locality ?: a.subAdminArea, a.adminArea ?: a.countryName)
                .distinct().joinToString(", ").ifBlank { null }
        }
        name?.let { placeCache.put(key, it) }
        return name
    }

    private companion object {
        val NO_EXIF = setOf("png", "gif", "bmp")
    }
}
