package com.custom.teldrive.nativeapp.data.net

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class TeldriveApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: TeldriveApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = TeldriveApi(server.url("/").toString(), tokenProvider = { "jwt-token-123" })
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `login start posts phone number`() {
        server.enqueue(
            MockResponse().setBody(
                """{"flowId":"f-1","expiresAt":"2026-01-01T00:00:00Z","passwordRequired":false}"""
            )
        )
        val response = runBlocking { api.loginStart("+628123456789") }
        assertEquals("f-1", response.flowId)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/auth/telegram/start", request.path)
        assertTrue(request.body.readUtf8().contains("+628123456789"))
    }

    @Test
    fun `verify code returns token pair`() {
        server.enqueue(
            MockResponse().setBody(
                """{"accessToken":"at","refreshToken":"rt","tokenType":"Bearer","expiresIn":900}"""
            )
        )
        val step = runBlocking { api.verifyCode("f-1", "12345") }
        assertEquals("at", step.tokens?.accessToken)
    }

    @Test
    fun `verify code surfaces password requirement`() {
        server.enqueue(
            MockResponse().setBody(
                """{"flowId":"f-1","expiresAt":"2026-01-01T00:00:00Z","passwordRequired":true}"""
            )
        )
        val step = runBlocking { api.verifyCode("f-1", "12345") }
        assertTrue(step.passwordRequired)
        assertEquals("f-1", step.flow?.flowId)
    }

    @Test
    fun `list files builds query params and parses cursor`() {
        server.enqueue(
            MockResponse().setBody(
                """{"items":[{"id":"fd1","name":"docs","kind":"folder","encryption":false,"status":"active","modTime":"","generation":1,"createdAt":"","updatedAt":""},{"id":"f1","name":"a.txt","kind":"file","size":10,"encryption":false,"status":"active","modTime":"","generation":1,"createdAt":"","updatedAt":""}],"nextCursor":"c-2"}"""
            )
        )
        val page = runBlocking {
            api.listFiles(parentId = "p1", search = "docs", cursor = "c-1", limit = 50)
        }
        assertEquals(2, page.items.size)
        assertEquals("c-2", page.nextCursor)
        assertTrue(page.items[0].isDirectory)
        val request = server.takeRequest()
        assertEquals("/api/v1/files?parentId=p1&search=docs&cursor=c-1&limit=50", request.path)
        assertTrue(request.headers["Authorization"]!!.startsWith("Bearer "))
    }

    @Test
    fun `error envelope maps to api exception`() {
        server.enqueue(
            MockResponse().setResponseCode(401).setBody(
                """{"error":{"message":"access denied","code":"unauthorized"}}"""
            )
        )
        try {
            runBlocking { api.me() }
            fail("expected TeldriveApiException")
        } catch (e: TeldriveApiException) {
            assertEquals(401, e.httpStatus)
            assertTrue(e.message!!.contains("access denied"))
        }
    }

    @Test
    fun `verify bot posts to android endpoint`() {
        server.enqueue(
            MockResponse().setBody(
                """{"token":"42:***","status":"Admin Ready","bot":{"id":42,"username":"up_bot"},"channels":[],"retryAfter":0}"""
            )
        )
        val result = runBlocking { api.verifyBot("42:AAAA", listOf(100L)) }
        assertEquals("Admin Ready", result.status)
        assertEquals(42L, result.bot?.id)
        val request = server.takeRequest()
        assertEquals("/api/users/bots/verify", request.path)
        assertTrue(request.body.readUtf8().contains("\"channels\""))
    }

    @Test
    fun `content url embeds file id and name`() {
        val url = api.contentUrl("f-9", "movie.mkv")
        assertTrue(url.contains("/api/v1/files/f-9/content/movie.mkv"))
    }
}
