package com.custom.teldrive.nativeapp.ui.auth

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.koin.compose.viewmodel.koinViewModel

/**
 * 100% native Telegram login (ZERO WebView): Phone → OTP → 2FA password, plus
 * Compose QR Bitmap login rendered from the tg://login payload via ZXing.
 */
@Composable
fun LoginScreen(viewModel: LoginViewModel = koinViewModel()) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("login_screen")
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Connect Telegram", style = MaterialTheme.typography.headlineLarge)
        when (val step = state.step) {
            is LoginViewModel.Step.Phone -> {
                OutlinedTextField(
                    value = state.phoneNumber,
                    onValueChange = viewModel::updatePhone,
                    label = { Text("Phone (+62812…)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("login_phone_field")
                )
                Button(
                    onClick = { viewModel.startPhoneLogin(state.phoneNumber) },
                    enabled = !state.busy && state.phoneNumber.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("login_send_code")
                ) { Text("Send code") }
                OutlinedButton(
                    onClick = viewModel::startQrLogin,
                    enabled = !state.busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("login_qr_toggle")
                ) { Text("Log in with QR code") }
            }

            is LoginViewModel.Step.Code -> {
                CodeOrPasswordFields(
                    title = "Enter the code sent to ${step.phoneNumber}",
                    label = "Login code",
                    testTag = "login_code_field",
                    actionTag = "login_verify_code",
                    actionLabel = "Verify code",
                    busy = state.busy,
                    password = false,
                    onSubmit = viewModel::verifyCode
                )
            }

            is LoginViewModel.Step.Password -> {
                CodeOrPasswordFields(
                    title = "Two-factor authentication",
                    label = "2FA password",
                    testTag = "login_password_field",
                    actionTag = "login_verify_password",
                    actionLabel = "Unlock",
                    busy = state.busy,
                    password = true,
                    onSubmit = viewModel::verifyPassword
                )
            }

            is LoginViewModel.Step.Qr -> {
                Text("Scan with Telegram on your phone", style = MaterialTheme.typography.titleLarge)
                val bitmap = rememberQrBitmap(step.qrUrl)
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Telegram login QR",
                        modifier = Modifier
                            .size(240.dp)
                            .testTag("login_qr_bitmap")
                    )
                } else {
                    Text(step.qrUrl, modifier = Modifier.testTag("login_qr_url"))
                }
            }

            is LoginViewModel.Step.Done -> {
                Text("Connected ✓", style = MaterialTheme.typography.headlineMedium)
            }

            is LoginViewModel.Step.Failed -> {
                Text("Login failed: ${step.message}", color = MaterialTheme.colorScheme.error)
                Button(onClick = viewModel::reset, modifier = Modifier.testTag("login_retry")) {
                    Text("Try again")
                }
            }
        }
        if (state.busy) {
            CircularProgressIndicator(modifier = Modifier.testTag("login_busy"))
        }
        if (state.statusMessage.isNotBlank()) {
            Text(state.statusMessage, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("login_status"))
        }
    }
}

@Composable
private fun CodeOrPasswordFields(
    title: String,
    label: String,
    testTag: String,
    actionTag: String,
    actionLabel: String,
    busy: Boolean,
    password: Boolean,
    onSubmit: (String) -> Unit
) {
    var value = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    Text(title, style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(
        value = value.value,
        onValueChange = { value.value = it },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
    Button(
        onClick = { onSubmit(value.value) },
        enabled = !busy && value.value.isNotBlank(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(actionTag)
    ) { Text(actionLabel) }
}

@Composable
private fun rememberQrBitmap(payload: String): Bitmap? {
    return androidx.compose.runtime.remember(payload) {
        runCatching {
            val size = 480
            val bits = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            for (x in 0 until size) {
                for (y in 0 until size) {
                    bitmap.setPixel(x, y, if (bits.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
                }
            }
            bitmap
        }.getOrNull()
    }
}
