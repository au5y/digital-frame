package com.pictureframe.data.onedrive

import com.pictureframe.data.dropbox.FolderEntry
import com.pictureframe.data.dropbox.MediaTypes
import com.pictureframe.data.dropbox.PhotoMeta
import com.pictureframe.data.dropbox.RemoteFile
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneOffset

/** Microsoft Graph URLs and JSON for OneDrive items, addressed by path ("" is the root). */
object Graph {
    const val BASE = "https://graph.microsoft.com/v1.0"
    const val SELECT =
        "id,name,size,file,folder,photo,location,video,lastModifiedDateTime,fileSystemInfo,parentReference"

    /** URL of the item at [path], plus [suffix] such as "/children" or "/content". */
    fun itemUrl(path: String, suffix: String = ""): String =
        if (path.isEmpty() || path == "/") "$BASE/me/drive/root$suffix"
        else "$BASE/me/drive/root:${encodePath(path)}" + (if (suffix.isEmpty()) "" else ":$suffix")

    fun childrenUrl(path: String) = itemUrl(path, "/children") + "?\$top=200&\$select=$SELECT"

    fun searchUrl(under: String, query: String): String {
        val q = encodeSegment(query.replace("'", "''"))
        return itemUrl(under, "/search(q='$q')") + "?\$top=100&\$select=$SELECT"
    }

    fun encodePath(path: String): String =
        "/" + path.trim('/').split('/').joinToString("/") { encodeSegment(it) }

    /** Percent-encodes one path segment (UTF-8), leaving only unreserved characters as-is. */
    fun encodeSegment(s: String): String {
        val out = StringBuilder()
        for (b in s.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            if (c < 0x80 && (c.toChar().isLetterOrDigit() || c.toChar() in "-._~")) out.append(c.toChar())
            else out.append('%').append("%02X".format(c))
        }
        return out.toString()
    }

    /** Decodes %XX escapes; unlike URLDecoder, leaves '+' alone. */
    fun decode(s: String): String {
        if ('%' !in s) return s
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 <= s.lastIndex) {
                val v = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) { out.write(v); i += 3; continue }
            }
            out.write(c.toString().toByteArray(Charsets.UTF_8))
            i++
        }
        return out.toString(Charsets.UTF_8.name())
    }

    /** Folder path from parentReference.path ("/drive/root:/Pictures" -> "/Pictures"), or null. */
    fun parentPath(item: JSONObject): String? {
        val p = item.optJSONObject("parentReference")?.optString("path")?.takeIf { it.isNotEmpty() } ?: return null
        val i = p.indexOf("root:")
        if (i < 0) return null
        return decode(p.substring(i + 5)).trimEnd('/')
    }

    fun isFolder(item: JSONObject) = item.has("folder")

    fun folder(item: JSONObject, parent: String): FolderEntry {
        val name = item.getString("name")
        val path = "$parent/$name"
        return FolderEntry(name, path, path)
    }

    fun file(item: JSONObject, parent: String): RemoteFile? {
        if (!item.has("file")) return null
        val name = item.optString("name")
        val kind = MediaTypes.kindOf(name) ?: return null
        val path = "$parent/$name"
        val modified = item.optJSONObject("fileSystemInfo")?.optString("lastModifiedDateTime")?.let(::millis)
            ?: millis(item.optString("lastModifiedDateTime")) ?: 0L
        return RemoteFile(item.getString("id"), path, path, name, kind, item.optLong("size"), modified)
    }

    fun meta(item: JSONObject): PhotoMeta? {
        val taken = item.optJSONObject("photo")?.optString("takenDateTime")
            ?.let(::millis)?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate() }
        val loc = item.optJSONObject("location")
        val lat = loc?.takeIf { it.has("latitude") }?.optDouble("latitude")?.takeUnless { it.isNaN() }
        val lon = loc?.takeIf { it.has("longitude") }?.optDouble("longitude")?.takeUnless { it.isNaN() }
        return PhotoMeta(taken, lat, if (lat != null) lon else null).takeUnless { it.isEmpty }
    }

    private fun millis(s: String?): Long? =
        s?.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
}
