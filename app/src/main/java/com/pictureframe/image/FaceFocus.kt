package com.pictureframe.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.media.FaceDetector
import androidx.compose.ui.geometry.Offset

/**
 * Finds the faces in a photo with Android's built-in detector, on the tablet, and returns
 * their center as fractions of the photo's width and height. Falls back to the middle.
 */
object FaceFocus {
    private const val WIDTH = 480
    private const val MAX_FACES = 8
    val CENTER = Offset(0.5f, 0.5f)

    fun find(src: Bitmap): Offset = runCatching { detect(src) }.getOrNull() ?: CENTER

    private fun detect(src: Bitmap): Offset? {
        if (src.width < 2 || src.height < 2) return null
        // The detector needs RGB_565 and an even width.
        val w = (minOf(WIDTH, src.width) / 2) * 2
        val h = (src.height.toLong() * w / src.width).toInt().coerceAtLeast(1)
        val small = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        Canvas(small).drawBitmap(
            src, null, android.graphics.Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG),
        )
        val faces = arrayOfNulls<FaceDetector.Face>(MAX_FACES)
        val found = FaceDetector(w, h, MAX_FACES).findFaces(small, faces)
        small.recycle()
        if (found <= 0) return null
        // Weight each face by its size so the main subjects count most.
        var sx = 0f; var sy = 0f; var sw = 0f
        val mid = PointF()
        for (i in 0 until found) {
            val f = faces[i] ?: continue
            if (f.confidence() < 0.3f) continue
            f.getMidPoint(mid)
            val weight = f.eyesDistance()
            sx += mid.x * weight; sy += mid.y * weight; sw += weight
        }
        if (sw <= 0f) return null
        return Offset((sx / sw / w).coerceIn(0f, 1f), (sy / sw / h).coerceIn(0f, 1f))
    }
}
