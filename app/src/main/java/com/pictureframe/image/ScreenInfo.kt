package com.pictureframe.image

import android.content.Context

object ScreenInfo {
    /** Longest screen edge in pixels. */
    fun longEdge(context: Context): Int =
        context.resources.displayMetrics.let { maxOf(it.widthPixels, it.heightPixels) }

    /** Use Dropbox's 3200x2400 thumbnails on screens wider than 2048px. */
    fun largeThumbnails(context: Context) = longEdge(context) > 2100
}
