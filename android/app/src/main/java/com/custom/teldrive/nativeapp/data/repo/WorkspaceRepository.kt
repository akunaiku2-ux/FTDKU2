package com.custom.teldrive.nativeapp.data.repo

import com.custom.teldrive.nativeapp.crypto.SecretsVault
import com.custom.teldrive.nativeapp.data.config.WorkspaceProfile
import com.custom.teldrive.nativeapp.data.local.AuthState
import com.custom.teldrive.nativeapp.data.local.WorkspaceProfileDao
import com.custom.teldrive.nativeapp.data.local.WorkspaceProfileEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Single source of truth for workspace profiles. Auto-save invariant: every
 * profile write lands in Room BEFORE any Telegram auth step so an interrupted
 * login resumes without losing credentials (DRAFT_CONFIG →
 * PENDING_TELEGRAM_AUTH → READY).
 */
class WorkspaceRepository(
    private val dao: WorkspaceProfileDao,
    private val vault: SecretsVault
) {

    fun observeProfiles(): Flow<List<WorkspaceProfile>> =
        dao.observeAll().map { list -> list.map { unseal(it) } }

    fun observeProfile(profileId: String): Flow<WorkspaceProfile?> =
        dao.observeById(profileId).map { it?.let(::unseal) }

    suspend fun get(profileId: String): WorkspaceProfile? = dao.byId(profileId)?.let(::unseal)

    suspend fun listAll(): List<WorkspaceProfile> = dao.listAll().map(::unseal)

    /** Persist immediately (auto-save). Used before every auth attempt. */
    suspend fun save(profile: WorkspaceProfile) {
        dao.upsert(profile.toEntity(vault::sealSecret))
    }

    suspend fun markAuthPending(profileId: String) {
        updateState(profileId, AuthState.PENDING_TELEGRAM_AUTH)
    }

    suspend fun markReady(profileId: String, telegramUserId: Long = 0, telegramUsername: String = "") {
        val current = dao.byId(profileId) ?: return
        dao.upsert(
            current.copy(
                authState = AuthState.READY,
                telegramUserId = if (telegramUserId != 0L) telegramUserId else current.telegramUserId,
                telegramUsername = telegramUsername.ifBlank { current.telegramUsername },
                lastUsedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun markReauthRequired(profileId: String) {
        updateState(profileId, AuthState.REAUTH_REQUIRED)
    }

    suspend fun updateState(profileId: String, state: AuthState) {
        val current = dao.byId(profileId) ?: return
        dao.upsert(current.copy(authState = state))
    }

    suspend fun touch(profileId: String) = dao.touch(profileId)

    suspend fun delete(profileId: String) = dao.delete(profileId)

    private suspend fun updateLastUsed(profileId: String) = dao.touch(profileId)

    private fun unseal(entity: WorkspaceProfileEntity): WorkspaceProfile =
        WorkspaceProfile.fromEntity(entity) { sealed -> vault.openSecretOrEmpty(sealed) }
}
