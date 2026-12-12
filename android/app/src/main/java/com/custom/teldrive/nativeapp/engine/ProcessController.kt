package com.custom.teldrive.nativeapp.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Owns the lifecycle of one native engine binary (`libteldrive.so` or
 * `libaria2c.so`) extracted from jniLibs and exec()d from nativeLibraryDir.
 *
 * Stop protocol (mirror of internal/androidmode/pidfile.go): SIGTERM via
 * [Process.destroy], bounded wait, [Process.destroyForcibly] fallback, then
 * PID-file/orphan cleanup.
 */
open class ProcessController(
    private val processName: String,
    private val engineLibrary: String
) {
    private var process: Process? = null
    private var pidFile: File? = null

    open val isRunning: Boolean
        get() = process?.isAlive == true

    val pid: Int
        get() = runCatching { process?.let { pidOf(it) } ?: 0 }.getOrDefault(0)

    /**
     * Starts the engine binary with args, redirecting stdout/stderr to
     * `logFile` inside the profile sandbox. The binary path is resolved from
     * the APK's extracted native libs (`nativeLibraryDir`).
     */
    open suspend fun start(
        context: Context,
        args: List<String>,
        env: Map<String, String>,
        logFile: File,
        pidFile: File
    ): Process = withContext(Dispatchers.IO) {
        stop() // never leak a previous instance
        val binary = resolveBinary(context)
        logFile.parentFile?.mkdirs()
        pidFile.parentFile?.mkdirs()
        val command = mutableListOf(binary.absolutePath) + args
        val builder = ProcessBuilder(command)
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
        val environment = builder.environment()
        env.forEach { (key, value) -> environment[key] = value }
        environment["TMPDIR"] = context.cacheDir.absolutePath
        val started = builder.start()
        process = started
        pidFile.writeText("${pidOf(started)}\n")
        this@ProcessController.pidFile = pidFile
        started
    }

    /**
     * SIGTERM → wait up to [graceMs] → SIGKILL. Returns true when the process
     * is confirmed gone.
     */
    open suspend fun stop(graceMs: Long = 8_000): Boolean = withContext(Dispatchers.IO) {
        val current = process ?: return@withContext true
        process = null
        current.destroy()
        val deadline = System.currentTimeMillis() + graceMs
        while (System.currentTimeMillis() < deadline && current.isAlive) {
            delay(100)
        }
        if (current.isAlive) {
            current.destroyForcibly()
            val killDeadline = System.currentTimeMillis() + 2_000
            while (System.currentTimeMillis() < killDeadline && current.isAlive) {
                delay(50)
            }
        }
        pidFile?.let { runCatching { it.delete() } }
        pidFile = null
        !current.isAlive
    }

    /**
     * Startup orphan guard: if a stale PID file exists for this engine and the
     * recorded process still carries our binary path, kill it before starting.
     * Returns true when an orphan was cleaned.
     */
    open suspend fun reapOrphan(pidFile: File): Boolean = withContext(Dispatchers.IO) {
        if (!pidFile.exists()) return@withContext false
        val pid = runCatching { pidFile.readText().trim().toInt() }.getOrDefault(0)
        if (pid <= 0) {
            pidFile.delete()
            return@withContext false
        }
        val commandLine = runCatching {
            File("/proc/$pid/cmdline").readText().replace('\u0000', ' ')
        }.getOrDefault("")
        if (!commandLine.contains(engineLibrary) && !commandLine.contains(processName)) {
            pidFile.delete()
            return@withContext false
        }
        val killed = runCatching {
            android.os.Process.sendSignal(pid, android.system.OsConstants.SIGTERM)
            true
        }.getOrDefault(false)
        if (killed) {
            val deadline = System.currentTimeMillis() + 3_000
            while (System.currentTimeMillis() < deadline && File("/proc/$pid").exists()) {
                delay(100)
            }
            if (File("/proc/$pid").exists()) {
                runCatching { android.os.Process.sendSignal(pid, android.os.Process.SIGNAL_KILL) }
            }
        }
        pidFile.delete()
        true
    }

    private fun resolveBinary(context: Context): File {
        val fromNativeDir = File(context.applicationInfo.nativeLibraryDir, engineLibrary)
        if (fromNativeDir.exists()) return fromNativeDir
        // Robolectric / test environments have no extracted jniLibs.
        val fromFiles = File(context.filesDir, "bin/$engineLibrary")
        if (fromFiles.exists()) return fromFiles
        throw IllegalStateException("$engineLibrary not found in nativeLibraryDir")
    }

    private fun pidOf(process: Process): Int =
        runCatching {
            val field = process.javaClass.getDeclaredField("pid")
            field.isAccessible = true
            field.getInt(process)
        }.getOrDefault(0)
}
