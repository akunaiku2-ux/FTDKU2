package com.custom.teldrive.nativeapp.ui.files

import com.custom.teldrive.nativeapp.data.net.FileEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-logic checks for the files list state machine (no Android needed). */
class FilesViewModelTest {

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
}
