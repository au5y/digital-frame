package com.pictureframe

import com.pictureframe.data.dropbox.MediaKind
import com.pictureframe.data.dropbox.RemoteFile
import com.pictureframe.data.media.LibraryBuilder
import com.pictureframe.data.media.MediaItem
import com.pictureframe.data.media.Playlist
import com.pictureframe.data.settings.SlideOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistTest {
    private fun item(n: Int) = MediaItem("id$n", "/p/$n.jpg", "/p/$n.jpg", "$n.jpg", MediaKind.IMAGE, 1, n.toLong())
    private val items = (1..10).map(::item)

    @Test fun shuffleShowsEveryItemOncePerCycle() {
        val p = Playlist().apply { rebuild(items, SlideOrder.SHUFFLE, null) }
        repeat(3) {
            val cycle = (1..10).map { p.next()!!.id }
            assertEquals(10, cycle.toSet().size)
        }
    }

    @Test fun sortedWrapsAround() {
        val p = Playlist().apply { rebuild(items, SlideOrder.DATE, null) }
        val seq = (1..12).map { p.next()!!.id }
        assertEquals(listOf("id1", "id2"), seq.takeLast(2))
    }

    @Test fun previousGoesBack() {
        val p = Playlist().apply { rebuild(items, SlideOrder.NAME, null) }
        val a = p.next(); p.next()
        assertEquals(a, p.previous())
    }

    @Test fun rebuildKeepsPositionInSortedMode() {
        val p = Playlist().apply { rebuild(items, SlideOrder.DATE, null) }
        repeat(4) { p.next() } // at id4
        p.rebuild(items.filter { it.id != "id4" }, SlideOrder.DATE, item(4))
        assertEquals("id5", p.next()!!.id)
    }

    @Test fun shuffleRebuildAddsNewItemsWithoutRepeating() {
        val p = Playlist().apply { rebuild(items, SlideOrder.SHUFFLE, null) }
        val seen = (1..5).map { p.next()!!.id }.toMutableSet()
        p.rebuild(items + item(11), SlideOrder.SHUFFLE, null)
        repeat(6) { seen += p.next()!!.id }
        assertEquals(11, seen.size)
    }

    @Test fun emptyPlaylist() {
        assertNull(Playlist().next())
    }

    @Test fun pairsLivePhotos() {
        fun f(name: String, kind: MediaKind, size: Long = 1) =
            RemoteFile(name, "/a/$name", "/A/$name", name, kind, size, 0)
        val built = LibraryBuilder.build(
            listOf(
                f("img_1.heic", MediaKind.IMAGE), f("img_1.mov", MediaKind.VIDEO),
                f("img_2.jpg", MediaKind.IMAGE),
                f("clip.mp4", MediaKind.VIDEO),
            )
        )
        assertEquals(3, built.size)
        assertEquals("/a/img_1.mov", built.first { it.name == "img_1.heic" }.motionPath)
    }
}
