package com.chow.pomegranate.ui.screen.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.auto
import com.chow.pomegranate.connection_direct
import com.chow.pomegranate.connection_proxy
import com.chow.pomegranate.connection_setting_failed
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.network.WebVpnMessage
import com.chow.pomegranate.webvpn_credentials_required
import com.chow.pomegranate.automatic_connection_description
import com.chow.pomegranate.connect_webvpn
import com.chow.pomegranate.connected_as
import com.chow.pomegranate.connecting
import com.chow.pomegranate.connection_change_sign_in_again
import com.chow.pomegranate.connection_method
import com.chow.pomegranate.connection_required_suffix
import com.chow.pomegranate.demo_no_connection
import com.chow.pomegranate.direct_connection_description
import com.chow.pomegranate.direct_suffix
import com.chow.pomegranate.disconnect
import com.chow.pomegranate.done
import com.chow.pomegranate.image_verification_code
import com.chow.pomegranate.network.*
import com.chow.pomegranate.otp_code
import com.chow.pomegranate.proxy_suffix
import com.chow.pomegranate.reconnect
import com.chow.pomegranate.repository.DemoModeRepository
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.sso_captcha_instruction
import com.chow.pomegranate.sso_otp_instruction
import com.chow.pomegranate.sso_password
import com.chow.pomegranate.sso_verification_code
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.username
import com.chow.pomegranate.verify_and_connect
import com.chow.pomegranate.webvpn_connection_description
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.annotation.KoinViewModel

@Serializable
data object ConnectionSettingsRoute : NavKey

@KoinViewModel
class ConnectionSettingsViewModel(
    private val vpn: WebVpnSession, private val session: SessionManager,
    private val demo: DemoModeRepository
) : ViewModel() {
    val state = vpn.state
    val demoMode = demo.enabled
    val busy: StateFlow<Boolean>
        field = MutableStateFlow(false)
    private val events = Channel<StringResource>(Channel.BUFFERED)
    val messages = events.receiveAsFlow()

    init {
        viewModelScope.launch { vpn.initialize() }
    }

    private fun run(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                events.send(Res.string.connection_setting_failed)
            } finally {
                busy.value = false
            }
        }
    }

    fun policy(value: ConnectionPolicy) = run {
        if (state.value.policy != value) {
            if (!demo.isEnabled()) session.logout()
            vpn.setPolicy(value)
        }
    }

    fun connect(account: String, password: String) = run {
        if (demo.isEnabled()) {
            events.send(Res.string.demo_no_connection); return@run
        }
        if (account.isBlank() || password.isBlank()) {
            events.send(Res.string.webvpn_credentials_required); return@run
        }
        session.logout()
        vpn.begin(account, password)
    }

    fun otp(value: String) = run { vpn.submitOtp(value) }
    fun captcha(value: String) = run { vpn.submitCaptcha(value) }
    fun disconnect() = run {
        if (!demo.isEnabled()) session.logout()
        vpn.disconnect()
    }
}

@Composable
internal fun connectionPolicyLabel(policy: ConnectionPolicy): String = stringResource(
    when (policy) {
        ConnectionPolicy.Automatic -> Res.string.auto
        ConnectionPolicy.Direct -> Res.string.connection_direct
        ConnectionPolicy.Proxy -> Res.string.connection_proxy
    }
)

