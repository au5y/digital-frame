package com.pictureframe

import com.pictureframe.data.dropbox.ThumbnailApi
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThumbnailApiTest {
    @Test fun argHasOnlyAcceptedFields() {
        val json = JSONObject(ThumbnailApi.arg("/Family/photo.jpg", "w2048h1536", "bestfit"))
        assertEquals(setOf("resource", "format", "size", "mode"), json.keys().asSequence().toSet())
        assertFalse(json.toString().contains("quality"))
        assertEquals("/Family/photo.jpg", json.getJSONObject("resource").getString("path"))
        assertEquals("w2048h1536", json.getJSONObject("size").getString(".tag"))
    }

    @Test fun argIsAsciiForHeaders() {
        val arg = ThumbnailApi.arg("/Fotos/Café ☀.jpg", "w256h256", "fitone_bestfit")
        assertTrue(arg.all { it.code < 0x7F })
        assertEquals("/Fotos/Café ☀.jpg", JSONObject(arg).getJSONObject("resource").getString("path"))
    }

    @Test fun parsesMediaInfo() {
        val header = """{"file_metadata":{"name":"a.jpg","media_info":{".tag":"metadata","metadata":
            {".tag":"photo","time_taken":"2024-07-04T18:30:00Z","location":{"latitude":40.7,"longitude":-74.0}}}}}"""
        val meta = ThumbnailApi.parseMeta(header)!!
        assertEquals(LocalDate.of(2024, 7, 4), meta.takenDate)
        assertEquals(40.7, meta.lat!!, 0.0001)
        assertNull(ThumbnailApi.parseMeta("""{"file_metadata":{"name":"a.jpg"}}"""))
        assertNull(ThumbnailApi.parseMeta(null))
    }
}
