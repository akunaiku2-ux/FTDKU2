package com.custom.teldrive.nativeapp.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Layer 2 — durable preferences. Each test gets its own DataStore file so the
 * assertions never depend on JUnit's method ordering.
 */
@RunWith(RobolectricTestRunner::class)
class AppPreferencesTest {

    private lateinit var scope: CoroutineScope
    private lateinit var store: DataStore<Preferences>
    private lateinit var preferences: AppPreferences
    private lateinit var file: File

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        file = File.createTempFile("app-prefs", ".preferences_pb").apply { delete() }
        store = PreferenceDataStoreFactory.create(scope = scope) { file }
        preferences = AppPreferences(store)
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    @Test
    fun `defaults are safe`() = runBlocking {
        val prefs = preferences.flow.first()
        assertFalse("biometric lock defaults off", prefs.biometricLock)
        assertFalse("FLAG_SECURE defaults off", prefs.flagSecure)
        assertTrue("auto-backup defaults on", prefs.autoBackup)
        assertEquals(8, prefs.uploadThreads)
        assertEquals(4, prefs.downloadReadParallel)
    }

    @Test
    fun `security toggles round-trip`() = runBlocking {
        preferences.setBiometricLock(true)
        preferences.setFlagSecure(true)
        preferences.setAutoBackup(false)

        val prefs = preferences.flow.first()
        assertTrue("biometric lock persisted", prefs.biometricLock)
        assertTrue("FLAG_SECURE persisted", prefs.flagSecure)
        assertFalse("auto-backup persisted", prefs.autoBackup)

        preferences.setBiometricLock(false)
        preferences.setFlagSecure(false)
        assertFalse(preferences.flow.first().biometricLock)
        assertFalse(preferences.flow.first().flagSecure)
    }

    @Test
    fun `tuning values are clamped to the supported range`() = runBlocking {
        preferences.setUploadThreads(999)
        preferences.setDownloadReadParallel(0)

        val prefs = preferences.flow.first()
        assertEquals("upload threads clamp to 32", 32, prefs.uploadThreads)
        assertEquals("download parallelism clamp to 1", 1, prefs.downloadReadParallel)
    }
}
