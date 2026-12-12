package com.custom.teldrive.nativeapp.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel

/**
 * Feature 2 UI — Transfer Bots: single/batch paste (masked tokens),
 * "Verify All Bots" (Admin Ready / Not in Channel / Missing Admin Rights /
 * Invalid Token / Cooldown), enable toggles.
 */
@Composable
fun BotPoolScreen(
    onClose: () -> Unit,
    viewModel: BotPoolViewModel = koinViewModel()
) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Transfer Bots", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = state.pasteBuffer,
            onValueChange = viewModel::updatePaste,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp)
                .testTag("bot_paste_field"),
            placeholder = { Text("Paste bot token(s) — one per line") }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = viewModel::addFromPaste, modifier = Modifier.testTag("bot_add")) { Text("Add") }
            Button(onClick = { viewModel.verifyAll() }, modifier = Modifier.testTag("bot_verify_all")) {
                Text(if (state.verifying) "Verifying…" else "Verify All Bots")
            }
        }
        if (state.message.isNotBlank()) {
            Text(state.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("bot_message"))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.rows, key = { it.entity.botId }) { row ->
                Card(modifier = Modifier.fillMaxWidth().testTag("bot_row_${row.entity.botId}")) {
                    Row(
                        Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(row.entity.botUsername.ifBlank { row.maskedToken }, style = MaterialTheme.typography.titleMedium)
                            Text(row.status.ifBlank { "unverified" }, style = MaterialTheme.typography.bodyMedium)
                            if (row.detail.isNotBlank()) {
                                Text(row.detail, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Switch(
                            checked = row.entity.enabled,
                            onCheckedChange = { viewModel.toggleEnabled(row.entity.botId, it) }
                        )
                        TextButton(onClick = { viewModel.remove(row.entity.botId) }) { Text("Remove") }
                    }
                }
            }
        }
        TextButton(onClick = onClose, modifier = Modifier.testTag("bot_pool_close")) { Text("Done") }
    }
}
