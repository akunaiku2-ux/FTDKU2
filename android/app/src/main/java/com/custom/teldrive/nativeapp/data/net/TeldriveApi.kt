package com.custom.teldrive.nativeapp.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Raised for any non-2xx or unparseable engine/API response. */
class TeldriveApiException(
    val httpStatus: Int,
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

@Serializable
data class TelegramQRPollRequest(val flowId: String)

/**
 * Thin typed client for the teldrive v2 HTTP API (openapi/teldrive.openapi.yaml)
 * plus the Android-only extension endpoints. Every call hops to
 * Dispatchers.IO — safe to call from ViewModels.
 */
class TeldriveApi(
    private val baseUrl: String,
    private val tokenProvider: suspend () -> String?,
    private val http: OkHttpClient = defaultClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    private val base: HttpUrl = (baseUrl.trimEnd('/') + "/").toHttpUrlOrNull()
        ?: throw IllegalArgumentException("invalid engine base URL: $baseUrl")

    /** Result of an auth step: either tokens, or "password required" continuation. */
    class AuthStep private constructor(
        val tokens: TokenPair?,
        val passwordRequired: Boolean,
        val flow: TelegramLoginStartResponse?
    ) {
        companion object {
            fun tokens(pair: TokenPair) = AuthStep(pair, false, null)
            fun password(flow: TelegramLoginStartResponse) = AuthStep(null, true, flow)
        }
    }

    // ---- Auth ----

    suspend fun loginStart(phoneNumber: String): TelegramLoginStartResponse =
        ioPost(
            "api/v1/auth/telegram/start", encode(TelegramLoginStartRequest(phoneNumber)),
            TelegramLoginStartResponse.serializer(), auth = false
        )

    suspend fun verifyCode(flowId: String, code: String): AuthStep =
        ioAuthStep("api/v1/auth/telegram/verify-code", encode(TelegramCodeVerifyRequest(flowId, code)))

    suspend fun verifyPassword(flowId: String, password: String): TokenPair =
        ioPost(
            "api/v1/auth/telegram/verify-password", encode(TelegramPasswordVerifyRequest(flowId, password)),
            TokenPair.serializer(), auth = false
        )

    suspend fun qrStart(): TelegramQRLoginResponse =
        ioPost(
            "api/v1/auth/telegram/qr/start", "{}",
            TelegramQRLoginResponse.serializer(), auth = false
        )

    suspend fun qrPoll(flowId: String): AuthStep =
        ioAuthStep("api/v1/auth/telegram/qr/poll", encode(TelegramQRPollRequest(flowId)))

    suspend fun refresh(refreshToken: String): TokenPair =
        ioPost("api/v1/auth/refresh", encode(RefreshTokenRequest(refreshToken)), TokenPair.serializer(), auth = false)

    suspend fun me(): MeResponse = ioGet("api/v1/me", MeResponse.serializer())

    // ---- Files ----

    suspend fun listFiles(
        parentId: String? = null,
        path: String? = null,
        search: String? = null,
        kind: String? = null,
        category: String? = null,
        sort: String? = null,
        order: String? = null,
        cursor: String? = null,
        limit: Int = 100
    ): FileListResponse {
        val builder = base.newBuilder().addPathSegments("api/v1/files")
        parentId?.let { builder.addQueryParameter("parentId", it) }
        path?.let { builder.addQueryParameter("path", it) }
        search?.takeIf { it.isNotBlank() }?.let { builder.addQueryParameter("search", it) }
        kind?.let { builder.addQueryParameter("kind", it) }
        category?.let { builder.addQueryParameter("category", it) }
        sort?.let { builder.addQueryParameter("sort", it) }
        order?.let { builder.addQueryParameter("order", it) }
        cursor?.let { builder.addQueryParameter("cursor", it) }
        builder.addQueryParameter("limit", limit.toString())
        return ioGet(builder.build(), FileListResponse.serializer())
    }

    suspend fun createFolder(name: String, parentId: String?): FileEntry =
        ioPost("api/v1/folders", encode(CreateFolderRequest(name, parentId)), FileEntry.serializer())

    suspend fun rename(fileId: String, name: String) {
        ioPatch("api/v1/files/$fileId", encode(RenameRequest(name)))
    }

    suspend fun move(fileId: String, parentId: String?) {
        ioPostNoBody("api/v1/files/$fileId/move", encode(MoveRequest(parentId)))
    }

    suspend fun trash(fileId: String) {
        ioPostNoBody("api/v1/files/bulk/trash", encode(BulkIdsRequest(listOf(fileId))))
    }

    suspend fun driveStatistics(): DriveStatisticsResponse =
        ioGet("api/v1/files/statistics/drive", DriveStatisticsResponse.serializer())

    suspend fun categoryStatistics(): CategoryStatsResponse =
        ioGet("api/v1/files/statistics/categories", CategoryStatsResponse.serializer())

    /** Streaming/download URL for Media3/pdf/image viewers. */
    fun contentUrl(fileId: String, fileName: String? = null): String {
        val builder = base.newBuilder()
            .addPathSegment("api")
            .addPathSegment("v1")
            .addPathSegment("files")
            .addPathSegment(fileId)
            .addPathSegment("content")
        fileName?.takeIf { it.isNotBlank() }?.let { builder.addPathSegment(it) }
        return builder.build().toString()
    }

    /** `Authorization` header the player needs; Media3 bypasses this client. */
    fun bearerHeader(): String? = currentToken()?.let { "Bearer $it" }

    /**
     * Streams the entry's bytes to [dest] and returns it. Used by the image,
     * PDF and zip viewers, which need a local file rather than an HTTP stream.
     */
    suspend fun downloadContent(entry: FileEntry, dest: File): File = withContext(Dispatchers.IO) {
        val request = authorized(Request.Builder().url(contentUrl(entry.id, entry.name))).build()
        execute(request).use { response ->
            if (!response.isSuccessful) throw httpError(response)
            val body = response.body ?: throw TeldriveApiException(response.code, "empty content body")
            dest.outputStream().use { out -> body.byteStream().copyTo(out) }
        }
        dest
    }

    /** Reads a text entry (bounded by [maxBytes]) for the text viewer. */
    suspend fun textContent(entry: FileEntry, maxBytes: Int = 2 * 1024 * 1024): String =
        withContext(Dispatchers.IO) {
            val request = authorized(Request.Builder().url(contentUrl(entry.id, entry.name))).build()
            execute(request).use { response ->
                if (!response.isSuccessful) throw httpError(response)
                val body = response.body ?: throw TeldriveApiException(response.code, "empty content body")
                body.byteStream().use { input ->
                    val buffer = ByteArray(maxBytes)
                    var read = 0
                    while (read < maxBytes) {
                        val n = input.read(buffer, read, maxBytes - read)
                        if (n <= 0) break
                        read += n
                    }
                    String(buffer, 0, read, Charsets.UTF_8)
                }
            }
        }

    // ---- Shares ----

    suspend fun createShare(fileId: String, expiresAt: String?, password: String?): ShareLink =
        ioPost(
            "api/v1/files/$fileId/shares", encode(CreateShareRequest(expiresAt, password)),
            ShareLink.serializer()
        )

    // ---- Bots ----

    suspend fun listBots(): BotListResponse = ioGet("api/v1/bots", BotListResponse.serializer())

    suspend fun createBots(tokens: List<String>): BotListResponse =
        ioPost("api/v1/bots", encode(CreateBotsRequest(tokens)), BotListResponse.serializer())

    /** Android-only engine endpoint (internal/app/android_routes.go). */
    suspend fun verifyBot(token: String, channels: List<Long>): BotVerifyResult =
        ioPost("api/users/bots/verify", encode(BotVerifyRequest(token, channels)), BotVerifyResult.serializer())

    // ---- Transport ----

    private suspend fun <T> ioPost(path: String, bodyJson: String, serializer: KSerializer<T>, auth: Boolean = true): T =
        withContext(Dispatchers.IO) {
            execute(buildPost(path, bodyJson, auth)).use { response ->
                if (!response.isSuccessful) throw httpError(response)
                decode(response, path, serializer)
            }
        }

    private suspend fun ioPostNoBody(path: String, bodyJson: String) {
        withContext(Dispatchers.IO) {
            execute(buildPost(path, bodyJson, auth = true)).use { response ->
                if (!response.isSuccessful) throw httpError(response)
                response.body?.string()
            }
        }
    }

    private suspend fun ioAuthStep(path: String, bodyJson: String): AuthStep =
        withContext(Dispatchers.IO) {
            execute(buildPost(path, bodyJson, auth = false)).use { response ->
                val text = try {
                    response.body?.string() ?: ""
                } catch (_: Exception) {
                    ""
                }
                when {
                    response.code == 200 || response.code == 201 || response.code == 202 -> {
                        val pair = runCatching { json.decodeFromString(TokenPair.serializer(), text) }.getOrNull()
                        if (pair != null && pair.accessToken.isNotEmpty()) {
                            AuthStep.tokens(pair)
                        } else {
                            val flow = runCatching {
                                json.decodeFromString(TelegramLoginStartResponse.serializer(), text)
                            }.getOrElse {
                                throw TeldriveApiException(response.code, "unparseable auth step from $path")
                            }
                            AuthStep.password(flow)
                        }
                    }
                    else -> throw httpError(response, text)
                }
            }
        }

    private suspend fun <T> ioGet(path: String, serializer: KSerializer<T>): T =
        withContext(Dispatchers.IO) {
            execute(buildGet(resolve(path))).use { response ->
                if (!response.isSuccessful) throw httpError(response)
                decode(response, path, serializer)
            }
        }

    private suspend fun <T> ioGet(url: HttpUrl, serializer: KSerializer<T>): T =
        withContext(Dispatchers.IO) {
            execute(buildGet(url)).use { response ->
                if (!response.isSuccessful) throw httpError(response)
                decode(response, url.encodedPath, serializer)
            }
        }

    private suspend fun ioPatch(path: String, bodyJson: String) {
        withContext(Dispatchers.IO) {
            val request = authorized(Request.Builder().url(resolve(path)))
                .patch(bodyJson.toRequestBody(JSON_MEDIA))
                .build()
            execute(request).use { response ->
                if (!response.isSuccessful) throw httpError(response)
                response.body?.string()
            }
        }
    }

    private inline fun <reified T> encode(value: T): String = json.encodeToString(value)

    private fun <T> decode(response: Response, path: String, serializer: KSerializer<T>): T {
        val text = response.body?.string() ?: ""
        return try {
            json.decodeFromString(serializer, text)
        } catch (e: SerializationException) {
            throw TeldriveApiException(response.code, "unparseable response from $path", e)
        }
    }

    private fun buildPost(path: String, bodyJson: String, auth: Boolean): Request {
        return authorized(Request.Builder().url(resolve(path)), auth)
            .post(bodyJson.toRequestBody(JSON_MEDIA))
            .header("Content-Type", "application/json")
            .build()
    }

    private fun execute(request: Request): Response = http.newCall(request).execute()

    private fun buildGet(url: HttpUrl): Request =
        authorized(Request.Builder().url(url)).header("Accept", "application/json").build()

    private fun authorized(builder: Request.Builder, auth: Boolean = true): Request.Builder {
        if (!auth) return builder
        val token = currentToken() ?: return builder
        return builder.header("Authorization", "Bearer $token")
    }

    private fun currentToken(): String? =
        kotlinx.coroutines.runBlocking { tokenProvider() }

    private fun resolve(path: String): HttpUrl =
        base.newBuilder().addPathSegments(path.trim('/')).build()

    private fun httpError(response: Response, bodyOverride: String? = null): TeldriveApiException {
        val body = bodyOverride ?: runCatching { response.body?.string() ?: "" }.getOrDefault("")
        val message = runCatching {
            json.decodeFromString(ErrorEnvelope.serializer(), body).error.message
        }.getOrDefault("").ifBlank { body.take(200) }
        return TeldriveApiException(
            response.code,
            "HTTP ${response.code} ${response.request.url.encodedPath}: $message"
        )
    }

    companion object {
        private val JSON_MEDIA = "application/json".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.MINUTES)
            .writeTimeout(5, TimeUnit.MINUTES)
            .build()
    }
}
