package com.pictureframe

import com.pictureframe.data.dropbox.MediaKind
import com.pictureframe.data.onedrive.Graph
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GraphTest {
    @Test fun urlsAddressItemsByPath() {
        assertEquals("${Graph.BASE}/me/drive/root/children", Graph.itemUrl("", "/children"))
        assertEquals(
            "${Graph.BASE}/me/drive/root:/Pictures/Caf%C3%A9%20%231:/thumbnails/0/c256x256_crop/content",
            Graph.itemUrl("/Pictures/Café #1", "/thumbnails/0/c256x256_crop/content"),
        )
        assertEquals("${Graph.BASE}/me/drive/root:/A%2BB", Graph.itemUrl("/A+B"))
        assertTrue(Graph.searchUrl("", "Mom's").contains("search(q='Mom%27%27s')"))
    }

    @Test fun parentPathIsDecoded() {
        val item = JSONObject("""{"parentReference":{"path":"/drive/root:/Pictures/Caf%C3%A9%20%231/A+B"}}""")
        assertEquals("/Pictures/Café #1/A+B", Graph.parentPath(item))
        assertEquals("", Graph.parentPath(JSONObject("""{"parentReference":{"path":"/drive/root:"}}""")))
        assertNull(Graph.parentPath(JSONObject("""{"parentReference":{"id":"x"}}""")))
    }

    @Test fun parsesFilesFoldersAndPhotoInfo() {
        val photo = JSONObject(
            """{"id":"ABC!1","name":"IMG_1.HEIC","size":12345,"file":{"mimeType":"image/heic"},
               "fileSystemInfo":{"lastModifiedDateTime":"2024-05-01T12:34:56Z"},
               "photo":{"takenDateTime":"2023-07-04T18:00:00Z"},
               "location":{"latitude":40.7,"longitude":-74.0}}""",
        )
        val f = Graph.file(photo, "/Pictures")!!
        assertEquals("ABC!1", f.id)
        assertEquals("/Pictures/IMG_1.HEIC", f.path)
        assertEquals(MediaKind.IMAGE, f.kind)
        assertEquals(1714566896000L, f.modified)
        val meta = Graph.meta(photo)!!
        assertEquals(LocalDate.of(2023, 7, 4), meta.takenDate)
        assertEquals(40.7, meta.lat!!, 1e-9)

        assertNull(Graph.file(JSONObject("""{"id":"2","name":"notes.txt","file":{}}"""), ""))
        assertNull(Graph.meta(JSONObject("""{"id":"3","name":"a.jpg","file":{}}""")))
        val folder = JSONObject("""{"id":"4","name":"Trips","folder":{"childCount":3}}""")
        assertTrue(Graph.isFolder(folder))
        assertEquals("/Trips", Graph.folder(folder, "").path)
    }
}
