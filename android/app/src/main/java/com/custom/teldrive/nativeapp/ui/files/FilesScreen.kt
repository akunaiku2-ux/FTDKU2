package com.custom.teldrive.nativeapp.ui.files

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.custom.teldrive.nativeapp.data.net.FileEntry
import org.koin.compose.viewmodel.koinViewModel

/**
 * Files: breadcrumbs, sort & list/grid toggles, Paging 3 lazy scrolling for
 * huge folders, multi-select, Mahmud-style File Action Bottom Sheet, and a
 * Speed-Dial FAB (Upload / New Folder / Download URL / Torrent / Magnet).
 */
@Composable
fun FilesScreen(viewModel: FilesViewModel = koinViewModel()) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val files = viewModel.files.collectAsLazyPagingItems()
    var speedDialOpen by remember { mutableStateOf(false) }
    var actionSheetFor by remember { mutableStateOf<FileEntry?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("files_screen")
            .padding(12.dp)
    ) {
        OutlinedTextField(
            value = state.search,
            onValueChange = viewModel::updateSearch,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("files_search"),
            placeholder = { Text("Search in Drive") },
            singleLine = true
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Breadcrumbs(state.breadcrumbs, viewModel::navigateTo)
            Row {
                IconButton(onClick = viewModel::toggleSort, modifier = Modifier.testTag("files_sort")) {
                    Icon(Icons.Filled.ViewList, contentDescription = "Sort")
                }
                IconButton(onClick = viewModel::toggleView, modifier = Modifier.testTag("files_view_toggle")) {
                    Icon(
                        if (state.gridMode) Icons.Filled.ViewList else Icons.Filled.ViewModule,
                        contentDescription = "Toggle view"
                    )
                }
            }
        }

        if (state.gridMode) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(120.dp),
                modifier = Modifier.fillMaxSize().testTag("files_grid"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(files.itemCount) { index ->
                    files[index]?.let { entry ->
                        FileGridItem(entry, onClick = {
                            if (entry.isDirectory) viewModel.openFolder(entry) else actionSheetFor = entry
                        }, onLongClick = { viewModel.toggleSelection(entry.id) })
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("files_list"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(files.itemCount) { index ->
                    files[index]?.let { entry ->
                        FileRow(
                            entry = entry,
                            selected = entry.id in state.selection,
                            onClick = {
                                if (entry.isDirectory) viewModel.openFolder(entry) else actionSheetFor = entry
                            },
                            onLongClick = { viewModel.toggleSelection(entry.id) }
                        )
                    }
                }
            }
        }
    }

    ExtendedFloatingActionButton(
        onClick = { speedDialOpen = true },
        icon = { Icon(Icons.Filled.Add, contentDescription = null) },
        text = { Text("New") },
        modifier = Modifier
            .padding(16.dp)
            .testTag("fab_speed_dial")
    )

    if (speedDialOpen) {
        SpeedDialSheet(
            onDismiss = { speedDialOpen = false },
            onUpload = { speedDialOpen = false },
            onNewFolder = { speedDialOpen = false },
            onDownloadUrl = { speedDialOpen = false }
        )
    }

    actionSheetFor?.let { entry ->
        FileActionSheet(
            entry = entry,
            onDismiss = { actionSheetFor = null },
            onAction = { action ->
                when (action) {
                    "delete" -> viewModel.deleteSelection()
                    else -> viewModel.openWith(entry)
                }
                actionSheetFor = null
            }
        )
    }
}

@Composable
fun Breadcrumbs(
    crumbs: List<Pair<String, String?>>,
    onNavigate: (Int) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        crumbs.forEachIndexed { index, (label, _) ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (index == crumbs.lastIndex) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable { onNavigate(index) }
                    .testTag("crumb_$index")
            )
            if (index != crumbs.lastIndex) Text("›", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun FileRow(entry: FileEntry, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("file_row_${entry.id}"),
        colors = if (selected) {
            CardDefaultsSelected()
        } else {
            CardDefaults.cardColors()
        }
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (entry.isDirectory) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    if (entry.isDirectory) "Folder" else formatBytes(entry.size),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
fun FileGridItem(entry: FileEntry, onClick: () -> Unit, onLongClick: () -> Unit) {
    Card(modifier = Modifier.clickable(onClick = onClick).testTag("file_grid_${entry.id}")) {
        Column(Modifier.padding(10.dp)) {
            Icon(
                if (entry.isDirectory) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(entry.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedDialSheet(
    onDismiss: () -> Unit,
    onUpload: () -> Unit,
    onNewFolder: () -> Unit,
    onDownloadUrl: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("speed_dial_sheet")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Create", style = MaterialTheme.typography.titleLarge)
            Button(onClick = onUpload, modifier = Modifier.fillMaxWidth().testTag("action_upload")) {
                Text("Upload Files")
            }
            Button(onClick = onNewFolder, modifier = Modifier.fillMaxWidth().testTag("action_new_folder")) {
                Text("New Folder")
            }
            Button(onClick = onDownloadUrl, modifier = Modifier.fillMaxWidth().testTag("action_download_url")) {
                Text("Download URL / Torrent / Magnet")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionSheet(
    entry: FileEntry,
    onDismiss: () -> Unit,
    onAction: (String) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("file_action_sheet")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entry.name, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            val actions = listOf(
                "preview" to "Preview / Stream",
                "download" to "Download",
                "open" to "Open With",
                "share" to "Share Public Link",
                "rename" to "Rename",
                "move" to "Move",
                "info" to "File Info",
                "favorite" to "Favorite",
                "archive" to "Archive",
                "delete" to "Delete"
            )
            actions.forEach { (key, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = { onAction(key) },
                    modifier = Modifier.testTag("file_action_$key")
                )
            }
        }
    }
}

@Composable
private fun CardDefaultsSelected() =
    androidx.compose.material3.CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer
    )

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.size - 1) {
        value /= 1024
        unit++
    }
    return String.format("%.1f %s", value, units[unit])
}
