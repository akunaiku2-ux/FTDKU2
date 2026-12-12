package com.custom.teldrive.nativeapp.ui

import androidx.biometric.BiometricPrompt
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The gate must tell the user *why* unlocking failed instead of leaving a
 * spinner behind. Robolectric is used because the codes come from androidx.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BiometricGateTest {

    @Test
    fun `hardware problems explain themselves`() {
        assertTrue(biometricErrorMessage(BiometricPrompt.ERROR_HW_NOT_PRESENT).contains("no biometric sensor"))
        assertTrue(biometricErrorMessage(BiometricPrompt.ERROR_HW_UNAVAILABLE).contains("busy"))
    }

    @Test
    fun `missing enrollment points at system settings`() {
        assertTrue(biometricErrorMessage(BiometricPrompt.ERROR_NO_BIOMETRICS).contains("enrolled"))
    }

    @Test
    fun `lockout tells the user to fall back to the device pin`() {
        assertTrue(biometricErrorMessage(BiometricPrompt.ERROR_LOCKOUT).contains("PIN"))
        assertTrue(biometricErrorMessage(BiometricPrompt.ERROR_LOCKOUT_PERMANENT).contains("PIN"))
    }

    @Test
    fun `cancellation and unknown codes still produce a message`() {
        assertTrue(biometricErrorMessage(BiometricPrompt.ERROR_USER_CANCELED).contains("cancelled"))
        assertTrue(biometricErrorMessage(BiometricPrompt.ERROR_NEGATIVE_BUTTON).contains("cancelled"))
        assertTrue(biometricErrorMessage(-42).contains("-42"))
    }
}
