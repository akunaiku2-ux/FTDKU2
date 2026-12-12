package com.custom.teldrive.nativeapp.data.aria2

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class Aria2File(
    val index: String = "1",
    val path: String = "",
    val length: String = "0",
    val selected: String = "true",
    val uris: List<Aria2Uri> = emptyList()
)

@Serializable
data class Aria2Uri(val uri: String = "", val status: String = "")

@Serializable
data class Aria2Status(
    val gid: String = "",
    val status: String = "",
    val totalLength: String = "0",
    val completedLength: String = "0",
    val downloadSpeed: String = "0",
    val uploadSpeed: String = "0",
    val connections: String = "0",
    val numSeeders: String = "0",
    val files: List<Aria2File> = emptyList(),
    val errorMessage: String = "",
    val followedBy: List<String> = emptyList(),
    val following: String = "",
    val belongsTo: String = ""
)

@Serializable
data class Aria2Version(val version: String = "", val enabledFeatures: List<String> = emptyList())

/**
 * JSON-RPC 2.0 client for the embedded aria2 engine (`libaria2c.so`), which
 * binds to 127.0.0.1 with a random `--rpc-secret` per launch. Methods follow
 * aria2's RPC spec; call batching keeps the metadata flow fast.
 */
class Aria2RpcClient(
    private val endpoint: String,
    private val secret: String,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    suspend fun version(): Aria2Version = call("aria2.getVersion", buildJsonArray { })

    suspend fun addUri(
        uris: List<String>,
        options: Map<String, String> = emptyMap(),
        position: Int? = null
    ): String {
        val params = buildJsonArray {
            add(JsonArray(uris.map { JsonPrimitive(it) }))
            add(buildJsonObject { options.forEach { (k, v) -> put(k, v) } })
            position?.let { add(JsonPrimitive(it)) }
        }
        return call("aria2.addUri", params)
    }

    /** Magnet/torrent metadata-only fetch for the file-tree picker. */
    suspend fun addMetadata(uri: String, dir: String): String =
        addUri(
            listOf(uri),
            mapOf(
                "dir" to dir,
                "bt-metadata-only" to "true",
                "bt-save-metadata" to "true",
                "follow-torrent" to "false"
            )
        )

    suspend fun tellStatus(gid: String): Aria2Status =
        call("aria2.tellStatus", buildJsonArray { add(JsonPrimitive(gid)) })

    suspend fun getFiles(gid: String): List<Aria2File> =
        call("aria2.getFiles", buildJsonArray { add(JsonPrimitive(gid)) })

    suspend fun changeOption(gid: String, options: Map<String, String>) {
        val params = buildJsonArray {
            add(JsonPrimitive(gid))
            add(buildJsonObject { options.forEach { (k, v) -> put(k, v) } })
        }
        call<JsonElement>("aria2.changeOption", params)
    }

    suspend fun pause(gid: String): String =
        call("aria2.pause", buildJsonArray { add(JsonPrimitive(gid)) })

    suspend fun unpause(gid: String): String =
        call("aria2.unpause", buildJsonArray { add(JsonPrimitive(gid)) })

    suspend fun remove(gid: String): String =
        call("aria2.remove", buildJsonArray { add(JsonPrimitive(gid)) })

    suspend fun forceShutdown() {
        call<JsonElement>("aria2.forceShutdown", buildJsonArray { })
    }

    suspend fun purgeDownloadResult() {
        call<JsonElement>("aria2.purgeDownloadResult", buildJsonArray { })
    }

    suspend fun <T> call(method: String, params: JsonArray): T =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", "teldrive-" + System.nanoTime())
                put("method", method)
                put("params", buildJsonArray {
                    if (secret.isNotEmpty()) add(JsonPrimitive("token:$secret"))
                    params.forEach { add(it) }
                })
            }.toString()
            val request = Request.Builder()
                .url(endpoint)
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("aria2 RPC $method -> HTTP ${response.code}")
                }
                val text = response.body?.string() ?: ""
                val root = json.parseToJsonElement(text) as? JsonObject
                    ?: throw IOException("aria2 RPC $method returned non-object")
                root["error"]?.let { error ->
                    val message = (error as? JsonObject)?.get("message")?.jsonPrimitive?.content ?: "rpc error"
                    throw IOException("aria2 RPC $method failed: $message")
                }
                @Suppress("UNCHECKED_CAST")
                decodeResult(root["result"], method) as T
            }
        }

    private fun decodeResult(element: JsonElement?, method: String): Any = when {
        element == null -> Unit
        method == "aria2.getVersion" ->
            json.decodeFromJsonElement(Aria2Version.serializer(), element)
        method == "aria2.tellStatus" ->
            json.decodeFromJsonElement(Aria2Status.serializer(), element)
        method == "aria2.getFiles" ->
            json.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(Aria2File.serializer()), element)
        element is JsonPrimitive && element.isString -> element.content
        else -> element
    }

    companion object {
        private val JSON_MEDIA = "application/json".toMediaType()
    }
}
