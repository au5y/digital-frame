package com.pictureframe

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.pictureframe.data.settings.PhotoDisplay
import com.pictureframe.ui.frame.PhotoLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoLayoutTest {
    private val screen = Size(1600f, 1000f)
    private val portrait = Size(1000f, 2000f)
    private val center = Offset(0.5f, 0.5f)
    private val eps = 0.01f

    private fun place(mode: PhotoDisplay, image: Size = portrait, focus: Offset = center, progress: Float = 0f, forward: Boolean = true) =
        PhotoLayout.place(mode, image, screen, focus, progress, forward)

    @Test fun fitShowsWholePhotoCentered() {
        val p = place(PhotoDisplay.FIT)
        assertEquals(0.5f, p.scale, eps) // 2000 tall into 1000
        assertEquals((1600f - 500f) / 2f, p.left, eps)
        assertEquals(0f, p.top, eps)
    }

    @Test fun cropFillsCentered() {
        val p = place(PhotoDisplay.CROP)
        assertEquals(1.6f, p.scale, eps) // 1000 wide into 1600
        assertEquals(0f, p.left, eps)
        assertEquals((1000f - 3200f) / 2f, p.top, eps)
    }

    @Test fun focusCentersOnFacesWithinEdges() {
        val high = place(PhotoDisplay.FOCUS, focus = Offset(0.5f, 0.25f))
        assertEquals(1.6f, high.scale, eps)
        assertEquals(1000f / 2f - 0.25f * 3200f, high.top, eps) // face at 800px lands mid-screen
        // A face at the very top can't go past the photo's edge.
        assertEquals(0f, place(PhotoDisplay.FOCUS, focus = Offset(0.5f, 0f)).top, eps)
        assertEquals(1000f - 3200f, place(PhotoDisplay.FOCUS, focus = Offset(0.5f, 1f)).top, eps)
    }

    @Test fun zoomGrowsOverTheSlide() {
        val start = place(PhotoDisplay.ZOOM, progress = 0f)
        val end = place(PhotoDisplay.ZOOM, progress = 1f)
        assertEquals(1.6f, start.scale, eps)
        assertEquals(1.6f * PhotoLayout.ZOOM_END, end.scale, eps)
    }

    @Test fun panTravelsAcrossTheLongAxis() {
        val start = place(PhotoDisplay.PAN, progress = 0f)
        val end = place(PhotoDisplay.PAN, progress = 1f)
        assertEquals(0f, start.top, eps)
        assertEquals(1000f - 3200f, end.top, eps)
        val back = place(PhotoDisplay.PAN, progress = 0f, forward = false)
        assertEquals(1000f - 3200f, back.top, eps)
    }

    @Test fun panHasRoomEvenWhenPhotoMatchesScreen() {
        val same = Size(1600f, 1000f)
        val start = place(PhotoDisplay.PAN, image = same, progress = 0f)
        val end = place(PhotoDisplay.PAN, image = same, progress = 1f)
        assertTrue(start.scale > 1f)
        assertTrue(end.left < start.left - 50f)
        // Always covers the screen.
        assertTrue(1600f * end.scale + end.left >= 1600f - eps)
    }
}
