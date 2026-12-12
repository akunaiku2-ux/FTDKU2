package com.custom.teldrive.nativeapp.engine

import android.content.Context
import com.custom.teldrive.nativeapp.data.config.ConfigToml
import com.custom.teldrive.nativeapp.data.config.WorkspaceProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Mutex-guarded lifecycle owner of the embedded `libteldrive.so` engine.
 *
 * Switching accounts (the social-media-style switcher) is serialized:
 *   1. cancel active stream/UI collectors (engine state flips → collectors stop),
 *   2. SIGTERM the engine (await ≤ 8s, SIGKILL fallback),
 *   3. reap PID files / orphans,
 *   4. allocate a free loopback port,
 *   5. regenerate config.toml inside the profile sandbox,
 *   6. spawn libteldrive.so with TELDRIVE_ANDROID_MODE=1,
 *   7. await /health readiness,
 *   8. publish EngineState.Ready.
 *
 * Every public entry point holds the same [Mutex], so concurrent switch
 * requests serialize instead of racing (EngineCoordinatorTest).
 */
class TeldriveEngineCoordinator(
    private val healthProbe: HealthProbe = HealthProbe(),
    private val processFactory: (Context) -> ProcessController = {
        ProcessController("teldrive", ENGINE_LIBRARY)
    }
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<EngineState>(EngineState.Stopped)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private var controller: ProcessController? = null

    /** Starts (or switches to) the engine for [profile]. Serialized. */
    suspend fun start(context: Context, profile: WorkspaceProfile): EngineState =
        mutex.withLock { startLocked(context, profile) }

    /** Graceful stop (SIGTERM → SIGKILL). Serialized with [start]. */
    suspend fun stop(): Unit = mutex.withLock {
        val process = controller
        controller = null
        _state.value = EngineState.Stopped
        process?.stop()
    }

    /**
     * Full account switch: stop current engine (if any) and start [profile].
     * One mutex-guarded call so the UI switcher can never interleave a stop
     * with someone else's start.
     */
    suspend fun switchTo(context: Context, profile: WorkspaceProfile): EngineState =
        mutex.withLock {
            val previous = controller
            controller = null
            previous?.stop()
            startLocked(context, profile)
        }

    private suspend fun startLocked(context: Context, profile: WorkspaceProfile): EngineState {
        _state.value = EngineState.Starting(profile.profileId)
        val process = processFactory(context)
        controller = process
        return try {
            val sandboxFiles = ConfigToml.profileFilesDir(context.filesDir.absolutePath, profile.profileId)
            val sandboxCache = ConfigToml.profileCacheDir(context.cacheDir.absolutePath, profile.profileId)
            File(sandboxFiles).mkdirs()
            File(sandboxCache).mkdirs()

            // Orphan guard: a crashed engine from a previous session.
            val pidFile = File(sandboxFiles, "teldrive.pid")
            process.reapOrphan(pidFile)

            val port = PortAllocator.allocateFreePort(
                if (profile.enginePort > 0) profile.enginePort else PortAllocator.PREFERRED_START
            )
            val configFile = File(sandboxFiles, "config.toml")
            configFile.writeText(
                ConfigToml.render(
                    ConfigToml.Input(
                        profileId = profile.profileId,
                        filesDir = context.filesDir.absolutePath,
                        cacheDir = context.cacheDir.absolutePath,
                        port = port,
                        databaseUrl = profile.neonDatabaseUrl,
                        appId = profile.apiId,
                        appHash = profile.apiHash,
                        signingKey = profile.jwtSecret,
                        dataKey = profile.encryptionKey,
                        lanSharing = profile.lanSharing,
                        uploadThreads = profile.uploadThreads,
                        downloadReadParallel = profile.downloadReadParallel
                    )
                )
            )

            val logFile = File(sandboxFiles, "engine.log")
            process.start(
                context = context,
                args = listOf("run", "--config", configFile.absolutePath),
                env = mapOf(
                    "TELDRIVE_ANDROID_MODE" to "1",
                    "TELDRIVE_PID_FILE" to pidFile.absolutePath
                ),
                logFile = logFile,
                pidFile = pidFile
            )

            val baseUrl = "http://127.0.0.1:$port"
            val ready = healthProbe.awaitReady(baseUrl, timeoutMs = START_TIMEOUT_MS) {
                process.isRunning
            }
            val next: EngineState = if (ready) {
                EngineState.Ready(
                    profileId = profile.profileId,
                    port = port,
                    baseUrl = baseUrl,
                    pid = process.pid
                )
            } else {
                process.stop()
                EngineState.Error(
                    profile.profileId,
                    "engine did not become ready within ${START_TIMEOUT_MS / 1000}s"
                )
            }
            _state.value = next
            next
        } catch (e: Exception) {
            runCatching { process.stop() }
            val error = EngineState.Error(profile.profileId, e.message ?: "engine start failed")
            _state.value = error
            error
        }
    }

    companion object {
        const val ENGINE_LIBRARY = "libteldrive.so"
        const val START_TIMEOUT_MS = 45_000L
    }
}
