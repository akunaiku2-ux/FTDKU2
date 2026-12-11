package com.custom.teldrive.nativeapp.di

import androidx.room.Room
import com.custom.teldrive.nativeapp.core.DefaultDispatcherProvider
import com.custom.teldrive.nativeapp.core.DispatcherProvider
import com.custom.teldrive.nativeapp.crypto.SecretBox
import com.custom.teldrive.nativeapp.crypto.SecretsVault
import com.custom.teldrive.nativeapp.data.local.TeldriveDb
import com.custom.teldrive.nativeapp.data.net.TeldriveApi
import com.custom.teldrive.nativeapp.data.repo.WorkspaceRepository
import com.custom.teldrive.nativeapp.engine.TeldriveEngineCoordinator
import com.custom.teldrive.nativeapp.ui.auth.LoginViewModel
import com.custom.teldrive.nativeapp.ui.files.FilesViewModel
import com.custom.teldrive.nativeapp.ui.gallery.GalleryViewModel
import com.custom.teldrive.nativeapp.ui.home.HomeViewModel
import com.custom.teldrive.nativeapp.ui.settings.BotPoolViewModel
import com.custom.teldrive.nativeapp.ui.settings.SettingsViewModel
import com.custom.teldrive.nativeapp.ui.transfers.TransfersViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/**
 * Koin graph. Room = Android-local state only (never the Neon database).
 * Engine coordinator is a process-wide singleton guarded by its own Mutex.
 */
val appModule = module {

    single<DispatcherProvider> { DefaultDispatcherProvider }

    single { com.custom.teldrive.nativeapp.data.prefs.AppPreferences(androidContext()) }
    single<SecretsVault> { SecretsVault() }
    single<SecretBox> { get<SecretsVault>() }

    single<TeldriveDb> {
        Room.databaseBuilder(androidContext(), TeldriveDb::class.java, TeldriveDb.NAME)
            .fallbackToDestructiveMigration(dropAllTables = false)
            .build()
    }

    single { get<TeldriveDb>().workspaceProfileDao() }
    single { get<TeldriveDb>().aria2TaskDao() }
    single { get<TeldriveDb>().botDao() }
    single { get<TeldriveDb>().backupRuleDao() }

    single { WorkspaceRepository(get(), get()) }

    single { TeldriveEngineCoordinator() }

    factory {
        // A fresh API client bound to whatever profile is active; token is
        // held by the session holder below.
        val session: SessionHolder = get()
        TeldriveApi(baseUrl = session.baseUrl(), tokenProvider = session::accessToken)
    }

    // Lazy factory used by ViewModels: resolve a fresh client per call.
    factory<() -> TeldriveApi> {
        { get<TeldriveApi>() }
    }

    single { SessionHolder() }

    viewModelOf(::HomeViewModel)
    viewModelOf(::FilesViewModel)
    viewModelOf(::GalleryViewModel)
    viewModelOf(::TransfersViewModel)
    viewModelOf(::SettingsViewModel)
    viewModelOf(::BotPoolViewModel)
    viewModelOf(::LoginViewModel)
}

/**
 * Holds the active session (base URL + bearer token) for the engine API.
 * Updated by the workspace switcher; read by every TeldriveApi instance.
 */
class SessionHolder {
    @Volatile
    private var url: String = "http://127.0.0.1:18080"

    @Volatile
    private var token: String? = null

    fun baseUrl(): String = url

    fun updateBaseUrl(newUrl: String) {
        url = newUrl
    }

    suspend fun accessToken(): String? = token

    fun updateToken(newToken: String?) {
        token = newToken
    }
}
