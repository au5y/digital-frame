package com.pictureframe.data.media

import androidx.exifinterface.media.ExifInterface
import com.pictureframe.data.dropbox.PhotoMeta
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object ExifReader {
    /** Bytes downloaded from the start of a photo. */
    const val HEAD_BYTES = 256L * 1024

    private val EXIF_DATE = DateTimeFormatter.ofPattern("yyyy:MM:dd")

    fun read(bytes: ByteArray): PhotoMeta? = runCatching {
        val exif = ExifInterface(ByteArrayInputStream(bytes))
        val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
        val date = raw?.take(10)?.let { runCatching { LocalDate.parse(it, EXIF_DATE) }.getOrNull() }
        val latLon = exif.latLong
        PhotoMeta(date, latLon?.get(0), latLon?.get(1)).takeUnless { it.isEmpty }
    }.getOrNull()
}
