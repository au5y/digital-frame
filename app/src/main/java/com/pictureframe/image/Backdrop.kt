package com.pictureframe.image

import android.graphics.Bitmap
import androidx.core.graphics.scale

/** Tiny, blurred, darkened copy of a photo used to fill the letterbox area. */
object Backdrop {
    private const val WIDTH = 64
    private const val RADIUS = 3
    private const val PASSES = 3
    private const val DARKEN = 0.6f

    fun from(src: Bitmap): Bitmap {
        val w = WIDTH
        val h = (src.height.toLong() * WIDTH / src.width.coerceAtLeast(1)).toInt().coerceIn(1, 4 * WIDTH)
        val small = src.scale(w, h, filter = true)
        var px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        repeat(PASSES) {
            px = blur(px, w, h, horizontal = true)
            px = blur(px, w, h, horizontal = false)
        }
        for (i in px.indices) {
            val c = px[i]
            val r = ((c shr 16 and 0xFF) * DARKEN).toInt()
            val g = ((c shr 8 and 0xFF) * DARKEN).toInt()
            val b = ((c and 0xFF) * DARKEN).toInt()
            px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun blur(src: IntArray, w: Int, h: Int, horizontal: Boolean): IntArray {
        val out = IntArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            var r = 0; var g = 0; var b = 0; var n = 0
            for (k in -RADIUS..RADIUS) {
                val sx = if (horizontal) (x + k).coerceIn(0, w - 1) else x
                val sy = if (horizontal) y else (y + k).coerceIn(0, h - 1)
                val c = src[sy * w + sx]
                r += c shr 16 and 0xFF; g += c shr 8 and 0xFF; b += c and 0xFF; n++
            }
            out[y * w + x] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
        return out
    }
}
