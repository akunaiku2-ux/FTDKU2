package com.custom.teldrive.nativeapp.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Non-secret app preferences. Anything credential-shaped goes through
 * [com.custom.teldrive.nativeapp.crypto.SecretBox] instead; this store only holds
 * UI/engine toggles that must survive process death (biometric lock, FLAG_SECURE,
 * auto-backup, tuning knobs).
 */
private val Context.preferencesStore: DataStore<Preferences> by preferencesDataStore(
    name = "teldrive_native_preferences"
)

data class AppPrefs(
    val biometricLock: Boolean = false,
    val flagSecure: Boolean = false,
    val autoBackup: Boolean = true,
    val lanSharing: Boolean = false,
    val uploadThreads: Int = 8,
    val downloadReadParallel: Int = 4
)

class AppPreferences(private val store: DataStore<Preferences>) {

    /** Production wiring: one DataStore file per app process. */
    constructor(context: Context) : this(context.preferencesStore)

    private object Keys {
        val biometricLock = booleanPreferencesKey("biometric_lock")
        val flagSecure = booleanPreferencesKey("flag_secure")
        val autoBackup = booleanPreferencesKey("auto_backup")
        val lanSharing = booleanPreferencesKey("lan_sharing")
        val uploadThreads = intPreferencesKey("upload_threads")
        val downloadReadParallel = intPreferencesKey("download_read_parallel")
    }

    val flow: Flow<AppPrefs> = store.data.map { prefs ->
        AppPrefs(
            biometricLock = prefs[Keys.biometricLock] ?: false,
            flagSecure = prefs[Keys.flagSecure] ?: false,
            autoBackup = prefs[Keys.autoBackup] ?: true,
            lanSharing = prefs[Keys.lanSharing] ?: false,
            uploadThreads = (prefs[Keys.uploadThreads] ?: 8).coerceIn(1, 32),
            downloadReadParallel = (prefs[Keys.downloadReadParallel] ?: 4).coerceIn(1, 32)
        )
    }

    suspend fun setBiometricLock(enabled: Boolean) {
        store.edit { it[Keys.biometricLock] = enabled }
    }

    suspend fun setFlagSecure(enabled: Boolean) {
        store.edit { it[Keys.flagSecure] = enabled }
    }

    suspend fun setAutoBackup(enabled: Boolean) {
        store.edit { it[Keys.autoBackup] = enabled }
    }

    suspend fun setLanSharing(enabled: Boolean) {
        store.edit { it[Keys.lanSharing] = enabled }
    }

    suspend fun setUploadThreads(value: Int) {
        store.edit { it[Keys.uploadThreads] = value.coerceIn(1, 32) }
    }

    suspend fun setDownloadReadParallel(value: Int) {
        store.edit { it[Keys.downloadReadParallel] = value.coerceIn(1, 32) }
    }
}
