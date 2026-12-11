package com.custom.teldrive.nativeapp.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.custom.teldrive.nativeapp.R
import com.custom.teldrive.nativeapp.TeldriveApp
import com.custom.teldrive.nativeapp.data.aria2.Aria2RpcClient
import com.custom.teldrive.nativeapp.engine.ProcessController
import com.custom.teldrive.nativeapp.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.security.SecureRandom

/**
 * ForegroundService (`dataSync`) hosting the built-in aria2 engine
 * (`libaria2c.so`, arm64-v8a). The binary binds to a random loopback port with
 * a random `--rpc-secret` per launch (W^X jniLibs, exec from nativeLibraryDir).
 *
 * Orphan guard: stale libaria2c PIDs are reaped before each start; the engine
 * shuts down via aria2.forceShutdown when idle.
 */
class Aria2EngineService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var controller: ProcessController? = null
    private var rpcPort: Int = 0
    private var rpcSecret: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                scope.launch { stopEngine() }
                return START_NOT_STICKY
            }
            else -> {
                startForegroundWithNotification()
                scope.launch { startEngine() }
            }
        }
        return START_STICKY
    }

    private fun startForegroundWithNotification() {
        val notification: Notification = NotificationCompat.Builder(this, TeldriveApp.CHANNEL_TRANSFERS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Aria2 engine running")
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .addAction(0, "Stop", stopPendingIntent())
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopPendingIntent(): PendingIntent =
        PendingIntent.getService(
            this, 1,
            Intent(this, Aria2EngineService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private suspend fun startEngine() {
        if (controller?.isRunning == true) return
        val process = ProcessController("aria2c", ENGINE_LIBRARY)
        controller = process
        try {
            val pidFile = File(filesDir, "aria2c.pid")
            process.reapOrphan(pidFile)
            rpcPort = com.custom.teldrive.nativeapp.engine.PortAllocator.allocateFreePort()
            rpcSecret = generateSecret()
            val staging = File(cacheDir, "aria2-staging").apply { mkdirs() }
            val logFile = File(cacheDir, "aria2c.log")
            process.start(
                context = this,
                args = listOf(
                    "--enable-rpc",
                    "--rpc-listen-port=$rpcPort",
                    "--rpc-secret=$rpcSecret",
                    "--rpc-listen-all=false",
                    "--dir=${File(getExternalFilesDir(null), "Download/Teldrive").apply { mkdirs() }.absolutePath}",
                    "--input-file=/dev/null",
                    "--max-concurrent-downloads=5",
                    "--split=8",
                    "--min-split-size=5M",
                    "--file-allocation=falloc",
                    "--no-conf",
                    "--daemon=false"
                ),
                env = mapOf("TMPDIR" to staging.absolutePath),
                logFile = logFile,
                pidFile = pidFile
            )
            Aria2Runtime.install(Aria2RpcClient("http://127.0.0.1:$rpcPort/jsonrpc", rpcSecret))
            // Idle auto-shutdown loop: forceShutdown after extended idleness is
            // driven by Aria2Runtime.notifyActivity() resets.
            scope.launch {
                var idleMs = 0L
                while (controller?.isRunning == true) {
                    delay(30_000)
                    idleMs += 30_000
                    if (idleMs >= IDLE_SHUTDOWN_MS && !Aria2Runtime.hasActiveTasks()) {
                        stopEngine()
                        break
                    }
                    if (Aria2Runtime.consumeActivity()) idleMs = 0
                }
            }
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private suspend fun stopEngine() {
        runCatching { Aria2Runtime.client?.forceShutdown() }
        controller?.stop()
        controller = null
        Aria2Runtime.clear()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.launch { stopEngine() }
        scope.cancel()
        super.onDestroy()
    }

    private fun generateSecret(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val ACTION_STOP = "com.custom.teldrive.nativeapp.action.STOP_ARIA2"
        const val ENGINE_LIBRARY = "libaria2c.so"
        const val NOTIFICATION_ID = 42
        const val IDLE_SHUTDOWN_MS = 10 * 60 * 1000L

        fun start(context: Context) {
            val intent = Intent(context, Aria2EngineService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}

/**
 * Process-wide holder for the running RPC client + task activity tracking.
 * Read by Aria2ViewModel and the download workers.
 */
object Aria2Runtime {
    @Volatile
    var client: Aria2RpcClient? = null
        private set

    @Volatile
    private var activity: Boolean = false

    @Volatile
    var activeTaskCount: Int = 0

    fun install(client: Aria2RpcClient) {
        this.client = client
    }

    fun clear() {
        client = null
    }

    fun notifyActivity() {
        activity = true
    }

    fun consumeActivity(): Boolean {
        val was = activity
        activity = false
        return was
    }

    fun hasActiveTasks(): Boolean = activeTaskCount > 0
}
