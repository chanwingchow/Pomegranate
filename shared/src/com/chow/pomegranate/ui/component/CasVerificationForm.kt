package com.chow.pomegranate.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.*
import com.chow.pomegranate.i18n.codeLabel
import com.chow.pomegranate.network.CasVerificationMethod
import com.chow.pomegranate.repository.OtpAccountRepository
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
private fun verificationLabel(method: CasVerificationMethod): String {
    val label = stringResource(method.codeLabel)
    return if (method is CasVerificationMethod.Manual) "$label (${method.number})" else label
}

/** 登录和宿舍水电共用同一组验证控件。每次换方式、换验证码时销毁上一步的输入。 */
@Composable
internal fun CasVerificationForm(
    method: CasVerificationMethod?,
    methods: List<CasVerificationMethod>,
    image: ByteArray?,
    enabled: Boolean,
    canResend: Boolean,
    onMethod: (CasVerificationMethod) -> Unit,
    onRefresh: () -> Unit,
    onSendCode: () -> Unit,
    onVerify: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    requireSixDigitOtp: Boolean = true,
    otpPicker: @Composable (Boolean, (Long) -> Unit) -> Unit = { active, select ->
        SavedOtpSheetButton(active, select)
    },
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (methods.size > 1) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(
                    onClick = { expanded = true },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(
                        if (method == null) stringResource(Res.string.campus_card_select_verification) else verificationLabel(method),
                        Modifier.weight(1f),
                    )
                    Icon(Icons.Rounded.ExpandMore, null)
                }
                DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                    methods.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(verificationLabel(option)) },
                            enabled = enabled,
                            onClick = {
                                expanded = false
                                if (option != method) onMethod(option)
                            },
                            trailingIcon = { if (option == method) Icon(Icons.Rounded.Check, null) },
                        )
                    }
                }
            }
        }
        if (method != null || image != null) key(method, image) {
            CasCodeInput(
                method, image, enabled, canResend, onRefresh, onSendCode, onVerify, otpPicker,
                showMethodLabel = methods.size <= 1,
                requireSixDigitOtp = requireSixDigitOtp,
            )
        }
        TextButton(onClick = onCancel, enabled = enabled, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(Res.string.cancel))
        }
    }
}

private data class FilledOtp(val id: Long, val code: String)

@Composable
private fun CasCodeInput(
    method: CasVerificationMethod?,
    image: ByteArray?,
    enabled: Boolean,
    canResend: Boolean,
    onRefresh: () -> Unit,
    onSendCode: () -> Unit,
    onVerify: (String) -> Unit,
    otpPicker: @Composable (Boolean, (Long) -> Unit) -> Unit,
    showMethodLabel: Boolean,
    requireSixDigitOtp: Boolean,
) {
    val otp = method == CasVerificationMethod.Otp
    val question = method == CasVerificationMethod.SecurityQuestion
    val code = remember { TextFieldState() }
    var selected by remember { mutableStateOf<FilledOtp?>(null) }
    var filling by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val repository = if (otp) koinInject<OtpAccountRepository>() else null
    val snackbar = LocalSnackbarHostState.current
    val unavailable = stringResource(Res.string.webvpn_otp_unavailable)
    val active = enabled && !filling
    val valid = if (otp && requireSixDigitOtp) {
        code.text.length == 6 && code.text.all { it in '0'..'9' }
    } else code.text.isNotBlank()

    fun submit(value: String) {
        focus.clearFocus()
        code.clearText()
        selected = null
        onVerify(value)
    }

    fun fill(id: Long, submitNow: Boolean) {
        if (!active || repository == null) return
        filling = true
        scope.launch {
            val value = try {
                runSuspendCatching { repository.sixDigitCode(id) }.getOrNull()
            } finally {
                filling = false
            }
            when {
                value == null -> snackbar.showSnackbar(unavailable)
                submitNow -> submit(value)
                else -> {
                    selected = FilledOtp(id, value)
                    code.setTextAndPlaceCursorAtEnd(value)
                }
            }
        }
    }

    fun verify() {
        if (!active || !valid) return
        val entered = code.text.toString()
        val saved = selected?.takeIf { it.code == entered }
        if (saved == null) submit(entered) else fill(saved.id, true)
    }

    if (image != null) {
        val bitmap = remember(image) { runCatching { image.decodeToImageBitmap() }.getOrNull() }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (bitmap == null) Text(stringResource(Res.string.captcha_load_failed), Modifier.weight(1f))
            else Image(bitmap, stringResource(Res.string.image_verification_code), Modifier.height(56.dp).weight(1f))
            IconButton(onClick = onRefresh, enabled = active) {
                Icon(Icons.Rounded.Refresh, stringResource(Res.string.refresh_captcha))
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        val label = when {
            image != null -> stringResource(Res.string.image_verification_code)
            (showMethodLabel || question) && method != null -> verificationLabel(method)
            else -> stringResource(Res.string.captcha)
        }
        PomStateTextField(
            code, Modifier.fillMaxWidth(), label = label,
            enabled = active,
            keyboardOptions = KeyboardOptions(
                keyboardType = when {
                    otp -> KeyboardType.Number
                    question -> KeyboardType.Password
                    else -> KeyboardType.Ascii
                },
                imeAction = ImeAction.Done,
            ),
            secure = question,
            onKeyboardAction = { verify() },
        )
        if (otp) Box(Modifier.align(Alignment.End)) { otpPicker(active) { fill(it, false) } }
        if (method?.deliveryType != null) {
            TextButton(onClick = onSendCode, enabled = active, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(if (canResend) Res.string.cas_resend_code else Res.string.cas_send_code))
            }
        }
    }
    Button(onClick = ::verify, enabled = active && valid, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(Res.string.verify_and_connect))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SavedOtpSheetButton(enabled: Boolean, onSelect: (Long) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    ChooseSavedOtpButton(onClick = { visible = true }, enabled = enabled)
    if (visible) {
        val sheetState = rememberBottomSheetState(
            SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(onDismissRequest = { visible = false }, sheetState = sheetState) {
            SavedOtpPickerContent(onSelect = { id ->
                if (visible && enabled) {
                    visible = false
                    onSelect(id)
                }
            })
        }
    }
}
