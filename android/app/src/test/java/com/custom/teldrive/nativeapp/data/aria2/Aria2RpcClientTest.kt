package com.custom.teldrive.nativeapp.data.aria2

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException

class Aria2RpcClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: Aria2RpcClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = Aria2RpcClient(server.url("/jsonrpc").toString(), "secret123")
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `version parses response and sends token`() {
        server.enqueue(
            MockResponse().setBody(
                """{"jsonrpc":"2.0","id":"1","result":{"version":"1.37.0","enabledFeatures":["BitTorrent","HTTPS"]}}"""
            )
        )
        val version = runBlocking { client.version() }
        assertEquals("1.37.0", version.version)
        assertTrue(version.enabledFeatures.contains("BitTorrent"))

        val recorded = server.takeRequest()
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("aria2.getVersion"))
        assertTrue(body.contains("token:secret123"))
    }

    @Test
    fun `addUri returns gid`() {
        server.enqueue(
            MockResponse().setBody("""{"jsonrpc":"2.0","id":"1","result":"gid-42"}""")
        )
        val gid = runBlocking {
            client.addUri(listOf("https://example.com/file.bin"), mapOf("dir" to "/downloads"))
        }
        assertEquals("gid-42", gid)
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("aria2.addUri"))
        assertTrue(body.contains("https://example.com/file.bin"))
        assertTrue(body.contains("\"dir\""))
    }

    @Test
    fun `tellStatus decodes fields`() {
        server.enqueue(
            MockResponse().setBody(
                """{"jsonrpc":"2.0","id":"1","result":{
                    "gid":"g1","status":"active","totalLength":"1000","completedLength":"250",
                    "downloadSpeed":"128","connections":"4","numSeeders":"18",
                    "files":[{"index":"1","path":"/dl/a.bin","length":"1000","selected":"true","uris":[]}]
                }}"""
            )
        )
        val status = runBlocking { client.tellStatus("g1") }
        assertEquals("active", status.status)
        assertEquals("250", status.completedLength)
        assertEquals("18", status.numSeeders)
        assertEquals(1, status.files.size)
        assertEquals("/dl/a.bin", status.files[0].path)
    }

    @Test
    fun `rpc error surfaces message`() {
        server.enqueue(
            MockResponse().setBody(
                """{"jsonrpc":"2.0","id":"1","error":{"code":1,"message":"GID not found"}}"""
            )
        )
        try {
            runBlocking { client.tellStatus("missing") }
            fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("GID not found"))
        }
    }

    @Test
    fun `addMetadata sets bt metadata options`() {
        server.enqueue(
            MockResponse().setBody("""{"jsonrpc":"2.0","id":"1","result":"meta-gid"}""")
        )
        val gid = runBlocking { client.addMetadata("magnet:?xt=urn:btih:abc", "/staging") }
        assertEquals("meta-gid", gid)
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("bt-metadata-only"))
        assertTrue(body.contains("bt-save-metadata"))
        assertTrue(body.contains("follow-torrent"))
    }

    @Test
    fun `pause and remove round-trip`() {
        server.enqueue(MockResponse().setBody("""{"jsonrpc":"2.0","id":"1","result":"g1"}"""))
        server.enqueue(MockResponse().setBody("""{"jsonrpc":"2.0","id":"1","result":"g1"}"""))
        runBlocking {
            assertEquals("g1", client.pause("g1"))
            assertEquals("g1", client.remove("g1"))
        }
    }
}
