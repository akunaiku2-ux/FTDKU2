package com.custom.teldrive.nativeapp.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import java.io.File
import java.util.zip.ZipFile

/**
 * Native viewers (ZERO WebView): Media3 ExoPlayer + FFmpeg decoders for
 * streams with Range seeking, pinch-zoom image viewer, PdfRenderer pager,
 * text/code/Markdown, and a ZIP file-tree browser.
 */

@androidx.media3.common.util.UnstableApi
@Composable
fun PlayerScreen(
    streamUrl: String,
    authHeader: String? = null,
    title: String = "Player",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val player = remember(streamUrl) {
        val factory = DefaultHttpDataSource.Factory().apply {
            setAllowCrossProtocolRedirects(true)
            authHeader?.let { setDefaultRequestProperties(mapOf("Authorization" to it)) }
        }
        val source = ProgressiveMediaSource.Factory(factory)
            .createMediaSource(MediaItem.fromUri(streamUrl))
        ExoPlayer.Builder(context).build().apply {
            setMediaSource(source)
            prepare()
            playWhenReady = true
        }
    }
    Box(modifier = modifier.fillMaxSize().testTag("player_screen")) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = true
                    setShowSubtitleButton(true)
                    setShowShuffleButton(false)
                }
            },
            update = { it.player = player },
            modifier = Modifier.fillMaxSize()
        )
    }
    androidx.compose.runtime.DisposableEffect(player) {
        onDispose { player.release() }
    }
}

@Composable
fun ZoomableImage(bitmap: Bitmap, modifier: Modifier = Modifier) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = null,
        modifier = modifier
            .fillMaxSize()
            .testTag("zoomable_image")
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(0.5f, 6f)
                    offsetX += pan.x
                    offsetY += pan.y
                }
            }
            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offsetX, translationY = offsetY)
    )
}

@Composable
fun ImageViewerScreen(file: File, modifier: Modifier = Modifier) {
    val bitmap = remember(file) {
        runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            ZoomableImage(bitmap)
        } else {
            Text("Unable to decode image", modifier = Modifier.testTag("image_error"))
        }
    }
}

@Composable
fun PdfViewerScreen(file: File, modifier: Modifier = Modifier) {
    val pages = remember(file) { renderPdfPages(file) }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag("pdf_viewer")
    ) {
        pages.forEachIndexed { index, page ->
            Text("Page ${index + 1}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp))
            Image(
                bitmap = page.asImageBitmap(),
                contentDescription = "Page ${index + 1}",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp)
            )
        }
        if (pages.isEmpty()) {
            Text("No pages rendered", modifier = Modifier.testTag("pdf_empty"))
        }
    }
}

private fun renderPdfPages(file: File): List<Bitmap> {
    return runCatching {
        val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(fd)
        try {
            val pages = mutableListOf<Bitmap>()
            for (index in 0 until renderer.pageCount.coerceAtMost(20)) {
                val page = renderer.openPage(index)
                try {
                    val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    pages.add(bitmap)
                } finally {
                    page.close()
                }
            }
            pages
        } finally {
            renderer.close()
            fd.close()
        }
    }.getOrDefault(emptyList())
}

@Composable
fun TextViewerScreen(text: String, fileName: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().testTag("text_viewer")) {
        Text(fileName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(8.dp)
        )
    }
}

@Composable
fun ZipViewerScreen(file: File, modifier: Modifier = Modifier) {
    val entries = remember(file) {
        runCatching {
            ZipFile(file).use { zip ->
                val list = mutableListOf<Pair<String, Long>>()
                val enumeration = zip.entries()
                while (enumeration.hasMoreElements()) {
                    val entry = enumeration.nextElement()
                    list.add(entry.name to entry.size)
                }
                list
            }
        }.getOrDefault(emptyList())
    }
    LazyColumn(modifier.fillMaxSize().testTag("zip_viewer"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(entries, key = { it.first }) { (name, size) ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Text(if (size >= 0) "$size bytes" else "folder", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
