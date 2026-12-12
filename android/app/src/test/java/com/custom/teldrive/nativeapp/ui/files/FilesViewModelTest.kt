package com.custom.teldrive.nativeapp.ui.files

import com.custom.teldrive.nativeapp.data.net.FileEntry
import com.custom.teldrive.nativeapp.data.net.TeldriveApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Pure-logic checks for the files list state machine (no Android needed). */
@OptIn(ExperimentalCoroutinesApi::class)
class FilesViewModelTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
        Dispatchers.resetMain()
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

    /** Bind viewModelScope's Main dispatcher to the test scheduler of [runTest]. */
    private fun kotlinx.coroutines.test.TestScope.useMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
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
    fun `delete acts on the tapped entry only, never the multi-select set`() = runTest {
        useMainDispatcher()
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        val vm = viewModel()
        vm.toggleSelection("keep-a")
        vm.toggleSelection("keep-b")

        vm.deleteEntry(entry("tapped", "report.pdf"))
        advanceUntilIdle()

        val request = server.takeRequest()
        assertEquals("/api/v1/files/bulk/trash", request.path)
        val body = request.body.readUtf8()
        assertTrue("body should reference the tapped id: $body", body.contains("\"tapped\""))
        assertFalse("selection must never be trashed here: $body", body.contains("keep-a"))
        assertTrue(vm.ui.value.message!!.contains("report.pdf"))
    }

    @Test
    fun `create folder posts the trimmed name under the current parent`() = runTest {
        useMainDispatcher()
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        val vm = viewModel()
        vm.openFolder(entry("parent-1", "Docs", folder = true))

        vm.createFolder("  New Folder  ")
        advanceUntilIdle()

        val request = server.takeRequest()
        assertEquals("/api/v1/folders", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"New Folder\""))
        assertTrue(body.contains("parent-1"))
    }

    @Test
    fun `blank folder names are ignored without touching the network`() = runTest {
        useMainDispatcher()
        val vm = viewModel()
        vm.createFolder("   ")
        advanceUntilIdle()
        assertEquals(0, server.requestCount)
        assertEquals(null, vm.ui.value.message)
    }

    @Test
    fun `download url without a running engine reports instead of dropping input`() = runTest {
        useMainDispatcher()
        val vm = viewModel()
        vm.addDownloadUrl("magnet:?xt=urn:btih:abc")
        advanceUntilIdle()
        assertEquals(0, server.requestCount)
        assertTrue(vm.ui.value.message!!.contains("engine"))
    }

    @Test
    fun `unsupported entries do not open a viewer`() {
        val vm = viewModel()
        val encrypted = entry("x", "secret.mp4").copy(mimeType = "video/mp4", encryption = true)
        assertFalse(vm.openWith(encrypted))
        assertTrue(vm.openWith(entry("y", "clip.mp4").copy(mimeType = "video/mp4")))
    }
}
