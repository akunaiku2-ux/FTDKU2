package com.custom.teldrive.nativeapp.data.prefs

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Layer 2 — durable preferences. The security toggles must survive a process
 * restart, so they are asserted against the real DataStore implementation.
 */
@RunWith(RobolectricTestRunner::class)
class AppPreferencesTest {

    private val preferences = AppPreferences(ApplicationProvider.getApplicationContext())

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
