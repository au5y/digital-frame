package com.pictureframe.data.dropbox

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneOffset

/**
 * Direct call to /2/files/get_thumbnail_v2.
 *
 * Dropbox SDK 8.0.2 always sends a "quality" field that the API rejects
 * ("unexpected key quality"), so thumbnails bypass the SDK.
 */
object ThumbnailApi {
    private const val URL_V2 = "https://content.dropboxapi.com/2/files/get_thumbnail_v2"

    class HttpError(val code: Int, val retryAfterSeconds: Long?, message: String) : IOException(message)

    /** Request JSON for the Dropbox-API-Arg header. Only fields the API accepts. */
    fun arg(path: String, size: String, mode: String): String =
        asciiJson(
            JSONObject()
                .put("resource", JSONObject().put(".tag", "path").put("path", path))
                .put("format", JSONObject().put(".tag", "jpeg"))
                .put("size", JSONObject().put(".tag", size))
                .put("mode", JSONObject().put(".tag", mode))
                .toString()
        )

    fun fetch(accessToken: String, path: String, size: String, mode: String): Pair<ByteArray, PhotoMeta?> {
        val conn = URL(URL_V2).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("Authorization", "Bearer $accessToken")
            conn.setRequestProperty("Dropbox-API-Arg", arg(path, size, mode))
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(0)
            conn.outputStream.close()

            val code = conn.responseCode
            if (code != 200) {
                val body = conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                val retry = conn.getHeaderField("Retry-After")?.toLongOrNull()
                throw HttpError(code, retry, "Dropbox thumbnail HTTP $code: ${body.take(300)}")
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            return bytes to parseMeta(conn.getHeaderField("Dropbox-API-Result"))
        } finally {
            conn.disconnect()
        }
    }

    /** Capture date and GPS from the Dropbox-API-Result header, when Dropbox has them. */
    fun parseMeta(result: String?): PhotoMeta? = runCatching {
        val media = JSONObject(result ?: return null)
            .optJSONObject("file_metadata")?.optJSONObject("media_info")
            ?.takeIf { it.optString(".tag") == "metadata" }
            ?.optJSONObject("metadata") ?: return null
        val date = media.optString("time_taken").takeIf { it.isNotEmpty() }
            ?.let { Instant.parse(it).atOffset(ZoneOffset.UTC).toLocalDate() }
        val loc = media.optJSONObject("location")
        PhotoMeta(date, loc?.optDouble("latitude"), loc?.optDouble("longitude")).takeUnless { it.isEmpty }
    }.getOrNull()

    /** HTTP headers must be ASCII: escape everything else as \\uXXXX (Dropbox's documented rule). */
    private fun asciiJson(json: String): String = buildString {
        for (ch in json) if (ch.code < 0x7F) append(ch) else append("\\u%04x".format(ch.code))
    }
}
