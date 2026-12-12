package com.custom.teldrive.nativeapp.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Polls the engine's /health readiness endpoint until it answers or times out. */
open class HealthProbe(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()
) {

    /** Returns true when `GET {baseUrl}/health/live` answers 200. */
    open suspend fun isAlive(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url("$baseUrl/health/live").get().build())
                .execute().use { it.isSuccessful }
        } catch (_: IOException) {
            false
        }
    }

    /**
     * Awaits readiness by polling /health/live every [pollIntervalMs] until the
     * timeout. [onAttempt] lets callers cancel startup when the process died.
     */
    open suspend fun awaitReady(
        baseUrl: String,
        timeoutMs: Long = 30_000,
        pollIntervalMs: Long = 300,
        onAttempt: (() -> Boolean)? = null
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (onAttempt?.invoke() == false) return false
            if (isAlive(baseUrl)) return true
            delay(pollIntervalMs)
        }
        return isAlive(baseUrl)
    }
}
