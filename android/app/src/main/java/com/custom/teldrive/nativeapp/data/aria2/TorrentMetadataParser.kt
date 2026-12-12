package com.custom.teldrive.nativeapp.data.aria2

import java.io.ByteArrayOutputStream

/**
 * Pure-Kotlin Bencode (BitTorrent encoding) parser used to read `.torrent`
 * metadata instantly — name, total size and per-file tree for selective
 * download checkboxes — without any native code.
 *
 * Malformed input throws [BencodeException]; callers surface the message to the
 * Aria2 Download modal.
 */
class BencodeException(message: String) : Exception(message)

sealed class BencodeValue {
    data class BInt(val value: Long) : BencodeValue()
    data class BBytes(val value: ByteArray) : BencodeValue() {
        val asString: String get() = String(value, Charsets.UTF_8)
        override fun equals(other: Any?): Boolean =
            other is BBytes && other.value.contentEquals(value)
        override fun hashCode(): Int = value.contentHashCode()
    }

    data class BList(val items: List<BencodeValue>) : BencodeValue()
    data class BDict(val entries: Map<String, BencodeValue>) : BencodeValue() {
        operator fun get(key: String): BencodeValue? = entries[key]
    }
}

data class TorrentFileEntry(
    val index: Int,
    val path: String,
    val lengthBytes: Long
)

data class TorrentMetadata(
    val name: String,
    val totalBytes: Long,
    val files: List<TorrentFileEntry>,
    val pieceLength: Long = 0L,
    val isPrivate: Boolean = false
)

object TorrentMetadataParser {

    fun parse(bytes: ByteArray): TorrentMetadata {
        val parser = Parser(bytes)
        val root = parser.parseValue()
        parser.expectEof()
        val dict = root as? BencodeValue.BDict
            ?: throw BencodeException("torrent root must be a dictionary")
        val info = dict["info"] as? BencodeValue.BDict
            ?: throw BencodeException("torrent missing info dictionary")
        val name = (info["name"] as? BencodeValue.BBytes)?.asString
            ?: throw BencodeException("torrent missing info.name")
        val pieceLength = (info["piece length"] as? BencodeValue.BInt)?.value ?: 0L
        val isPrivate = (info["private"] as? BencodeValue.BInt)?.value == 1L

        val filesRaw = info["files"]
        val files = mutableListOf<TorrentFileEntry>()
        var total = 0L
        if (filesRaw != null) {
            val list = filesRaw as? BencodeValue.BList
                ?: throw BencodeException("info.files must be a list")
            list.items.forEachIndexed { index, item ->
                val fileDict = item as? BencodeValue.BDict
                    ?: throw BencodeException("info.files[$index] must be a dictionary")
                val length = (fileDict["length"] as? BencodeValue.BInt)?.value
                    ?: throw BencodeException("info.files[$index] missing length")
                if (length < 0) throw BencodeException("info.files[$index] negative length")
                val pathList = fileDict["path"] as? BencodeValue.BList
                    ?: throw BencodeException("info.files[$index] missing path")
                val segments = pathList.items.map { segment ->
                    (segment as? BencodeValue.BBytes)?.asString
                        ?: throw BencodeException("info.files[$index] path segment must be bytes")
                }
                if (segments.isEmpty()) throw BencodeException("info.files[$index] empty path")
                files += TorrentFileEntry(index + 1, segments.joinToString("/"), length)
                total += length
            }
        } else {
            val length = (info["length"] as? BencodeValue.BInt)?.value
                ?: throw BencodeException("single-file torrent missing info.length")
            if (length < 0) throw BencodeException("negative file length")
            files += TorrentFileEntry(1, name, length)
            total = length
        }
        return TorrentMetadata(
            name = name,
            totalBytes = total,
            files = files,
            pieceLength = pieceLength,
            isPrivate = isPrivate
        )
    }

    private class Parser(private val data: ByteArray) {
        private var pos = 0

