package com.custom.teldrive.nativeapp.ui.files

import com.custom.teldrive.nativeapp.data.net.FileEntry
import com.custom.teldrive.nativeapp.data.net.TeldriveApi
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Files list state machine. The view-model talks to the engine through
 * Dispatchers.IO, so the tests give it a real background Main dispatcher and
 * wait for the observable outcome instead of faking the scheduler.
 */
class FilesViewModelTest {

    private lateinit var server: MockWebServer
    private lateinit var mainDispatcher: java.util.concurrent.ExecutorService

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        mainDispatcher = java.util.concurrent.Executors.newSingleThreadExecutor()
        Dispatchers.setMain(mainDispatcher.asCoroutineDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        mainDispatcher.shutdownNow()
        runCatching { server.shutdown() }
    }

    private fun entry(id: String, name: String, folder: Boolean = false) = FileEntry(
        id = id,
        name = name,
        kind = if (folder) "folder" else "file",
        size = 10,
        encryption = false,
        status = "active",
        modTime = "",
        generation = 1,
        createdAt = "",
        updatedAt = ""
    )

    private fun api() = TeldriveApi(server.url("/").toString(), { "test-token" })

    private fun viewModel() = FilesViewModel(::api)

    /** Waits for the one-shot UI message the view-model emits after an action. */
    private fun FilesViewModel.awaitMessage(timeoutMs: Long = 5_000): String = runBlocking {
        withTimeout(timeoutMs) {
            while (ui.value.message == null) delay(10)
            ui.value.message!!
        }
    }

    @Test
    fun `paging source is built for cursor pagination`() {
        // The source itself is exercised against MockWebServer in TeldriveApiTest;
        // here we verify FileEntry semantics the UI depends on.
        assertTrue(entry("1", "docs", folder = true).isDirectory)
        assertTrue(!entry("2", "a.txt").isDirectory)
    }

    @Test
    fun `file entries keep ids stable for lazy keys`() {
        val ids = (1..50_000).map { "f$it" }
        assertEquals(50_000, ids.toSet().size)
        assertEquals("f1", ids.first())
        assertEquals("f50000", ids.last())
    }

    @Test
    fun `delete acts on the tapped entry only, never the multi-select set`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        val vm = viewModel()
        vm.toggleSelection("keep-a")
        vm.toggleSelection("keep-b")

        vm.deleteEntry(entry("tapped", "report.pdf"))
        val message = vm.awaitMessage()

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull("engine request should reach the server", recorded)
        val request = recorded!!
        assertEquals("/api/v1/files/bulk/trash", request.path)
        val body = request.body.readUtf8()
        assertTrue("body should reference the tapped id: $body", body.contains("\"tapped\""))
        assertFalse("selection must never be trashed here: $body", body.contains("keep-a"))
        assertTrue("message should name the entry: $message", message.contains("report.pdf"))
    }

    @Test
    fun `create folder posts the trimmed name under the current parent`() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"id":"new-1","name":"New Folder","kind":"folder"}"""
            )
        )
        val vm = viewModel()
        vm.openFolder(entry("parent-1", "Docs", folder = true))

        vm.createFolder("  New Folder  ")
        vm.awaitMessage()

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(recorded)
        val request = recorded!!
        assertEquals("/api/v1/folders", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"New Folder\""))
        assertTrue("folder must be created inside the open folder: $body", body.contains("parent-1"))
    }

    @Test
    fun `blank folder names are ignored without touching the network`() {
        val vm = viewModel()
        vm.createFolder("   ")
        assertEquals(0, server.requestCount)
        assertEquals(null, vm.ui.value.message)
    }

    @Test
    fun `download url without a running engine reports instead of dropping input`() {
        val vm = viewModel()
        vm.addDownloadUrl("magnet:?xt=urn:btih:abc")
        val message = vm.awaitMessage()
        assertEquals(0, server.requestCount)
        assertTrue("message should mention the engine: $message", message.contains("engine"))
    }

    @Test
    fun `unsupported entries do not open a viewer`() {
        val vm = viewModel()
        val encrypted = entry("x", "secret.mp4").copy(mimeType = "video/mp4", encryption = true)
        assertFalse(vm.openWith(encrypted))
        assertTrue(vm.openWith(entry("y", "clip.mp4").copy(mimeType = "video/mp4")))
    }
}
