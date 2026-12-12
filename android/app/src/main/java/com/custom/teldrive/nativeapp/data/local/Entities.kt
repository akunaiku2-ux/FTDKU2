package com.custom.teldrive.nativeapp.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** Auth lifecycle of a workspace profile. */
@Serializable
enum class AuthState {
    DRAFT_CONFIG,
    PENDING_TELEGRAM_AUTH,
    READY,
    REAUTH_REQUIRED
}

/**
 * Multi-account workspace profile. Secrets are stored ONLY as Keystore-sealed
 * blobs (see crypto/SecretsVault) — never plaintext. This Room DB is
 * Android-local and completely separate from the Neon PostgreSQL database.
 */
@Entity(tableName = "workspace_profiles", indices = [Index("displayLabel")])
data class WorkspaceProfileEntity(
    @PrimaryKey val profileId: String,
    val displayLabel: String,
    /** Neon database URL — sealed blob (base64). */
    val neonDatabaseUrlSealed: String,
    val apiId: Int,
    /** API hash — sealed blob (base64). */
    val apiHashSealed: String,
    /** JWT signing key — sealed blob (base64). */
    val jwtSecretSealed: String,
    /** Data encryption key — sealed blob (base64). */
    val encryptionKeySealed: String,
    val authState: AuthState = AuthState.DRAFT_CONFIG,
    val telegramUserId: Long = 0L,
    val telegramUsername: String = "",
    val telegramAvatarPath: String = "",
    val lastSelectedChannelId: Long = 0L,
    val lanSharing: Boolean = false,
    val uploadThreads: Int = 8,
    val downloadReadParallel: Int = 4,
    val enginePort: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastUsedAtMs: Long = System.currentTimeMillis()
)

/** An aria2 download/upload task persisted across reboots. */
@Entity(tableName = "aria2_tasks", indices = [Index("profileId")])
data class Aria2TaskEntity(
    @PrimaryKey val taskId: String,
    val profileId: String,
    /** HTTP(S) URL, magnet link, or .torrent staging path. */
    val source: String,
    val displayName: String = "",
    val totalBytes: Long = 0L,
    val completedBytes: Long = 0L,
    /** Mode A: save to device. Mode B: leech and auto-upload to Neon. */
    val leechToCloud: Boolean = false,
    val status: TaskStatus = TaskStatus.QUEUED,
    /** GID assigned by aria2 after submission. */
    val aria2Gid: String = "",
    val selectedFiles: String = "",
    val destDir: String = "",
    val error: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
enum class TaskStatus { QUEUED, FETCHING_METADATA, DOWNLOADING, PAUSED, SEEDING, UPLOADING, COMPLETED, FAILED, CANCELLED }

/** A channel-admin bot in the transfer bot pool. */
@Entity(tableName = "bots", indices = [Index("profileId"), Index("botUserId")])
data class BotEntity(
    @PrimaryKey val botId: String,
    val profileId: String,
    /** Bot token — sealed blob (base64). */
    val tokenSealed: String,
    val botUserId: Long = 0L,
    val botUsername: String = "",
    val verifyStatus: String = "",
    val verifyDetail: String = "",
    val cooldownUntilMs: Long = 0L,
    val enabled: Boolean = true,
    val position: Int = 0,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/** Auto-backup schedule rule (WorkManager-driven). */
@Entity(tableName = "backup_rules")
data class BackupRuleEntity(
    @PrimaryKey val ruleId: String,
    val profileId: String,
    val localTreeUri: String = "",
    val remotePath: String = "/Backups",
    val intervalHours: Int = 24,
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val enabled: Boolean = true,
    val lastRunAtMs: Long = 0L
)
