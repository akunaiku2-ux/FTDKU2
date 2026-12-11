package com.custom.teldrive.nativeapp.data.aria2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrentMetadataParserTest {

    private fun singleFileTorrent(): ByteArray {
        val info = BencodeValue.BDict(
            linkedMapOf(
                "name" to BencodeValue.BBytes("ubuntu.iso".toByteArray()),
                "length" to BencodeValue.BInt(1024L),
                "piece length" to BencodeValue.BInt(262144L),
                "private" to BencodeValue.BInt(0L)
            )
        )
        return TorrentMetadataParser.encode(
            BencodeValue.BDict(linkedMapOf("info" to info))
        )
    }

    private fun multiFileTorrent(): ByteArray {
        val file1 = BencodeValue.BDict(
            linkedMapOf(
                "length" to BencodeValue.BInt(500L),
                "path" to BencodeValue.BList(
                    listOf(
                        BencodeValue.BBytes("dir".toByteArray()),
                        BencodeValue.BBytes("a.bin".toByteArray())
                    )
                )
            )
        )
        val file2 = BencodeValue.BDict(
            linkedMapOf(
                "length" to BencodeValue.BInt(724L),
                "path" to BencodeValue.BList(
                    listOf(BencodeValue.BBytes("b.bin".toByteArray()))
                )
            )
        )
        val info = BencodeValue.BDict(
            linkedMapOf(
                "name" to BencodeValue.BBytes("pack".toByteArray()),
                "piece length" to BencodeValue.BInt(16384L),
                "files" to BencodeValue.BList(listOf(file1, file2))
            )
        )
        return TorrentMetadataParser.encode(
            BencodeValue.BDict(linkedMapOf("info" to info))
        )
    }

    @Test
    fun `parses single file torrent`() {
        val meta = TorrentMetadataParser.parse(singleFileTorrent())
        assertEquals("ubuntu.iso", meta.name)
        assertEquals(1024L, meta.totalBytes)
        assertEquals(1, meta.files.size)
        assertEquals("ubuntu.iso", meta.files[0].path)
        assertEquals(1L, meta.files[0].index)
    }

    @Test
    fun `parses multi file torrent with nested paths`() {
        val meta = TorrentMetadataParser.parse(multiFileTorrent())
        assertEquals("pack", meta.name)
        assertEquals(1224L, meta.totalBytes)
        assertEquals(2, meta.files.size)
        assertEquals("dir/a.bin", meta.files[0].path)
        assertEquals("b.bin", meta.files[1].path)
        assertEquals(2, meta.files[1].index)
    }

    @Test
    fun `malformed inputs throw BencodeException`() {
        val cases = listOf(
            ByteArray(0),                                  // empty
            "d".toByteArray(),                             // unterminated dict
            "i123".toByteArray(),                          // unterminated int
            "i01e".toByteArray(),                          // leading zero
            "i-0e".toByteArray(),                          // negative zero
            "10:ab".toByteArray(),                         // bytes past EOF
            "l".toByteArray(),                             // unterminated list
            "d4:infoi1ee".toByteArray(),                   // info not a dict
            "d4:infod4:name3:abce".toByteArray(),          // missing length/files
            "d4:infod6:length-5e4:name1:xe".toByteArray()  // negative length
        )
        for (bytes in cases) {
            try {
                TorrentMetadataParser.parse(bytes)
                throw AssertionError("expected failure for ${bytes.decodeToString()}")
            } catch (_: BencodeException) {
                // expected
            }
        }
    }

    @Test
    fun `encoder output is parseable`() {
        val value = BencodeValue.BDict(
            linkedMapOf(
                "a" to BencodeValue.BInt(42L),
                "b" to BencodeValue.BList(listOf(BencodeValue.BBytes("x".toByteArray()))),
                "c" to BencodeValue.BBytes(ByteArray(3) { it.toByte() })
            )
        )
        val bytes = TorrentMetadataParser.encode(value)
        val parser = TorrentMetadataParser.parse(
            TorrentMetadataParser.encode(
                BencodeValue.BDict(
                    linkedMapOf(
                        "info" to BencodeValue.BDict(
                            linkedMapOf(
                                "name" to BencodeValue.BBytes("n".toByteArray()),
                                "length" to BencodeValue.BInt(1L)
                            )
                        )
                    )
                )
            )
        )
        assertEquals("n", parser.name)
        assertTrue(bytes.isNotEmpty())
    }
}
