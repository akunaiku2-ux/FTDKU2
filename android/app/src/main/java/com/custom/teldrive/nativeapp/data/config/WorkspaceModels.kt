package com.custom.teldrive.nativeapp.data.config

import com.custom.teldrive.nativeapp.data.local.AuthState
import com.custom.teldrive.nativeapp.data.local.WorkspaceProfileEntity
import java.util.UUID

/**
 * Domain model of a multi-account workspace. `secrets` is only populated right
 * after unsealing for an engine start; never hold it in UI state.
 */
data class WorkspaceProfile(
    val profileId: String,
    val displayLabel: String,
    val neonDatabaseUrl: String,
    val apiId: Int,
    val apiHash: String,
    val jwtSecret: String,
    val encryptionKey: String,
    val authState: AuthState,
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
) {
    fun toEntity(seal: (String) -> String): WorkspaceProfileEntity = WorkspaceProfileEntity(
        profileId = profileId,
        displayLabel = displayLabel,
        neonDatabaseUrlSealed = seal(neonDatabaseUrl),
        apiId = apiId,
        apiHashSealed = seal(apiHash),
        jwtSecretSealed = seal(jwtSecret),
        encryptionKeySealed = seal(encryptionKey),
        authState = authState,
        telegramUserId = telegramUserId,
        telegramUsername = telegramUsername,
        telegramAvatarPath = telegramAvatarPath,
        lastSelectedChannelId = lastSelectedChannelId,
        lanSharing = lanSharing,
        uploadThreads = uploadThreads,
        downloadReadParallel = downloadReadParallel,
        enginePort = enginePort,
        createdAtMs = createdAtMs,
        lastUsedAtMs = lastUsedAtMs
    )

    companion object {
        fun newId(): String = "wp-" + UUID.randomUUID().toString().substring(0, 12)

        fun fromEntity(entity: WorkspaceProfileEntity, unseal: (String) -> String): WorkspaceProfile =
            WorkspaceProfile(
                profileId = entity.profileId,
                displayLabel = entity.displayLabel,
                neonDatabaseUrl = unseal(entity.neonDatabaseUrlSealed),
                apiId = entity.apiId,
                apiHash = unseal(entity.apiHashSealed),
                jwtSecret = unseal(entity.jwtSecretSealed),
                encryptionKey = unseal(entity.encryptionKeySealed),
                authState = entity.authState,
                telegramUserId = entity.telegramUserId,
                telegramUsername = entity.telegramUsername,
                telegramAvatarPath = entity.telegramAvatarPath,
                lastSelectedChannelId = entity.lastSelectedChannelId,
                lanSharing = entity.lanSharing,
                uploadThreads = entity.uploadThreads,
                downloadReadParallel = entity.downloadReadParallel,
                enginePort = entity.enginePort,
                createdAtMs = entity.createdAtMs,
                lastUsedAtMs = entity.lastUsedAtMs
            )
    }
}

/** Result of parsing a pasted config.toml (Quick Paste / Import). */
data class ImportedConfig(
    val label: String,
    val databaseUrl: String,
    val appId: Int,
    val appHash: String,
    val signingKey: String,
    val dataKey: String
) {
    companion object {
        /**
         * Parse a teldrive config.toml into an import candidate. Accepts both
         * quoted and bare values; unknown keys are ignored.
         */
        fun parse(text: String, fallbackLabel: String): ImportedConfig {
            val values = ConfigToml.parseValues(text)
            fun need(key: String): String = values[key]?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("config.toml missing $key")
            val appId = need("app-id").toIntOrNull()
                ?: throw IllegalArgumentException("config.toml has invalid app-id")
            return ImportedConfig(
                label = fallbackLabel,
                databaseUrl = need("url"),
                appId = appId,
                appHash = need("app-hash"),
                signingKey = need("signing-key").also {
                    require(it.length >= 32) { "signing-key too short" }
                },
                dataKey = need("data-key")
            )
        }
    }
}
