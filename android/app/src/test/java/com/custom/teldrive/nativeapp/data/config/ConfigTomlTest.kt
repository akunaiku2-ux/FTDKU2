package com.custom.teldrive.nativeapp.data.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigTomlTest {

    private fun input() = ConfigToml.Input(
        profileId = "profile-1",
        filesDir = "/data/user/0/app/files",
        cacheDir = "/data/user/0/app/cache",
        port = 18080,
        databaseUrl = "postgres://user:pass@ep-abc.neon.tech/teldrive?sslmode=require",
        appId = 123456,
        appHash = "0123456789abcdef0123456789abcdef",
        signingKey = "signing-key-that-is-long-enough-1234",
        dataKey = "data-key"
    )

    @Test
    fun `render emits sandbox paths and loopback bind`() {
        val text = ConfigToml.render(input())
        assertTrue(text.contains("address = \"127.0.0.1:18080\""))
        assertTrue(text.contains("local-root = \"/data/user/0/app/files/profiles/profile-1/local-telegram\""))
        assertTrue(text.contains("log-file = \"/data/user/0/app/files/profiles/profile-1/teldrive.log\""))
        assertTrue(text.contains("directory = \"/data/user/0/app/cache/profiles/profile-1/varc\""))
        assertFalse(text.contains("/tmp"))
        assertFalse(text.contains("/etc"))
    }

    @Test
    fun `render lan sharing flips bind address`() {
        val text = ConfigToml.render(input().copy(lanSharing = true))
        assertTrue(text.contains("address = \"0.0.0.0:18080\""))
    }

    @Test
    fun `render rejects invalid input`() {
        val cases = listOf(
            input().copy(port = 80),
            input().copy(port = 0),
            input().copy(appId = 0),
            input().copy(signingKey = "short"),
            input().copy(dataKey = " "),
            input().copy(profileId = "../evil"),
            input().copy(filesDir = "relative")
        )
        for (bad in cases) {
            try {
                ConfigToml.render(bad)
                throw AssertionError("expected rejection for $bad")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test
    fun `render defaults for tuning knobs`() {
        val text = ConfigToml.render(input().copy(uploadThreads = 0, downloadReadParallel = 0, logLevel = ""))
        assertTrue(text.contains("upload-threads = 8"))
        assertTrue(text.contains("download-read-parallel = 4"))
        assertTrue(text.contains("log-level = \"info\""))
    }

    @Test
    fun `parseValues round-trips rendered keys`() {
        val values = ConfigToml.parseValues(ConfigToml.render(input()))
        assertEquals("127.0.0.1:18080", values["http.address"])
        assertEquals("123456", values["app-id"])
        assertEquals("teldrive", values["schema"])
        assertEquals("data-key", values["security.data-key"])
    }

    @Test
    fun `imported config parses pasted toml`() {
        val imported = ImportedConfig.parse(ConfigToml.render(input()), "Work laptop")
        assertEquals("Work laptop", imported.label)
        assertEquals(123456, imported.appId)
        assertEquals("0123456789abcdef0123456789abcdef", imported.appHash)
        assertTrue(imported.databaseUrl.contains("neon.tech"))
        assertTrue(imported.signingKey.length >= 32)
    }

    @Test
    fun `imported config rejects incomplete toml`() {
        try {
            ImportedConfig.parse("[http]\naddress = \"127.0.0.1:1\"", "x")
            throw AssertionError("expected missing-key failure")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun `profile dirs reject traversal`() {
        assertTrue(ConfigToml.profileFilesDir("/data/files", "abc").endsWith("/profiles/abc"))
        for (bad in listOf("", "a/b", "..", "x\\y")) {
            try {
                ConfigToml.profileFilesDir("/data/files", bad)
                throw AssertionError("expected rejection for '$bad'")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
    }
}