@Composable
internal fun ConnectionModeCard(modifier: Modifier = Modifier) {
    val vpn = koinInject<WebVpnSession>()
    val state by vpn.state.collectAsState()
    val stack = LocalBackStack.current
    LaunchedEffect(vpn) { vpn.initialize() }
    Surface(
        onClick = { stack.add(ConnectionSettingsRoute) }, modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Outlined.Language, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                stringResource(Res.string.connection_method),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                connectionPolicyLabel(state.policy) + when {
                    state.policy == ConnectionPolicy.Direct -> ""
                    (state.viaProxy || state.policy == ConnectionPolicy.Proxy) && state.stage !in setOf(
                        WebVpnStage.Connected,
                        WebVpnStage.Restoring
                    ) -> stringResource(Res.string.connection_required_suffix)

                    state.policy == ConnectionPolicy.Proxy -> ""
                    state.viaProxy -> stringResource(Res.string.proxy_suffix)
                    else -> stringResource(Res.string.direct_suffix)
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
internal fun ConnectionSettingsSheet(viewModel: ConnectionSettingsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val demo by viewModel.demoMode.collectAsState()
    val stack = LocalBackStack.current
    // ModalBottomSheet 使用独立窗口，提示需在当前弹层中显示；沿用统一的安全间距。
    val snackbar = remember { SnackbarHostState() }
    val vpn = koinInject<WebVpnSession>()
    val cleanupScope = LocalAppCoroutineScope.current ?: rememberCoroutineScope()
    val username = androidx.compose.foundation.text.input.rememberTextFieldState()
    val password = remember { TextFieldState() }
    val code = remember { TextFieldState() }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(state.account) {
        if (username.text.isEmpty() && state.account.isNotEmpty()) username.edit {
            replace(
                0,
                length,
                state.account
            )
        }
    }
    val language = LocalAppLanguage.current
    LaunchedEffect(viewModel, language) {
        viewModel.messages.collect {
            snackbar.showSnackbar(
                language.text(it)
            )
        }
    }
    LaunchedEffect(state.message, language) {
        val text = when (val message = state.message) {
            is WebVpnMessage.Local -> language.text(message.resource)
            is WebVpnMessage.Remote -> message.text
            null -> return@LaunchedEffect
        }
        snackbar.showSnackbar(text)
    }
    LaunchedEffect(state.stage) {
        code.edit { replace(0, length, "") }
        if (state.stage in setOf(
                WebVpnStage.Otp,
                WebVpnStage.Captcha,
                WebVpnStage.Connected,
                WebVpnStage.Failed
            )
        ) password.edit { replace(0, length, "") }
    }
    DisposableEffect(vpn) { onDispose { cleanupScope.launch { vpn.cancelChallenge() } } }
    val height =
        with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * .85f }
    Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = height).verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    stringResource(Res.string.connection_method),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge
                )
                if (busy) PomLoadingIndicator(size = InlineLoadingIndicatorSize)
            }
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ConnectionPolicy.entries.forEach { policy ->
                    Surface(
                        onClick = { viewModel.policy(policy) }, enabled = !busy,
                        modifier = Modifier.semantics {
                            role = Role.RadioButton; selected = state.policy == policy
                        }, shape = MaterialTheme.shapes.large,
                        color = if (state.policy == policy) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RadioButton(state.policy == policy, onClick = null)
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    connectionPolicyLabel(policy),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    when (policy) {
                                        ConnectionPolicy.Automatic -> stringResource(Res.string.automatic_connection_description)
                                        ConnectionPolicy.Direct -> stringResource(Res.string.direct_connection_description)
                                        ConnectionPolicy.Proxy -> stringResource(Res.string.webvpn_connection_description)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            Text(
                stringResource(Res.string.connection_change_sign_in_again),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.policy != ConnectionPolicy.Direct) {
                HorizontalDivider()
                Text("WebVPN", style = MaterialTheme.typography.titleMedium)
                if (demo == true) Text(
                    stringResource(Res.string.demo_no_connection),
                    style = MaterialTheme.typography.bodyMedium
                )
                when (state.stage) {
                    WebVpnStage.Connected -> {
                        Text(
                            stringResource(Res.string.connected_as, state.account),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextButton(onClick = viewModel::disconnect, enabled = !busy) {
                                Text(
                                    stringResource(Res.string.disconnect)
                                )
                            }
                            Button(onClick = { stack.removeLastOrNull() }) { Text(stringResource(Res.string.done)) }
                        }
                    }

                    WebVpnStage.Otp, WebVpnStage.Captcha -> {
                        val otp = state.stage == WebVpnStage.Otp
                        Text(
                            if (otp) stringResource(Res.string.sso_otp_instruction) else stringResource(
                                Res.string.sso_captcha_instruction
                            ), style = MaterialTheme.typography.bodyMedium
                        )
                        state.captcha?.let { bytes ->
                            val bitmap =
                                remember(bytes) { runCatching { bytes.decodeToImageBitmap() }.getOrNull() }
                            bitmap?.let {
                                Image(
                                    it,
                                    stringResource(Res.string.sso_verification_code),
                                    Modifier.height(56.dp).fillMaxWidth()
                                )
                            }
                        }
                        PomStateTextField(
                            code,
                            Modifier.fillMaxWidth(),
                            label = if (otp) stringResource(Res.string.otp_code) else stringResource(
                                Res.string.image_verification_code
                            ),
                            enabled = !busy,
                            keyboardOptions = KeyboardOptions(keyboardType = if (otp) KeyboardType.Number else KeyboardType.Ascii)
                        )
                        Button(
                            onClick = {
                                if (otp) viewModel.otp(code.text.toString()) else viewModel.captcha(
                                    code.text.toString()
                                )
                            }, enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(stringResource(Res.string.verify_and_connect)) }
                        TextButton(onClick = viewModel::disconnect, enabled = !busy) {
                            Text(
                                stringResource(Res.string.reconnect)
                            )
                        }
                    }

                    else -> {
                        PomStateTextField(
                            username,
                            Modifier.fillMaxWidth(),
                            label = stringResource(Res.string.username),
                            enabled = !busy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        PomStateTextField(
                            password,
                            Modifier.fillMaxWidth(),
                            label = stringResource(Res.string.sso_password),
                            secure = true,
                            visible = visible,
                            enabled = !busy,
                            trailingIcon = { VisibilityIconButton(visible, { visible = it }) })
                        Button(
                            onClick = {
                                viewModel.connect(
                                    username.text.toString().trim(),
                                    password.text.toString()
                                )
                            }, enabled = !busy && demo != true,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (busy) {
                                PomLoadingIndicator(size = InlineLoadingIndicatorSize); Spacer(
                                    Modifier.width(8.dp)
                                )
                            }
                            Text(
                                if (busy) stringResource(Res.string.connecting) else stringResource(
                                    Res.string.connect_webvpn
                                )
                            )
                        }
                    }
                }
            }
        }
        AppSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}
