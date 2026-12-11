package com.custom.teldrive.nativeapp.ui.transfers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel

/**
 * Transfers: segmented filter (All | Drive | Aria2 | History), live speed/ETA,
 * worker badges, pause/resume/cancel/retry per row.
 */
@Composable
fun TransfersScreen(viewModel: TransfersViewModel = koinViewModel()) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("transfers_screen")
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransfersViewModel.Filter.entries.forEach { filter ->
                FilterChip(
                    selected = state.filter == filter,
                    onClick = { viewModel.setFilter(filter) },
                    label = { Text(filter.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    modifier = Modifier.testTag("transfers_filter_${filter.name}")
                )
            }
        }
        Text("Total speed: ${state.totalSpeed}", style = MaterialTheme.typography.bodyLarge)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.rows, key = { it.task.taskId }) { row ->
                Card(modifier = Modifier.fillMaxWidth().testTag("transfer_row_${row.task.taskId}")) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.task.displayName.ifBlank { row.task.source }, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${row.task.status.name} · ${row.badge}" +
                                (if (row.speedText.isNotBlank()) " · ${row.speedText}" else "") +
                                (if (row.etaText.isNotBlank()) " · ${row.etaText}" else ""),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { viewModel.pause(row.task.taskId) }) { Text("Pause") }
                            TextButton(onClick = { viewModel.resume(row.task.taskId) }) { Text("Resume") }
                            TextButton(onClick = { viewModel.cancel(row.task.taskId) }) { Text("Cancel") }
                            TextButton(onClick = { viewModel.retry(row.task.taskId) }) { Text("Retry") }
                        }
                    }
                }
            }
        }
    }
}
