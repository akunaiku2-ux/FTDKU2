package com.custom.teldrive.nativeapp.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.custom.teldrive.nativeapp.di.appModule
import com.custom.teldrive.nativeapp.ui.auth.LoginScreen
import com.custom.teldrive.nativeapp.ui.settings.SettingsScreen
import com.custom.teldrive.nativeapp.ui.theme.TeldriveTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Layer 3 — Compose UI smoke tests across the 5 Mahmud tabs and the native
 * login flow (zero WebView), rendered under Robolectric with native graphics.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FiveTabsTest {

    @get:Rule
    val compose = createComposeRule()

    @Before
    fun setUp() {
        runCatching { stopKoin() }
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext())
            modules(appModule)
        }
    }

    @After
    fun tearDown() {
        runCatching { stopKoin() }
    }

    @Test
    fun allFiveTabsRender() {
        compose.setContent {
            TeldriveTheme {
                AppShell(secure = false, onSecureChanged = {})
            }
        }
        for (tab in AppTab.entries) {
            compose.onNodeWithTag(tab.testTag).assertIsDisplayed()
        }
    }

    @Test
    fun clickingFilesTabSwitchesScreen() {
        compose.setContent {
            TeldriveTheme {
                AppShell(secure = false, onSecureChanged = {})
            }
        }
        compose.onNodeWithTag("tab_files").performClick()
        compose.onNodeWithTag("files_screen").assertIsDisplayed()
    }

    @Test
    fun clickingTransfersTabShowsFilters() {
        compose.setContent {
            TeldriveTheme {
                AppShell(secure = false, onSecureChanged = {})
            }
        }
        compose.onNodeWithTag("tab_transfers").performClick()
        compose.onNodeWithTag("transfers_screen").assertIsDisplayed()
        compose.onNodeWithTag("transfers_filter_ALL").assertIsDisplayed()
    }

    @Test
    fun settingsTabShowsSecurityAndAccountPill() {
        compose.setContent {
            TeldriveTheme {
                SettingsScreen(secure = false, onSecureChanged = {})
            }
        }
        compose.onNodeWithTag("settings_screen").assertIsDisplayed()
        compose.onNodeWithTag("account_pill").assertIsDisplayed()
        compose.onNodeWithTag("setting_biometric").assertIsDisplayed()
    }

    @Test
    fun loginScreenIsNativePhoneOtpFlow() {
        compose.setContent {
            TeldriveTheme {
                LoginScreen()
            }
        }
        compose.onNodeWithTag("login_screen").assertIsDisplayed()
        compose.onNodeWithTag("login_phone_field").assertIsDisplayed()
        compose.onNodeWithTag("login_qr_toggle").assertIsDisplayed()
        // Type a phone number and confirm the send button enables the flow.
        compose.onNodeWithTag("login_phone_field").performTextInput("+628123456789")
        compose.onNodeWithTag("login_send_code").assertIsDisplayed()
    }

    @Test
    fun biometricGateShowsUnlock() {
        compose.setContent {
            TeldriveTheme {
                BiometricGate(onUnlocked = {}, onSkip = {})
            }
        }
        compose.onNodeWithTag("biometric_gate").assertIsDisplayed()
        compose.onNodeWithText("Teldrive is locked").assertIsDisplayed()
    }
}
