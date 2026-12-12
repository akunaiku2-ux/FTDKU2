package com.custom.teldrive.nativeapp.data.net

import org.junit.Assert.assertEquals
import org.junit.Test

/** The tap-to-viewer decision must be deterministic and Android-free. */
class ViewerRoutingTest {

    private fun entry(
        name: String,
        mime: String = "",
        folder: Boolean = false,
        encrypted: Boolean = false
    ) = FileEntry(
        id = "id-$name",
        name = name,
        kind = if (folder) "folder" else "file",
        mimeType = mime,
        encryption = encrypted
    )

    @Test
    fun `media mime types stream in the player`() {
        assertEquals(ViewerKind.STREAM, ViewerRouting.kindOf(entry("a.mp4", "video/mp4")))
        assertEquals(ViewerKind.STREAM, ViewerRouting.kindOf(entry("b.flac", "audio/flac")))
    }

    @Test
    fun `images pdfs and zips render locally`() {
        assertEquals(ViewerKind.IMAGE, ViewerRouting.kindOf(entry("c.jpg", "image/jpeg")))
        assertEquals(ViewerKind.PDF, ViewerRouting.kindOf(entry("d.pdf", "application/pdf")))
        assertEquals(ViewerKind.ZIP, ViewerRouting.kindOf(entry("e.zip", "application/zip")))
    }

    @Test
    fun `text is detected by mime type or by extension`() {
        assertEquals(ViewerKind.TEXT, ViewerRouting.kindOf(entry("notes.txt", "text/plain")))
        assertEquals(ViewerKind.TEXT, ViewerRouting.kindOf(entry("Main.KT")))
        assertEquals(ViewerKind.TEXT, ViewerRouting.kindOf(entry("schema.sql")))
    }

    @Test
    fun `folders encrypted and opaque binaries stay unsupported`() {
        assertEquals(ViewerKind.UNSUPPORTED, ViewerRouting.kindOf(entry("dir", folder = true)))
        assertEquals(ViewerKind.UNSUPPORTED, ViewerRouting.kindOf(entry("v.mp4", "video/mp4", encrypted = true)))
        assertEquals(ViewerKind.UNSUPPORTED, ViewerRouting.kindOf(entry("blob.bin", "application/octet-stream")))
        assertEquals(ViewerKind.UNSUPPORTED, ViewerRouting.kindOf(entry("noext")))
    }

    @Test
    fun `extension parsing is case-insensitive and safe without a dot`() {
        assertEquals("pdf", ViewerRouting.extension("Report.PDF"))
        assertEquals("", ViewerRouting.extension("README"))
    }
}
