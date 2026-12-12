package com.custom.teldrive.nativeapp.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.custom.teldrive.nativeapp.engine.EngineState
import org.koin.compose.viewmodel.koinViewModel

/**
 * Home: storage & library summary (TB/PB clean formatting for 100 TB+
 * libraries), engine & bot-pool status badge, category tiles, recent files.
 */
@Composable
fun HomeScreen(viewModel: HomeViewModel = koinViewModel()) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_screen")
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = state.activeProfile?.displayLabel ?: "No workspace yet",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.testTag("home_title")
            )
        }
        item {
            EngineStatusBadge(state.engineState)
        }
        item {
            StorageCard(
                totalSize = state.statistics?.totalSize ?: 0L,
                fileCount = state.statistics?.fileCount ?: 0L,
                folderCount = state.statistics?.folderCount ?: 0L
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CategoryTile("Photos", Modifier.weight(1f))
                CategoryTile("Videos", Modifier.weight(1f))
                CategoryTile("Documents", Modifier.weight(1f))
            }
        }
        item {
            Text("Recent files", style = MaterialTheme.typography.titleLarge)
        }
        items(state.profiles) { profile ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(profile.displayLabel, style = MaterialTheme.typography.titleMedium)
                    Text(
                        profile.authState.name.lowercase().replace('_', ' '),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
fun EngineStatusBadge(engineState: EngineState) {
    val (label, color) = when (engineState) {
        is EngineState.Ready -> "Engine ready · 127.0.0.1:${engineState.port}" to
            com.custom.teldrive.nativeapp.ui.theme.StatusReady
        is EngineState.Starting -> "Engine starting…" to
            com.custom.teldrive.nativeapp.ui.theme.StatusCooldown
        is EngineState.Error -> "Engine error: ${engineState.message}" to
            com.custom.teldrive.nativeapp.ui.theme.StatusError
        EngineState.Stopped -> "Engine stopped" to
            MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("engine_badge"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("●", color = color)
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun StorageCard(totalSize: Long, fileCount: Long, folderCount: Long) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("storage_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Storage", style = MaterialTheme.typography.titleMedium)
            Text(
                HomeViewModel.formatSize(totalSize),
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.testTag("storage_total")
            )
            Text("$fileCount files · $folderCount folders", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun CategoryTile(label: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier.testTag("category_$label")) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}
