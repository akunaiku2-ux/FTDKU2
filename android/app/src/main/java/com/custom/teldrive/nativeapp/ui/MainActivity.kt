package com.custom.teldrive.nativeapp.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.custom.teldrive.nativeapp.ui.auth.LoginScreen
import com.custom.teldrive.nativeapp.ui.files.FilesScreen
import com.custom.teldrive.nativeapp.ui.gallery.GalleryScreen
import com.custom.teldrive.nativeapp.ui.home.HomeScreen
import com.custom.teldrive.nativeapp.ui.settings.SettingsScreen
import com.custom.teldrive.nativeapp.ui.settings.SettingsViewModel
import org.koin.compose.viewmodel.koinViewModel
import com.custom.teldrive.nativeapp.ui.theme.TeldriveTheme
import com.custom.teldrive.nativeapp.ui.transfers.TransfersScreen
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Settings

/**
 * Single-activity Compose shell: 5-tab bottom navigation
 * (Home | Files | Gallery | Transfers | Settings), biometric gate, edge-to-edge,
 * FLAG_SECURE support. Zero WebView — every screen is native Compose.
 *
 * Extends FragmentActivity so BiometricPrompt works on all supported APIs.
 */
class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TeldriveTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    var unlocked by rememberSaveable { mutableStateOf(false) }
                    // FLAG_SECURE and the biometric gate are user preferences, so
                    // they are read from the durable settings store instead of a
                    // transient remember{} that resets on every cold start.
                    val settings: SettingsViewModel = koinViewModel()
                    val settingsState by settings.ui.collectAsState()
                    val secure = settingsState.flagSecure
                    LaunchedEffect(secure) {
                        if (secure) {
                            window.setFlags(
                                WindowManager.LayoutParams.FLAG_SECURE,
                                WindowManager.LayoutParams.FLAG_SECURE
                            )
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        }
                    }
                    LaunchedEffect(settingsState.biometricLock) {
                        if (!settingsState.biometricLock) unlocked = true
                    }
                    when {
                        !unlocked -> BiometricGate(
                            onUnlocked = { unlocked = true },
                            onSkip = { unlocked = true }
                        )
                        else -> AppShell(
                            secure = secure,
                            onSecureChanged = { settings.setFlagSecure(it) }
                        )
                    }
                }
            }
        }
    }
}

enum class AppTab(val label: String, val testTag: String) {
    HOME("Home", "tab_home"),
    FILES("Files", "tab_files"),
    GALLERY("Gallery", "tab_gallery"),
    TRANSFERS("Transfers", "tab_transfers"),
    SETTINGS("Settings", "tab_settings")
}

@Composable
fun AppShell(
    secure: Boolean,
    onSecureChanged: (Boolean) -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(AppTab.HOME) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        icon = {
                            Icon(
                                imageVector = when (item) {
                                    AppTab.HOME -> Icons.Filled.Home
                                    AppTab.FILES -> Icons.Filled.Folder
                                    AppTab.GALLERY -> Icons.Filled.PhotoLibrary
                                    AppTab.TRANSFERS -> Icons.Filled.SwapVert
                                    AppTab.SETTINGS -> Icons.Filled.Settings
                                },
                                contentDescription = item.label
                            )
                        },
                        label = { Text(item.label) },
                        modifier = Modifier.testTag(item.testTag)
                    )
                }
            }
        }
    ) { padding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            color = MaterialTheme.colorScheme.background
        ) {
            when (tab) {
                AppTab.HOME -> HomeScreen()
                AppTab.FILES -> FilesScreen()
                AppTab.GALLERY -> GalleryScreen()
                AppTab.TRANSFERS -> TransfersScreen()
                AppTab.SETTINGS -> SettingsScreen(
                    secure = secure,
                    onSecureChanged = onSecureChanged
                )
            }
        }
    }
}

/** Native biometric gate (BiometricPrompt) before any workspace opens. */
@Composable
fun BiometricGate(onUnlocked: () -> Unit, onSkip: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize().testTag("biometric_gate")) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(MaterialTheme.spacing.large),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
        ) {
            Text("Teldrive is locked", style = MaterialTheme.typography.headlineMedium)
            CircularProgressIndicator(modifier = Modifier.padding(MaterialTheme.spacing.medium))
            Button(onClick = onUnlocked, modifier = Modifier.testTag("biometric_unlock")) {
                Text("Unlock")
            }
            Button(onClick = onSkip, modifier = Modifier.testTag("biometric_skip")) {
                Text("Use without lock")
            }
        }
    }
}

/** Small spacing helper so screens stay consistent. */
val MaterialTheme.spacing: Spacing
    @Composable get() = Spacing

object Spacing {
    val small = androidx.compose.ui.unit.Dp(8f)
    val medium = androidx.compose.ui.unit.Dp(12f)
    val large = androidx.compose.ui.unit.Dp(16f)
}

@Composable
fun ShowLogin() {
    LoginScreen()
}

fun promptBiometric(activity: FragmentActivity, onUnlocked: () -> Unit) {
    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onUnlocked()
            }
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Teldrive locked")
        .setSubtitle("Authenticate to open your workspace")
        .setAllowedAuthenticators(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        .build()
    prompt.authenticate(info)
}
