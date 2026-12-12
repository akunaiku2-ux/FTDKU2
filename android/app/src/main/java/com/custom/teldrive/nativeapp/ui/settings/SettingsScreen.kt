package com.custom.teldrive.nativeapp.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.custom.teldrive.nativeapp.data.config.WorkspaceProfile
import org.koin.compose.viewmodel.koinViewModel

/**
 * Settings: Mahmud-style grouped M3 Expressive cards + teldrive native tuning
 * (upload-threads, download-read-parallel, LAN HTTP/WebDAV toggle), Android
 * Auto-Backup, Bot Pool Manager entry, Biometric App Lock, FLAG_SECURE,
 * Trash/Favorites/Shared Links.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    secure: Boolean,
    onSecureChanged: (Boolean) -> Unit,
    viewModel: SettingsViewModel = koinViewModel()
) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    var switcherOpen by remember { mutableStateOf(false) }
    var botPoolOpen by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen")
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AccountPill(
                profile = state.activeProfile,
                onClick = { switcherOpen = true }
            )
        }
        item {
            SettingsCard("Security") {
                SwitchRow("Biometric App Lock", state.biometricLock, viewModel::setBiometricLock, "setting_biometric")
                SwitchRow("FLAG_SECURE (block screenshots)", secure, onSecureChanged, "setting_flag_secure")
            }
        }
        item {
            SettingsCard("Transfer tuning") {
                SwitchRow("LAN / WebDAV sharing", state.lanSharing, viewModel::setLanSharing, "setting_lan")
                SliderRow("Upload threads", state.uploadThreads.toFloat(), 1f..32f, {
                    viewModel.setUploadThreads(it.toInt())
                }, "setting_upload_threads")
                SliderRow(
                    "Download read parallel",
                    state.downloadReadParallel.toFloat(), 1f..32f,
                    { viewModel.setDownloadReadParallel(it.toInt()) },
                    "setting_download_parallel"
                )
            }
        }
        item {
            SettingsCard("Automation & bots") {
                SwitchRow("Android Auto-Backup", state.autoBackupEnabled, viewModel::setAutoBackup, "setting_auto_backup")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Transfer Bot Pool", style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = { botPoolOpen = true }, modifier = Modifier.testTag("open_bot_pool")) {
                        Text("Manage")
                    }
                }
            }
        }
        item {
            SettingsCard("Library") {
                TextButton(onClick = {}, modifier = Modifier.testTag("nav_trash")) { Text("Trash") }
                TextButton(onClick = {}, modifier = Modifier.testTag("nav_favorites")) { Text("Favorites") }
                TextButton(onClick = {}, modifier = Modifier.testTag("nav_shared")) { Text("Shared Links") }
            }
        }
    }

    if (switcherOpen) {
        WorkspaceSwitcherSheet(
            profiles = emptyList(),
            onSelect = { switcherOpen = false },
            onAdd = { switcherOpen = false },
            onDismiss = { switcherOpen = false }
        )
    }
    if (botPoolOpen) {
        ModalBottomSheet(onDismissRequest = { botPoolOpen = false }) {
            BotPoolScreen(onClose = { botPoolOpen = false })
        }
    }
}

@Composable
fun AccountPill(profile: WorkspaceProfile?, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("account_pill")
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 12.dp)) {
                Text(profile?.displayLabel ?: "Add workspace", style = MaterialTheme.typography.titleMedium)
                Text(
                    profile?.telegramUsername?.let { "@$it" } ?: "Neon URL + API_ID + HASH_ID",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().testTag("settings_card_$title")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, tag: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, tag: String) {
    Column(Modifier.fillMaxWidth().testTag(tag)) {
        Text("$label: ${value.toInt()}", style = MaterialTheme.typography.bodyLarge)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceSwitcherSheet(
    profiles: List<WorkspaceProfile>,
    onSelect: (WorkspaceProfile) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("switcher_sheet")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Switch workspace", style = MaterialTheme.typography.titleLarge)
            profiles.forEach { profile ->
                Card(modifier = Modifier.fillMaxWidth().clickable { onSelect(profile) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.AccountCircle, contentDescription = null)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(profile.displayLabel, style = MaterialTheme.typography.titleMedium)
                            Text(profile.authState.name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            TextButton(onClick = onAdd, modifier = Modifier.testTag("switcher_add")) {
                Text("Add workspace (Neon URL + API_ID + HASH_ID)")
            }
        }
    }
}
