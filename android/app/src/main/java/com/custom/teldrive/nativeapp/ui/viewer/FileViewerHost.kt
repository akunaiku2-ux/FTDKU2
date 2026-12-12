package com.custom.teldrive.nativeapp.ui.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.custom.teldrive.nativeapp.data.net.FileEntry
import com.custom.teldrive.nativeapp.data.net.ViewerKind
import com.custom.teldrive.nativeapp.data.net.ViewerRouting
import java.io.File

/**
 * Opens [entry] in the viewer that matches its type. Media streams straight
 * from the engine; image/PDF/zip are fetched into the cache dir first, and text
 * is read as UTF-8. The engine is kept awake for the duration via the caller.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
@Composable
fun FileViewerHost(
    entry: FileEntry,
    streamUrl: Pair<String, String?>,
    fetchFile: suspend (File) -> File,
    fetchText: suspend () -> String,
    onClose: () -> Unit
) {
    val kind = remember(entry.id) { ViewerRouting.kindOf(entry) }
    val cacheDir = LocalContext.current.cacheDir
    var localFile by remember(entry.id) { mutableStateOf<File?>(null) }
    var text by remember(entry.id) { mutableStateOf<String?>(null) }
    var error by remember(entry.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(entry.id) {
        when (kind) {
            ViewerKind.IMAGE, ViewerKind.PDF, ViewerKind.ZIP ->
                runCatching { fetchFile(cacheDir) }
                    .onSuccess { localFile = it }
                    .onFailure { error = it.message ?: "download failed" }
            ViewerKind.TEXT ->
                runCatching { fetchText() }
                    .onSuccess { text = it }
                    .onFailure { error = it.message ?: "download failed" }
            else -> Unit
        }
    }

    Surface(modifier = Modifier.fillMaxSize().testTag("file_viewer")) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp)
                )
                TextButton(onClick = onClose, modifier = Modifier.testTag("viewer_close")) {
                    Text("Close")
                }
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    error != null -> Text(
                        "Cannot open this file: $error",
                        modifier = Modifier.padding(16.dp).testTag("viewer_error")
                    )
                    kind == ViewerKind.STREAM -> PlayerScreen(
                        streamUrl = streamUrl.first,
                        authHeader = streamUrl.second,
                        title = entry.name
                    )
                    kind == ViewerKind.TEXT && text != null -> TextViewerScreen(text!!, entry.name)
                    kind != ViewerKind.TEXT && localFile != null -> when (kind) {
                        ViewerKind.IMAGE -> ImageViewerScreen(localFile!!)
                        ViewerKind.PDF -> PdfViewerScreen(localFile!!)
                        ViewerKind.ZIP -> ZipViewerScreen(localFile!!)
                        else -> Text("Preview unavailable")
                    }
                    else -> CircularProgressIndicator(modifier = Modifier.testTag("viewer_loading"))
                }
            }
        }
    }
}
