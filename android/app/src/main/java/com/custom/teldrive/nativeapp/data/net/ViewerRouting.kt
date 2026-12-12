package com.custom.teldrive.nativeapp.data.net

/**
 * Which viewer can render an entry. Pure logic on purpose: the mapping is the
 * only thing that decides whether a tap opens a player, an image, a PDF, a zip
 * listing or plain text — so it is unit-tested without Android.
 */
enum class ViewerKind { STREAM, IMAGE, PDF, ZIP, TEXT, UNSUPPORTED }

object ViewerRouting {

    private val textExtensions = setOf(
        "txt", "md", "log", "json", "yaml", "yml", "toml", "ini", "csv",
        "kt", "kts", "java", "py", "js", "ts", "tsx", "go", "rs", "c", "h", "cpp", "sh", "sql", "xml", "html", "css"
    )

    /**
     * Encrypted entries stay unsupported: the engine serves ciphertext, so a
     * viewer would render garbage. They keep the "Download" action instead.
     */
    fun kindOf(entry: FileEntry): ViewerKind {
        if (entry.isDirectory || entry.encryption) return ViewerKind.UNSUPPORTED
        val mime = entry.mimeType.lowercase()
        return when {
            mime.startsWith("video/") || mime.startsWith("audio/") -> ViewerKind.STREAM
            mime.startsWith("image/") -> ViewerKind.IMAGE
            mime == "application/pdf" -> ViewerKind.PDF
            mime.contains("zip") -> ViewerKind.ZIP
            mime.startsWith("text/") -> ViewerKind.TEXT
            extension(entry.name) in textExtensions -> ViewerKind.TEXT
            else -> ViewerKind.UNSUPPORTED
        }
    }

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase()
}
