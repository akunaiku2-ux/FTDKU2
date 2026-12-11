package com.custom.teldrive.nativeapp

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.custom.teldrive.nativeapp.data.local.TeldriveDb
import com.custom.teldrive.nativeapp.data.repo.WorkspaceRepository
import com.custom.teldrive.nativeapp.engine.TeldriveEngineCoordinator
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Layer 3 — app startup: the Koin graph resolves, Room boots with schema
 * integrity, FileProvider authority matches the applicationId, and the
 * workspace repository auto-save path works end to end.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TeldriveApp::class)
class AppStartupTest {

    @Before
    fun setUp() {
        runCatching { stopKoin() }
    }

    @After
    fun tearDown() {
        runCatching { stopKoin() }
    }

    @Test
    fun `koin graph resolves core singletons`() {
        val app = ApplicationProvider.getApplicationContext<TeldriveApp>()
        startKoin {
            androidContext(app)
            modules(module {
                single<TeldriveDb> {
                    androidx.room.Room.inMemoryDatabaseBuilder(app, TeldriveDb::class.java)
                        .allowMainThreadQueries()
                        .build()
                }
                single { get<TeldriveDb>().workspaceProfileDao() }
                single<com.custom.teldrive.nativeapp.crypto.SecretBox> { FakeSecretsVault() }
                single { WorkspaceRepository(get(), get()) }
                single { TeldriveEngineCoordinator() }
            })
        }
        val db = org.koin.core.context.GlobalContext.get().get<TeldriveDb>()
        assertNotNull(db.workspaceProfileDao())
        val engine = org.koin.core.context.GlobalContext.get().get<TeldriveEngineCoordinator>()
        assertNotNull(engine)
    }

    @Test
    fun `file provider authority matches applicationId`() {
        val context = ApplicationProvider.getApplicationContext<TeldriveApp>()
        val providers = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PROVIDERS)
            .providers
            ?.toList()
            .orEmpty()
        val authority = providers.firstOrNull {
            it.name.endsWith("FileProvider")
        }?.authority
        assertEquals("${context.packageName}.fileprovider", authority)
    }

    @Test
    fun `room schema creates all tables`() {
        val context = ApplicationProvider.getApplicationContext<TeldriveApp>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, TeldriveDb::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val cursor = db.query(
                "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name",
                null
            )
            val tables = buildList {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
            for (table in listOf("aria2_tasks", "backup_rules", "bots", "workspace_profiles")) {
                assertTrue("missing table $table in $tables", tables.contains(table))
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `workspace auto-save transitions auth state`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<TeldriveApp>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, TeldriveDb::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = WorkspaceRepository(
                db.workspaceProfileDao(),
                FakeSecretsVault()
            )
            val profile = com.custom.teldrive.nativeapp.data.config.WorkspaceProfile(
                profileId = "wp-test",
                displayLabel = "Neon main",
                neonDatabaseUrl = "postgres://user:pass@ep.neon.tech/db",
                apiId = 424242,
                apiHash = "abcdef0123456789abcdef0123456789",
                jwtSecret = "signing-key-that-is-long-enough-1234",
                encryptionKey = "data-key",
                authState = com.custom.teldrive.nativeapp.data.local.AuthState.DRAFT_CONFIG
            )
            // Auto-save BEFORE auth attempt:
            repository.save(profile)
            repository.markAuthPending("wp-test")
            var loaded = repository.get("wp-test")
            assertEquals(
                com.custom.teldrive.nativeapp.data.local.AuthState.PENDING_TELEGRAM_AUTH,
                loaded?.authState
            )
            // Secrets round-trip through the Keystore-sealed vault:
            assertEquals("abcdef0123456789abcdef0123456789", loaded?.apiHash)

            repository.markReady("wp-test", telegramUserId = 777, telegramUsername = "tester")
            loaded = repository.get("wp-test")
            assertEquals(com.custom.teldrive.nativeapp.data.local.AuthState.READY, loaded?.authState)
            assertEquals(777L, loaded?.telegramUserId)
        } finally {
            db.close()
        }
    }

}

/**
 * Robolectric cannot emulate the hardware-backed AndroidKeyStore, so the vault
 * is replaced with a reversible in-memory stand-in. Real sealing is covered by
 * KeystoreManager's own device behaviour, not by unit tests.
 */
private class FakeSecretsVault : com.custom.teldrive.nativeapp.crypto.SecretBox {
    private val prefix = "test-sealed:"

    override fun sealSecret(value: String): String = prefix + value

    override fun openSecret(sealed: String): String = sealed.removePrefix(prefix)

    override fun sealUrl(value: String): String = prefix + value

    override fun openUrl(sealed: String): String = sealed.removePrefix(prefix)

    override fun openSecretOrEmpty(sealed: String): String =
        if (sealed.isEmpty()) "" else sealed.removePrefix(prefix)
}
