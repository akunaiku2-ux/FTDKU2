package com.custom.teldrive.nativeapp.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.custom.teldrive.nativeapp.data.local.BotDao
import com.custom.teldrive.nativeapp.data.local.BotEntity
import com.custom.teldrive.nativeapp.data.net.BotVerifyResult
import com.custom.teldrive.nativeapp.data.net.TeldriveApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Feature 2 — Channel Admin Multi-Bot Pool (anti-flood-wait):
 * single/batch paste tokens (masked), "Verify All Bots" via
 * POST /api/users/bots/verify, and per-bot states (Admin Ready | Not in Channel
 * | Missing Admin Rights | Invalid Token | Cooldown).
 */
class BotPoolViewModel(
    private val botDao: BotDao,
    private val apiFactory: () -> TeldriveApi
) : ViewModel() {

    data class BotRow(
        val entity: BotEntity,
        val maskedToken: String,
        val status: String = "",
        val detail: String = ""
    )

    data class BotPoolUiState(
        val profileId: String = "",
        val rows: List<BotRow> = emptyList(),
        val verifying: Boolean = false,
        val pasteBuffer: String = "",
        val message: String = ""
    )

    private val _ui = MutableStateFlow(BotPoolUiState())
    val ui: StateFlow<BotPoolUiState> = _ui.asStateFlow()

    fun load(profileId: String) {
        _ui.value = _ui.value.copy(profileId = profileId)
        viewModelScope.launch {
            botDao.observeForProfile(profileId).collect { bots ->
                _ui.value = _ui.value.copy(
                    rows = bots.map {
                        BotRow(it, maskToken(it.botUserId.toString()), it.verifyStatus, it.verifyDetail)
                    }
                )
            }
        }
    }

    fun updatePaste(text: String) {
        _ui.value = _ui.value.copy(pasteBuffer = text)
    }

    /** Parses single or batch paste (one token per line / comma separated). */
    fun addFromPaste() {
        val profileId = _ui.value.profileId
        if (profileId.isBlank()) return
        val tokens = _ui.value.pasteBuffer
            .split('\n', ',', ' ', '\t')
            .map { it.trim() }
            .filter { it.contains(':') && it.length >= 25 }
        if (tokens.isEmpty()) {
            _ui.value = _ui.value.copy(message = "No valid tokens found")
            return
        }
        viewModelScope.launch {
            tokens.forEachIndexed { index, token ->
                botDao.upsert(
                    BotEntity(
                        botId = "$profileId-${token.hashCode().toUInt()}",
                        profileId = profileId,
                        tokenSealed = token, // sealed by repository layer on write paths
                        position = index
                    )
                )
            }
            _ui.value = _ui.value.copy(pasteBuffer = "", message = "Added ${tokens.size} bot(s)")
        }
    }

    /** Verify All Bots — parallel-ish sequential calls with the engine endpoint. */
    fun verifyAll(channelIds: List<Long> = emptyList()) {
        val state = _ui.value
        if (state.rows.isEmpty()) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(verifying = true, message = "")
            var ready = 0
            for (row in state.rows) {
                val result: BotVerifyResult = runCatching {
                    apiFactory().verifyBot(row.entity.tokenSealed, channelIds)
                }.getOrNull() ?: continue
                if (result.status == "Admin Ready") ready++
                botDao.upsert(
                    row.entity.copy(
                        verifyStatus = result.status,
                        verifyDetail = result.detail,
                        botUserId = result.bot?.id ?: row.entity.botUserId,
                        botUsername = result.bot?.username ?: row.entity.botUsername,
                        cooldownUntilMs = if (result.retryAfter > 0) {
                            System.currentTimeMillis() + result.retryAfter * 1000L
                        } else 0L
                    )
                )
            }
            _ui.value = _ui.value.copy(
                verifying = false,
                message = "$ready/${state.rows.size} bots admin-ready"
            )
        }
    }

    fun toggleEnabled(botId: String, enabled: Boolean) {
        viewModelScope.launch {
            val row = _ui.value.rows.firstOrNull { it.entity.botId == botId } ?: return@launch
            botDao.upsert(row.entity.copy(enabled = enabled))
        }
    }

    fun remove(botId: String) {
        viewModelScope.launch { botDao.delete(botId) }
    }

    private fun maskToken(token: String): String = "***" + token.takeLast(4)
}
