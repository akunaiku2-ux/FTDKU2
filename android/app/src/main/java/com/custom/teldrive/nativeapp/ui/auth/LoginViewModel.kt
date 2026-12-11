package com.custom.teldrive.nativeapp.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.custom.teldrive.nativeapp.data.config.WorkspaceProfile
import com.custom.teldrive.nativeapp.data.local.AuthState
import com.custom.teldrive.nativeapp.data.net.TeldriveApi
import com.custom.teldrive.nativeapp.data.net.TokenPair
import com.custom.teldrive.nativeapp.data.repo.WorkspaceRepository
import com.custom.teldrive.nativeapp.di.SessionHolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 100% native Telegram auth state machine: Phone → OTP → (2FA password) →
 * READY, plus Compose QR bitmap login. NO WebView anywhere.
 *
 * Auto-save invariant: the workspace profile is persisted BEFORE each auth
 * step, so closing the app mid-login resumes with credentials intact.
 */
class LoginViewModel(
    private val repository: WorkspaceRepository,
    private val apiFactory: () -> TeldriveApi,
    private val session: SessionHolder
) : ViewModel() {

    sealed class Step {
        data object Phone : Step()
        data class Code(val flowId: String, val phoneNumber: String) : Step()
        data class Password(val flowId: String, val phoneNumber: String) : Step()
        data class Qr(val qrUrl: String, val flowId: String) : Step()
        data class Done(val profileId: String) : Step()
        data class Failed(val message: String) : Step()
    }

    data class LoginUiState(
        val step: Step = Step.Phone,
        val busy: Boolean = false,
        val phoneNumber: String = "",
        val statusMessage: String = ""
    )

    private val _ui = MutableStateFlow(LoginUiState())
    val ui: StateFlow<LoginUiState> = _ui.asStateFlow()

    private var profile: WorkspaceProfile? = null

    /** Call before any auth attempt: auto-saves the draft profile. */
    fun begin(profile: WorkspaceProfile) {
        this.profile = profile.copy(authState = AuthState.PENDING_TELEGRAM_AUTH)
        viewModelScope.launch {
            repository.save(this@LoginViewModel.profile!!)
        }
    }

    fun startPhoneLogin(phoneNumber: String) {
        val draft = profile ?: return
        updatePhone(phoneNumber)
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, statusMessage = "Sending code…")
            runCatching {
                // Persist credentials BEFORE the network attempt.
                repository.save(draft.copy(authState = AuthState.PENDING_TELEGRAM_AUTH))
                apiFactory().loginStart(phoneNumber)
            }.onSuccess { response ->
                _ui.value = _ui.value.copy(
                    busy = false,
                    step = Step.Code(response.flowId, phoneNumber),
                    statusMessage = "Code sent to $phoneNumber"
                )
            }.onFailure { e ->
                _ui.value = _ui.value.copy(
                    busy = false,
                    step = Step.Failed(e.message ?: "login start failed")
                )
            }
        }
    }

    fun verifyCode(code: String) {
        val step = _ui.value.step as? Step.Code ?: return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            runCatching { apiFactory().verifyCode(step.flowId, code) }
                .onSuccess { result ->
                    when {
                        result.tokens != null -> onTokens(result.tokens)
                        result.flow != null -> _ui.value = _ui.value.copy(
                            busy = false,
                            step = Step.Password(step.flowId, step.phoneNumber),
                            statusMessage = "Two-factor password required"
                        )
                        else -> _ui.value = _ui.value.copy(
                            busy = false,
                            step = Step.Failed("unexpected auth response")
                        )
                    }
                }
                .onFailure { e ->
                    _ui.value = _ui.value.copy(busy = false, statusMessage = e.message ?: "code rejected")
                }
        }
    }

    fun verifyPassword(password: String) {
        val step = _ui.value.step as? Step.Password ?: return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true)
            runCatching { apiFactory().verifyPassword(step.flowId, password) }
                .onSuccess { onTokens(it) }
                .onFailure { e ->
                    _ui.value = _ui.value.copy(busy = false, statusMessage = e.message ?: "password rejected")
                }
        }
    }

    fun startQrLogin() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(busy = true, statusMessage = "Preparing QR…")
            runCatching { apiFactory().qrStart() }
                .onSuccess { response ->
                    _ui.value = _ui.value.copy(
                        busy = false,
                        step = Step.Qr(response.qrUrl, response.flowId),
                        statusMessage = "Scan with Telegram"
                    )
                    pollQr(response.flowId)
                }
                .onFailure { e ->
                    _ui.value = _ui.value.copy(busy = false, step = Step.Failed(e.message ?: "QR start failed"))
                }
        }
    }

    private fun pollQr(flowId: String) {
        viewModelScope.launch {
            while (_ui.value.step is Step.Qr) {
                runCatching { apiFactory().qrPoll(flowId) }
                    .onSuccess { result ->
                        when {
                            result.tokens != null -> {
                                onTokens(result.tokens)
                                return@launch
                            }
                            else -> Unit // still waiting for the scan
                        }
                    }
                    .onFailure { e ->
                        _ui.value = _ui.value.copy(
                            step = Step.Failed(e.message ?: "QR poll failed"),
                            busy = false
                        )
                        return@launch
                    }
                kotlinx.coroutines.delay(2_500)
            }
        }
    }

    private suspend fun onTokens(tokens: TokenPair) {
        session.updateToken(tokens.accessToken)
        val draft = profile ?: return
        repository.markReady(draft.profileId)
        _ui.value = _ui.value.copy(
            busy = false,
            step = Step.Done(draft.profileId),
            statusMessage = "Connected"
        )
    }

    fun updatePhone(value: String) {
        _ui.value = _ui.value.copy(phoneNumber = value)
    }

    fun reset() {
        _ui.value = LoginUiState()
    }
}
