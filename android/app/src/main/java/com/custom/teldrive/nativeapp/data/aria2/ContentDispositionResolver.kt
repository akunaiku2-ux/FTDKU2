package com.custom.teldrive.nativeapp.data.aria2

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLDecoder

/**
 * Resolves a download's display name + size before starting:
 *  1. HTTP HEAD with `Range: bytes=0-0` fallback (some servers reject HEAD),
 *  2. follows redirects (OkHttp does this transparently),
 *  3. parses RFC 5987 `Content-Disposition` (`filename*=UTF-8''…` wins over
 *     `filename=`), falling back to the final URL path segment.
 */
object ContentDispositionResolver {

    data class ResolvedName(
        val fileName: String,
        val totalBytes: Long,
        val finalUrl: String,
        val contentType: String = ""
    )

    suspend fun resolve(
        url: String,
        client: OkHttpClient,
        fallbackName: String = "download.bin"
    ): ResolvedName = withContext(Dispatchers.IO) {
        val headRequest = Request.Builder().url(url).head().build()
        val response = try {
            client.newCall(headRequest).execute()
        } catch (_: IOException) {
            rangeProbe(url, client)
        }
        response.use { resp ->
            if (!resp.isSuccessful && resp.code != 206) {
                // Retry with a 1-byte range GET which many CDNs accept.
                rangeProbe(url, client).use { rangeResp ->
                    return@withContext fromResponse(rangeResp, url, fallbackName)
                }
            }
            return@withContext fromResponse(resp, url, fallbackName)
        }
    }

    private fun rangeProbe(url: String, client: OkHttpClient): okhttp3.Response {
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-0")
            .get()
            .build()
        return client.newCall(request).execute()
    }

    private fun fromResponse(
        response: okhttp3.Response,
        originalUrl: String,
        fallbackName: String
    ): ResolvedName {
        val header = response.header("Content-Disposition")
        val fileName = parseFileName(header)
            ?: nameFromUrl(response.request.url.toString())
            ?: fallbackName
        val totalBytes = parseTotalBytes(
            response.header("Content-Range"),
            response.header("Content-Length"),
            response.code == 206
        )
        return ResolvedName(
            fileName = fileName,
            totalBytes = totalBytes,
            finalUrl = response.request.url.toString(),
            contentType = response.header("Content-Type") ?: ""
        )
    }

    /** Parses `Content-Disposition`, preferring RFC 5987 `filename*=`. */
    fun parseFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null
        var extended: String? = null
        var plain: String? = null
        for (part in header.split(';')) {
            val trimmed = part.trim()
            when {
                trimmed.startsWith("filename*", ignoreCase = true) -> {
                    val value = trimmed.substringAfter('=', "").trim().trim('"')
                    extended = decodeRfc5987(value) ?: extended
                }
                trimmed.startsWith("filename", ignoreCase = true) -> {
                    plain = trimmed.substringAfter('=', "").trim().trim('"').ifBlank { plain }
                }
            }
        }
        val winner = extended ?: plain ?: return null
        return winner.replace('\\', '_').replace('/', '_').ifBlank { null }
    }

    /** `UTF-8''percent%2Dencoded` → decoded string. */
    fun decodeRfc5987(value: String): String? {
        val parts = value.split("''", limit = 2)
        if (parts.size != 2) {
            // Not an extended value; maybe already plain.
            return value.ifBlank { null }
        }
        val charset = parts[0].trim().ifBlank { "UTF-8" }
        return try {
            URLDecoder.decode(parts[1], charset)
        } catch (_: Exception) {
            try {
                URLDecoder.decode(parts[1], "UTF-8")
            } catch (_: Exception) {
                null
            }
        }
    }

    fun parseTotalBytes(contentRange: String?, contentLength: String?, partial: Boolean): Long {
        // "bytes 0-0/12345" → 12345
        contentRange?.let { range ->
            range.substringAfterLast('/') .trim().toLongOrNull()?.let { return it }
        }
        if (!partial) {
            contentLength?.trim()?.toLongOrNull()?.let { return it }
        }
        return 0L
    }

    fun nameFromUrl(url: String): String? {
        val segment = url.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
        return segment.ifBlank { null }?.let { URLDecoder.decode(it, "UTF-8") }
    }
}