        fun parseValue(): BencodeValue {
            if (pos >= data.size) throw BencodeException("unexpected end of input")
            return when (data[pos].toInt().toChar()) {
                'i' -> parseInt()
                'l' -> parseList()
                'd' -> parseDict()
                in '0'..'9' -> parseBytes()
                else -> throw BencodeException("invalid type marker '${data[pos].toInt().toChar()}' at $pos")
            }
        }

        fun expectEof() {
            if (pos != data.size) throw BencodeException("trailing data at offset $pos")
        }

        private fun parseInt(): BencodeValue.BInt {
            pos++ // 'i'
            val start = pos
            while (pos < data.size && data[pos].toInt().toChar() != 'e') pos++
            if (pos >= data.size) throw BencodeException("unterminated integer")
            val text = String(data, start, pos - start, Charsets.US_ASCII)
            pos++ // 'e'
            if (text.isEmpty() || text == "-" || text.endsWith("-")) {
                throw BencodeException("invalid integer '$text'")
            }
            // Strict: no leading zeros (except "0"), no "-0".
            if (text.length > 1 && (text.startsWith("0") || text.startsWith("-0"))) {
                throw BencodeException("invalid integer '$text'")
            }
            return BencodeValue.BInt(text.toLongOrNull() ?: throw BencodeException("invalid integer '$text'"))
        }

        private fun parseBytes(): BencodeValue.BBytes {
            val start = pos
            while (pos < data.size && data[pos].toInt().toChar() != ':') pos++
            if (pos >= data.size) throw BencodeException("unterminated byte-string length")
            val lenText = String(data, start, pos - start, Charsets.US_ASCII)
            val length = lenText.toIntOrNull() ?: throw BencodeException("invalid byte-string length '$lenText'")
            if (length < 0) throw BencodeException("negative byte-string length")
            pos++ // ':'
            if (pos + length > data.size) throw BencodeException("byte-string runs past end of input")
            val bytes = data.copyOfRange(pos, pos + length)
            pos += length
            return BencodeValue.BBytes(bytes)
        }

        private fun parseList(): BencodeValue.BList {
            pos++ // 'l'
            val items = mutableListOf<BencodeValue>()
            while (true) {
                if (pos >= data.size) throw BencodeException("unterminated list")
                if (data[pos].toInt().toChar() == 'e') {
                    pos++
                    return BencodeValue.BList(items)
                }
                items += parseValue()
            }
        }

        private fun parseDict(): BencodeValue.BDict {
            pos++ // 'd'
            val entries = LinkedHashMap<String, BencodeValue>()
            var lastKey: String? = null
            while (true) {
                if (pos >= data.size) throw BencodeException("unterminated dictionary")
                if (data[pos].toInt().toChar() == 'e') {
                    pos++
                    return BencodeValue.BDict(entries)
                }
                val key = parseBytes().asString
                if (lastKey != null && key < lastKey) {
                    // Tolerate unsorted keys from sloppy torrent writers but
                    // keep determinism: we just overwrite duplicates.
                }
                lastKey = key
                entries[key] = parseValue()
            }
        }
    }

    // ---- Encoding helper (used to build test fixtures) ----

    fun encode(value: BencodeValue): ByteArray {
        val out = ByteArrayOutputStream()
        when (value) {
            is BencodeValue.BInt -> out.write("i${value.value}e".toByteArray(Charsets.US_ASCII))
            is BencodeValue.BBytes -> {
                out.write("${value.value.size}:".toByteArray(Charsets.US_ASCII))
                out.write(value.value)
            }
            is BencodeValue.BList -> {
                out.write('l'.code)
                value.items.forEach { out.write(encode(it)) }
                out.write('e'.code)
            }
            is BencodeValue.BDict -> {
                out.write('d'.code)
                value.entries.toSortedMap().forEach { (key, item) ->
                    out.write(encode(BencodeValue.BBytes(key.toByteArray(Charsets.UTF_8))))
                    out.write(encode(item))
                }
                out.write('e'.code)
            }
        }
        return out.toByteArray()
    }
}
