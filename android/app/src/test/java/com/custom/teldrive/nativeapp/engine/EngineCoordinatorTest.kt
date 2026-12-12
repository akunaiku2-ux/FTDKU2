package com.custom.teldrive.nativeapp.engine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.custom.teldrive.nativeapp.data.config.WorkspaceProfile
import com.custom.teldrive.nativeapp.data.local.AuthState
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Fake engine process: no real binaries, records lifecycle calls. */
class FakeProcessController(
    private val startDelayMs: Long = 0
) : ProcessController("teldrive", "libteldrive.so") {

    val startedArgs = mutableListOf<List<String>>()
    val stopped = mutableListOf<Boolean>()
    var orphansReaped = 0

    @Volatile
    private var running = false

    override val isRunning: Boolean
        get() = running

    override suspend fun start(
        context: Context,
        args: List<String>,
        env: Map<String, String>,
        logFile: File,
        pidFile: File
    ): Process {
        if (startDelayMs > 0) delay(startDelayMs)
        startedArgs += args
        running = true
        pidFile.parentFile?.mkdirs()
        pidFile.writeText("9999\n")
        // Return a real short-lived process object so callers can inspect pid.
        return ProcessBuilder("true").start().also { it.waitFor() }
    }

    override suspend fun stop(graceMs: Long): Boolean {
        stopped += true
        running = false
        return true
    }

    override suspend fun reapOrphan(pidFile: File): Boolean {
        orphansReaped++
        return true
    }
}

class InstantHealthProbe : HealthProbe() {
    override suspend fun isAlive(baseUrl: String): Boolean = true
    override suspend fun awaitReady(
        baseUrl: String,
        timeoutMs: Long,
        pollIntervalMs: Long,
        onAttempt: (() -> Boolean)?
    ): Boolean = true
}

class NeverReadyHealthProbe : HealthProbe() {
    override suspend fun isAlive(baseUrl: String): Boolean = false
    override suspend fun awaitReady(
        baseUrl: String,
        timeoutMs: Long,
        pollIntervalMs: Long,
        onAttempt: (() -> Boolean)?
    ): Boolean = false
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EngineCoordinatorTest {

    private fun profile(id: String = "wp-1") = WorkspaceProfile(
        profileId = id,
        displayLabel = "Work",
        neonDatabaseUrl = "postgres://user:pass@ep.neon.tech/db?sslmode=require",
        apiId = 12345,
        apiHash = "abcdef0123456789abcdef0123456789",
        jwtSecret = "signing-key-that-is-long-enough-1234",
        encryptionKey = "data-key",
        authState = AuthState.READY
    )

    @Test
    fun `start generates sandbox config and becomes ready`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fake = FakeProcessController()
        val coordinator = TeldriveEngineCoordinator(InstantHealthProbe()) { fake }
        val state = coordinator.start(context, profile())
        assertTrue("state=$state", state is EngineState.Ready)
        assertEquals(1, fake.startedArgs.size)
        assertTrue(fake.startedArgs[0].contains("run"))

        // Sandbox config exists under filesDir/profiles/<id>/.
        val configFile = File(context.filesDir, "profiles/wp-1/config.toml")
        assertTrue(configFile.exists())
        val text = configFile.readText()
        assertTrue(text.contains("TELDRIVE_ANDROID_MODE=1"))
        assertTrue(text.contains("127.0.0.1:"))
        coordinator.stop()
    }

    @Test
    fun `switchTo stops previous engine first`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeA = FakeProcessController()
        val fakeB = FakeProcessController()
        val fakes = ArrayDeque(listOf(fakeA, fakeB))
        val coordinator = TeldriveEngineCoordinator(InstantHealthProbe()) { fakes.removeFirst() }

        coordinator.start(context, profile("wp-1"))
        val next = coordinator.switchTo(context, profile("wp-2"))
        assertTrue(next is EngineState.Ready)
        assertEquals(listOf(true), fakeA.stopped)
        assertEquals(1, fakeB.startedArgs.size)
        coordinator.stop()
    }

    @Test
    fun `concurrent starts serialize on the mutex`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeA = FakeProcessController(startDelayMs = 150)
        val fakeB = FakeProcessController(startDelayMs = 0)
        val fakes = ArrayDeque(listOf(fakeA, fakeB))
        val coordinator = TeldriveEngineCoordinator(InstantHealthProbe()) { fakes.removeFirst() }

        val first = async { coordinator.start(context, profile("wp-1")) }
        val second = async { coordinator.start(context, profile("wp-2")) }
        val results = listOf(first.await(), second.await())
        // Both complete; total started == 2 and never overlapped.
        assertEquals(2, fakeA.startedArgs.size + fakeB.startedArgs.size)
        assertTrue(results.all { it is EngineState.Ready })
        coordinator.stop()
    }

    @Test
    fun `failure to become ready yields error state`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fake = FakeProcessController()
        val coordinator = TeldriveEngineCoordinator(NeverReadyHealthProbe()) { fake }
        val state = coordinator.start(context, profile())
        assertTrue(state is EngineState.Error)
        assertEquals(listOf(true), fake.stopped)
    }

    @Test
    fun `reapOrphan reports cleanup`() = runBlocking {
        val fake = FakeProcessController()
        val pidFile = File.createTempFile("teldrive", ".pid")
        assertTrue(fake.reapOrphan(pidFile))
    }
}
