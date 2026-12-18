package com.pictureframe.ui.frame

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.pictureframe.data.settings.PhotoDisplay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Where and how large the photo is drawn inside the screen. */
internal data class Placement(val left: Float, val top: Float, val scale: Float)

internal object PhotoLayout {
    /** Extra zoom for Zoom mode at the end of the slide. */
    const val ZOOM_END = 1.15f
    /** Minimum room to move in Pan mode, as a fraction of the screen. */
    const val PAN_MIN_TRAVEL = 0.08f

    /**
     * @param focus point of interest in the photo, as fractions (0..1) of its width and height.
     * @param progress 0 at the start of the slide, 1 at the end.
     * @param panForward which way Pan mode travels along its axis.
     */
    fun place(
        mode: PhotoDisplay,
        image: Size,
        screen: Size,
        focus: Offset,
        progress: Float,
        panForward: Boolean,
    ): Placement {
        if (image.width <= 0f || image.height <= 0f || screen.width <= 0f || screen.height <= 0f) {
            return Placement(0f, 0f, 1f)
        }
        val fit = min(screen.width / image.width, screen.height / image.height)
        val fill = max(screen.width / image.width, screen.height / image.height)
        return when (mode) {
            PhotoDisplay.FIT -> centered(image, screen, fit)
            PhotoDisplay.CROP -> centered(image, screen, fill)
            PhotoDisplay.FOCUS -> around(image, screen, fill, focus)
            PhotoDisplay.ZOOM -> around(image, screen, fill * (1f + (ZOOM_END - 1f) * progress), focus)
            PhotoDisplay.PAN -> {
                // Enlarge slightly when the photo matches the screen shape, so there is room to move.
                val minW = screen.width * (1f + PAN_MIN_TRAVEL)
                val minH = screen.height * (1f + PAN_MIN_TRAVEL)
                val scale = max(fill, min(minW / image.width, minH / image.height))
                val w = image.width * scale
                val h = image.height * scale
                val t = if (panForward) progress else 1f - progress
                // Travel along whichever axis has the most spare room.
                if (w - screen.width >= h - screen.height) {
                    Placement(-(w - screen.width) * t, (screen.height - h) / 2f, scale)
                } else {
                    Placement((screen.width - w) / 2f, -(h - screen.height) * t, scale)
                }
            }
        }
    }

    private fun centered(image: Size, screen: Size, scale: Float) = Placement(
        (screen.width - image.width * scale) / 2f,
        (screen.height - image.height * scale) / 2f,
        scale,
    )

    /** Fills the screen with [focus] as near the middle as the photo's edges allow. */
    private fun around(image: Size, screen: Size, scale: Float, focus: Offset): Placement {
        val w = image.width * scale
        val h = image.height * scale
        fun axis(view: Float, size: Float, f: Float): Float =
            if (size <= view) (view - size) / 2f else (view / 2f - f * size).coerceIn(view - size, 0f)
        return Placement(axis(screen.width, w, focus.x), axis(screen.height, h, focus.y), scale)
    }

    fun animated(mode: PhotoDisplay) = mode == PhotoDisplay.PAN || mode == PhotoDisplay.ZOOM
}

/**
 * Draws a photo using one of the [PhotoDisplay] modes. Pan and Zoom move slowly over
 * [durationMs] and hold still while [playing] is false.
 */
@Composable
internal fun PhotoView(
    bitmap: ImageBitmap,
    description: String,
    mode: PhotoDisplay,
    focus: Offset,
    durationMs: Long,
    playing: Boolean,
    key: Long,
    modifier: Modifier = Modifier,
) {
    val progress = remember(key) { Animatable(0f) }
    val panForward = remember(key) { key % 2L == 0L }
    val animated = PhotoLayout.animated(mode)
    LaunchedEffect(key, playing, animated, durationMs) {
        if (!animated || !playing || progress.value >= 1f) return@LaunchedEffect
        val remaining = ((1f - progress.value) * durationMs).toInt().coerceAtLeast(1)
        progress.animateTo(1f, tween(remaining, easing = LinearEasing))
    }
    val imageSize = Size(bitmap.width.toFloat(), bitmap.height.toFloat())
    Canvas(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .semantics {
                contentDescription = description
                role = Role.Image
            },
    ) {
        val p = PhotoLayout.place(mode, imageSize, size, focus, if (animated) progress.value else 0f, panForward)
        translate(p.left, p.top) {
            drawImage(
                bitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(bitmap.width, bitmap.height),
                dstSize = IntSize((bitmap.width * p.scale).roundToInt(), (bitmap.height * p.scale).roundToInt()),
                filterQuality = FilterQuality.High,
            )
        }
    }
}
