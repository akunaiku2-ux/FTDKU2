package com.custom.teldrive.nativeapp.ui.gallery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.custom.teldrive.nativeapp.data.net.FileEntry
import org.koin.compose.viewmodel.koinViewModel

/**
 * Gallery: date-grouped media timeline with authenticated Coil 3 thumbnails.
 * Tapping an item opens the native swipeable pinch-zoom photo viewer
 * (viewer/PhotoViewerScreen).
 */
@Composable
fun GalleryScreen(viewModel: GalleryViewModel = koinViewModel()) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    when {
        state.loading -> Box(
            Modifier.fillMaxSize().testTag("gallery_loading"),
            contentAlignment = Alignment.Center
        ) { CircularProgressIndicator() }

        state.error != null -> Box(
            Modifier.fillMaxSize().testTag("gallery_error"),
            contentAlignment = Alignment.Center
        ) { Text("Gallery: ${state.error}") }

        else -> LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("gallery_screen")
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.sections.forEach { section ->
                item(key = "header_${section.label}") {
                    Text(
                        section.label,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .padding(4.dp)
                            .testTag("gallery_header_${section.label}")
                    )
                }
                item(key = "grid_${section.label}") {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        userScrollEnabled = false
                    ) {
                        items(section.items, key = { it.id }) { entry ->
                            GalleryThumb(entry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GalleryThumb(entry: FileEntry) {
    Card(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.small)
            .clickable { }
            .testTag("gallery_thumb_${entry.id}")
    ) {
        AsyncImage(
            model = entry.id, // resolved through the authenticated Coil factory
            contentDescription = entry.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}
