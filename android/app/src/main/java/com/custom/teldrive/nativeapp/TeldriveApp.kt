package com.custom.teldrive.nativeapp

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.custom.teldrive.nativeapp.di.appModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

/**
 * Application entry point: Koin DI graph, notification channels, and (via the
 * default WorkManager initializer in the manifest merger) background workers.
 *
 * Never performs disk/network I/O on the main thread here — engine startup is
 * owned by [com.custom.teldrive.nativeapp.engine.TeldriveEngineCoordinator].
 */
class TeldriveApp : Application() {

    override fun onCreate() {
        super.onCreate()
        if (getKoinInstanceOrNull() == null) {
            startKoin {
                androidContext(this@TeldriveApp)
                modules(appModule)
            }
        }
        createNotificationChannels()
    }

    private fun getKoinInstanceOrNull(): org.koin.core.Koin? = try {
        org.koin.core.context.GlobalContext.get()
    } catch (_: Exception) {
        null
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CHANNEL_ENGINE,
                    getString(R.string.notification_channel_engine),
                    NotificationManager.IMPORTANCE_LOW
                ),
                NotificationChannel(
                    CHANNEL_TRANSFERS,
                    getString(R.string.notification_channel_transfers),
                    NotificationManager.IMPORTANCE_DEFAULT
                ),
                NotificationChannel(
                    CHANNEL_BACKUP,
                    getString(R.string.notification_channel_backup),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        )
    }

    companion object {
        const val CHANNEL_ENGINE = "engine"
        const val CHANNEL_TRANSFERS = "transfers"
        const val CHANNEL_BACKUP = "backup"
    }
}
