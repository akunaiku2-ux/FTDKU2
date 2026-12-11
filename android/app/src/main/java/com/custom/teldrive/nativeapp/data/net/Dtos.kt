package com.custom.teldrive.nativeapp.data.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ---- Auth (mirrors openapi/teldrive.openapi.yaml) ----

@Serializable
data class TelegramLoginStartRequest(val phoneNumber: String)

@Serializable
data class TelegramLoginStartResponse(
    val flowId: String,
    val expiresAt: String = "",
    val passwordRequired: Boolean = false
)

@Serializable
data class TelegramCodeVerifyRequest(val flowId: String, val code: String)

@Serializable
data class TelegramPasswordVerifyRequest(val flowId: String, val password: String)

@Serializable
data class RefreshTokenRequest(val refreshToken: String)

@Serializable
data class TokenPair(
    val accessToken: String = "",
    val refreshToken: String = "",
    val tokenType: String = "Bearer",
    val expiresIn: Int = 0
)

@Serializable
data class TelegramQRLoginResponse(
    val flowId: String,
    val expiresAt: String = "",
    val state: String = "",
    val qrUrl: String = "",
    val qrExpiresAt: String = ""
)

@Serializable
data class ErrorDetail(
    val message: String = "",
    val code: String = "",
    val details: List<String> = emptyList()
)

@Serializable
data class ErrorEnvelope(val error: ErrorDetail = ErrorDetail())

// ---- Identity ----

@Serializable
data class MeResponse(
    val id: Long = 0L,
    val username: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val photoUrl: String = ""
)

// ---- Files (cursor pagination, Paging 3 friendly) ----

@Serializable
data class FileEntry(
    val id: String,
    val parentId: String? = null,
    val name: String,
    val kind: String = "file",
    val mimeType: String = "",
    val size: Long = 0L,
    val encryption: Boolean = false,
    val status: String = "active",
    val modTime: String = "",
    val generation: Long = 0L,
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    val isDirectory: Boolean get() = kind == "folder" || kind == "dir"
}

@Serializable
data class FileListResponse(
    val items: List<FileEntry> = emptyList(),
    val nextCursor: String? = null
)

@Serializable
data class DriveStatisticsResponse(
    val totalSize: Long = 0L,
    val fileCount: Long = 0L,
    val folderCount: Long = 0L
)

@Serializable
data class CategoryStat(val category: String = "", val size: Long = 0L, val count: Long = 0L)

@Serializable
data class CategoryStatsResponse(val items: List<CategoryStat> = emptyList())

// ---- Folders & mutation helpers ----

@Serializable
data class CreateFolderRequest(val name: String, val parentId: String? = null)

@Serializable
data class RenameRequest(val name: String)

@Serializable
data class MoveRequest(val parentId: String? = null)

@Serializable
data class BulkIdsRequest(val ids: List<String> = emptyList())

// ---- Shares ----

@Serializable
data class CreateShareRequest(
    val expiresAt: String? = null,
    val password: String? = null
)

@Serializable
data class ShareLink(
    val token: String = "",
    val url: String = "",
    val expiresAt: String? = null,
    val hasPassword: Boolean = false
)

// ---- Bots ----

@Serializable
data class CreateBotsRequest(val tokens: List<String>)

@Serializable
data class BotRecord(
    val id: Long = 0L,
    val userId: Long = 0L,
    val username: String = "",
    val status: String = ""
)

@Serializable
data class BotListResponse(val items: List<BotRecord> = emptyList())

/** Response of the Android-only POST /api/users/bots/verify endpoint. */
@Serializable
data class BotVerifyResult(
    val token: String = "",
    val status: String = "",
    val bot: BotIdentity? = null,
    val channels: List<ChannelCheck> = emptyList(),
    val retryAfter: Int = 0,
    val detail: String = ""
)

@Serializable
data class BotIdentity(val id: Long = 0L, val username: String = "")

@Serializable
data class ChannelCheck(
    val channelId: Long = 0L,
    val member: Boolean = false,
    val admin: Boolean = false,
    @SerialName("canUpload") val canUpload: Boolean = false
)

@Serializable
data class BotVerifyRequest(val token: String, val channels: List<Long> = emptyList())
