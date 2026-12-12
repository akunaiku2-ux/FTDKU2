package com.custom.teldrive.nativeapp.data.aria2

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ContentDispositionTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `parses plain filename`() {
        assertEquals(
            "report.pdf",
            ContentDispositionResolver.parseFileName("attachment; filename=\"report.pdf\"")
        )
    }

    @Test
    fun `prefers rfc5987 extended filename with utf-8`() {
        val header = "attachment; filename=\"fallback.bin\"; filename*=UTF-8''r%C3%A9sum%C3%A9%20final.pdf"
        assertEquals("résumé final.pdf", ContentDispositionResolver.parseFileName(header))
    }

    @Test
    fun `decodes rfc5987 charset variants`() {
        assertEquals(
            "naïve file.txt",
            ContentDispositionResolver.decodeRfc5987("UTF-8''na%C3%AFve%20file.txt")
        )
        assertEquals("plain.txt", ContentDispositionResolver.decodeRfc5987("plain.txt"))
    }

    @Test
    fun `rejects path traversal in filenames`() {
        val parsed = ContentDispositionResolver.parseFileName("attachment; filename=\"../../etc/passwd\"")
        assertEquals(".._.._etc_passwd", parsed)
    }

    @Test
    fun `returns null without header`() {
        assertNull(ContentDispositionResolver.parseFileName(null))
        assertNull(ContentDispositionResolver.parseFileName(""))
    }

    @Test
    fun `parses total size from content-range and length`() {
        assertEquals(12345L, ContentDispositionResolver.parseTotalBytes("bytes 0-0/12345", "1", true))
        assertEquals(999L, ContentDispositionResolver.parseTotalBytes(null, "999", false))
        assertEquals(0L, ContentDispositionResolver.parseTotalBytes(null, "999", true))
    }

    @Test
    fun `resolves name and size through mock server with redirect`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "/final/real-file.bin")
        )
        server.enqueue(
            MockResponse()
                .addHeader("Content-Disposition", "attachment; filename*=UTF-8''big%20file.bin")
                .addHeader("Content-Range", "bytes 0-0/2048")
                .setBody("x")
        )
        val resolved = runBlocking {
            ContentDispositionResolver.resolve(server.url("/start").toString(), OkHttpClient())
        }
        assertEquals("big file.bin", resolved.fileName)
        assertEquals(2048L, resolved.totalBytes)
        assertTrue(resolved.finalUrl.endsWith("/final/real-file.bin"))
    }

    @Test
    fun `falls back to url segment when no content-disposition`() {
        server.enqueue(
            MockResponse()
                .addHeader("Content-Length", "512")
                .setBody("hello")
        )
        val resolved = runBlocking {
            ContentDispositionResolver.resolve(server.url("/downloads/mystery%20data.zip").toString(), OkHttpClient())
        }
        assertEquals("mystery data.zip", resolved.fileName)
    }

    @Test
    fun `head failure falls back to range probe`() {
        // First request (HEAD) fails hard; the Range GET succeeds.
        server.enqueue(MockResponse().setResponseCode(405))
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .addHeader("Content-Range", "bytes 0-0/777")
                .setBody("x")
        )
        val resolved = runBlocking {
            ContentDispositionResolver.resolve(server.url("/only-get").toString(), OkHttpClient(), "fallback.bin")
        }
        assertEquals(777L, resolved.totalBytes)
    }
}
