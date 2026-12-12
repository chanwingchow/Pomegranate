package com.chow.pomegranate.ui.screen.login

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.ResultEffect
import com.chow.pomegranate.*
import com.chow.pomegranate.Res
import com.chow.pomegranate.captcha
import com.chow.pomegranate.captcha_autofill_hint
import com.chow.pomegranate.captcha_display_failed
import com.chow.pomegranate.captcha_load_failed
import com.chow.pomegranate.captcha_refresh_hint
import com.chow.pomegranate.choose_saved_account
import com.chow.pomegranate.enter_student_id
import com.chow.pomegranate.extracurricular_password
import com.chow.pomegranate.forget_password
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.login_account_not_saved
import com.chow.pomegranate.logging_in
import com.chow.pomegranate.network.NetworkService
import com.chow.pomegranate.network.WebVpnStage
import com.chow.pomegranate.network.WebVpnState
import com.chow.pomegranate.network.needsSignInFor
import com.chow.pomegranate.repository.OtpAccountRepository
import com.chow.pomegranate.login
import com.chow.pomegranate.optional_student_id_password
import com.chow.pomegranate.password_reset_open_failed
import com.chow.pomegranate.retry
import com.chow.pomegranate.save_account
import com.chow.pomegranate.session.LoginTarget
import com.chow.pomegranate.set_second_classroom_password
import com.chow.pomegranate.sign_in_all_services
import com.chow.pomegranate.sign_in_and_save
import com.chow.pomegranate.sign_in_second_classroom_only
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.navigation.popDestination
import com.chow.pomegranate.use_saved_password
import com.chow.pomegranate.username
import com.chow.pomegranate.view_details
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object LoginRoute : NavKey

@Serializable
data object SecondClassLoginRoute : NavKey

@Serializable
data object WebVpnLoginRoute : NavKey

@Serializable
data class LoginErrorRoute(val message: String, val detail: String) : NavKey

fun EntryProviderScope<NavKey>.loginEntry() {
    entry<LoginRoute> { LoginScreen() }
    entry<WebVpnLoginRoute> { LoginScreen(gatewayOnly = true) }
    entry<SecondClassLoginRoute> { LoginScreen(initialTarget = LoginTarget.SecondClassroom) }
    entry<ConnectionSettingsRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) { ConnectionSettingsSheet() }
    entry<WebVpnOtpPickerRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) { WebVpnOtpPickerSheet(it) }
    entry<LoginErrorRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) { route ->
        val backStack = LocalBackStack.current
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(route.message, style = MaterialTheme.typography.titleLarge)
            SelectionContainer { Text(route.detail, style = MaterialTheme.typography.bodyLarge) }
        }
    }
}

@Composable
private fun LoginScreen(
    viewModel: LoginViewModel = koinViewModel(),
    initialTarget: LoginTarget = LoginTarget.Both,
    gatewayOnly: Boolean = false,
) {
    val language = LocalAppLanguage.current
    val backStack = LocalBackStack.current
    val uriHandler = LocalUriHandler.current
    val snackbar = LocalSnackbarHostState.current
    val scope = LocalAppCoroutineScope.current ?: rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var focusedField by remember { mutableIntStateOf(-1) }
    val fieldRequesters = remember { List(4) { BringIntoViewRequester() } }
    fun fieldModifier(index: Int) =
        Modifier.fillMaxWidth().bringIntoViewRequester(fieldRequesters[index]).onFocusChanged {
            if (it.isFocused) focusedField = index else if (focusedField == index) focusedField = -1
        }

    val username = rememberTextFieldState()
    val currentUserId by viewModel.currentUserId.collectAsState()
    val gatewayOwner = currentUserId.takeIf { gatewayOnly }
    LaunchedEffect(gatewayOwner) {
        if (gatewayOwner != null) username.setTextAndPlaceCursorAtEnd(gatewayOwner)
    }
    // 密码仅存在于当前页面内存，不写入导航参数或 SavedState。
    val password = remember { TextFieldState() }
    val secondPassword = remember { TextFieldState() }
    val captcha = rememberTextFieldState()
    val secondClassroomRetry by viewModel.secondClassroomRetry.collectAsState()
    val retry = secondClassroomRetry
    var targetIndex by rememberSaveable { mutableIntStateOf(initialTarget.ordinal) }
    val target = when {
        gatewayOnly -> LoginTarget.Academic
        retry != null || targetIndex == LoginTarget.SecondClassroom.ordinal -> LoginTarget.SecondClassroom
        else -> LoginTarget.Both
    }
    val targetListState = rememberLazyListState()
    LaunchedEffect(target, retry?.userId) {
        if (!gatewayOnly && retry == null) targetListState.animateScrollToItem(if (target == LoginTarget.SecondClassroom) 1 else 0)
    }
    LaunchedEffect(retry?.userId) {
        if (retry != null) {
            username.setTextAndPlaceCursorAtEnd(retry.userId)
            password.edit { replace(0, length, "") }
            secondPassword.edit { replace(0, length, "") }
        }
    }
    var saveAccount by rememberSaveable { mutableStateOf(true) }
    var passwordVisible by remember { mutableStateOf(false) }
    var secondVisible by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var accountMenu by remember { mutableStateOf(false) }
    val accounts by viewModel.accounts.collectAsState()
    val selectedAccount = accounts.firstOrNull { it.userId == username.text.toString().trim() }
    val loggingIn by viewModel.isLoggingIn.collectAsState()
    val verifyingWebVpn by viewModel.isVerifyingWebVpn.collectAsState()
    val formLocked = loggingIn || verifyingWebVpn
    val loadingCaptcha by viewModel.isLoadingCaptcha.collectAsState()
    val bytes by viewModel.captcha.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val service = if (target.academic) NetworkService.Academic else NetworkService.SecondClassroom
    val needsWebVpn = gatewayOnly || connectionState.needsSignInFor(username.text.toString().trim(), service)
    LaunchedEffect(target, connectionState.policy, connectionState.stage == WebVpnStage.Connected) {
        viewModel.connectionChanged(target, gatewayOnly)
    }
    LaunchedEffect(bytes, connectionState.revision) {
        captcha.edit { replace(0, length, "") }
    }
    DisposableEffect(viewModel, scope) {
        onDispose {
            viewModel.discardPendingWebVpnLogin()?.let { revision ->
                scope.launch { viewModel.cancelWebVpnChallenge(revision) }
            }
        }
    }
    LaunchedEffect(viewModel, language) {
        viewModel.errors.collectLatest { error ->
            val message =
                if (error.message == Res.string.captcha) language.text(Res.string.captcha_load_failed) else language.text(
                    error.message
                )
            val detail = error.detailResource?.let { language.text(it) }
                ?: error.detail?.takeIf { it.isNotBlank() }
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                message,
                actionLabel = if (detail != null) language.text(Res.string.view_details) else null,
                withDismissAction = true,
                duration = if (detail != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && detail != null) backStack.add(
                LoginErrorRoute(message, detail)
            )
        }
    }
    val bitmap =
        remember(bytes) { bytes?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }
    val completeLogin: (Boolean) -> Unit = { saveFailed ->
        if (saveFailed) scope.launch {
            snackbar.showSnackbar(language.text(Res.string.login_account_not_saved), withDismissAction = true)
        }
        backStack.popDestination()
    }
    val submit = {
        focus.clearFocus()
        viewModel.login(
            username.text.toString(), password.text.toString(), secondPassword.text.toString(),
            captcha.text.toString(), target, saveAccount, onSuccess = completeLogin,
        )
    }
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing, topBar = {
        Column {
            PomTopAppBar(
                title = { Text(stringResource(if (gatewayOnly) Res.string.connect_webvpn else Res.string.login)) },
                navigationIcon = { BackIconButton(onClick = { backStack.popDestination() }) },
                actions = {
                    if (target.academic) TextButton(onClick = {
                        runCatching { uriHandler.openUri("https://imy.gdufe.edu.cn") }
                            .onFailure { scope.launch { snackbar.showSnackbar(language.text(Res.string.password_reset_open_failed)) } }
                    }) {
                        Text(
                            stringResource(Res.string.forget_password),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                })
            if (!gatewayOnly && retry == null) LazyRow(
                state = targetListState,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(2) { index ->
                    val option = if (index == 0) LoginTarget.Both else LoginTarget.SecondClassroom
                    FilterChip(
                        target == option,
                        onClick = { targetIndex = option.ordinal },
                        enabled = !formLocked,
                        label = {
                            Text(
                                if (index == 0) stringResource(Res.string.sign_in_all_services) else stringResource(
                                    Res.string.sign_in_second_classroom_only
                                )
                            )
                        },
                        leadingIcon = {
                            if (target == option) Icon(
                                Icons.Rounded.Check,
                                null,
                                Modifier.size(18.dp)
                            )
                        })
                }
            }
        }
    }) { padding ->
        LaunchedEffect(focusedField, padding.calculateBottomPadding()) {
            val requester = fieldRequesters.getOrNull(focusedField) ?: return@LaunchedEffect
            withFrameNanos { }
            requester.bringIntoView()
        }
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                Modifier.widthIn(max = 520.dp).fillMaxSize(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!gatewayOnly) item { ConnectionModeCard(service, enabled = !formLocked) }
                if (verifyingWebVpn) {
                    item(key = "webVpnVerification") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (connectionState.stage == WebVpnStage.Otp || connectionState.stage == WebVpnStage.Captcha) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    key(connectionState.revision, connectionState.stage) {
                                        WebVpnVerificationFields(connectionState, enabled = !loggingIn) { code ->
                                            focus.clearFocus()
                                            viewModel.submitWebVpnVerification(code, onSuccess = completeLogin)
                                        }
                                    }
                                }
                            }
                            TextButton(onClick = viewModel::cancelWebVpnVerification, enabled = !loggingIn) {
                                Text(stringResource(Res.string.cancel))
                            }
                        }
                    }
                    return@LazyColumn
                }
                if (retry != null) item {
                    InlineErrorCard(
                        message = stringResource(retry.error.message),
                        detail = retry.error.detailResource?.let { stringResource(it) } ?: retry.error.detail,
                    )
                }
                if (needsWebVpn && !gatewayOnly) item {
                    Text(
                        stringResource(Res.string.sign_in_through_webvpn),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item {
                    Box {
                        PomStateTextField(
                            username,
                            fieldModifier(0),
                            label = stringResource(Res.string.username),
                            placeholder = stringResource(Res.string.enter_student_id),
                            inputTransformation = InputTransformation.maxLength(11)
                                .byValue { _, proposed -> proposed.filter(Char::isDigit) },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next
                            ),
                            enabled = !formLocked && retry == null && gatewayOwner == null,
                            leadingIcon = { Icon(Icons.Rounded.PersonOutline, null) },
                            trailingIcon = {
                                if (gatewayOwner == null && retry == null && accounts.isNotEmpty()) IconButton(onClick = {
                                    accountMenu = true
                                }, enabled = !formLocked) {
                                    Icon(
                                        Icons.Rounded.ExpandMore,
                                        stringResource(Res.string.choose_saved_account)
                                    )
                                }
                            })
                        DropdownMenu(accountMenu, onDismissRequest = { accountMenu = false }) {
                            accounts.forEach { account ->
                                DropdownMenuItem(text = { Text(account.userId) }, onClick = {
                                    username.setTextAndPlaceCursorAtEnd(account.userId)
                                    password.edit { replace(0, length, "") }
                                    secondPassword.edit { replace(0, length, "") }
                                    accountMenu = false
                                })
                            }
                        }
                    }
                }
                if (target.academic || needsWebVpn) {
                    item {
                        PomStateTextField(
                            password,
                            fieldModifier(1),
                            label = stringResource(Res.string.sso_password),
                            placeholder = if (selectedAccount?.target?.academic == true) stringResource(Res.string.use_saved_password) else "",
                            secure = true,
                            visible = passwordVisible,
                            enabled = !formLocked,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next
                            ),
                            leadingIcon = { Icon(Icons.Rounded.LockOpen, null) },
                            trailingIcon = {
                                VisibilityIconButton(
                                    passwordVisible,
                                    { passwordVisible = it })
                            })
                    }
                    if (target.academic && !needsWebVpn) item {
                        PomStateTextField(
                            captcha,
                            fieldModifier(2),
                            label = stringResource(Res.string.captcha),
                            placeholder = stringResource(Res.string.captcha_autofill_hint),
                            enabled = !formLocked,
                            inputTransformation = InputTransformation.maxLength(4),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                imeAction = if (target == LoginTarget.Both && expanded) ImeAction.Next else ImeAction.Done
                            ),
                            onKeyboardAction = if (target == LoginTarget.Both && expanded) null else KeyboardActionHandler { submit() },
                            leadingContent = {
                                Surface(
                                    onClick = viewModel::refreshCaptcha,
                                    enabled = !loadingCaptcha && !formLocked,
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier.padding(vertical = 4.dp).width(96.dp)
                                        .fillMaxHeight()
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        when {
                                            loadingCaptcha -> PomLoadingIndicator(size = InlineLoadingIndicatorSize)
                                            bitmap != null -> Image(
                                                bitmap,
                                                stringResource(Res.string.captcha_refresh_hint),
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize()
                                            )

                                            else -> Text(
                                                stringResource(Res.string.retry),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            })
                        if (!loadingCaptcha && bytes != null && bitmap == null) Text(
                            stringResource(Res.string.captcha_display_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (target.secondClassroom) item {
                    if (target == LoginTarget.Both) TextButton(
                        onClick = { expanded = !expanded },
                        enabled = !formLocked,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(Res.string.set_second_classroom_password)); Spacer(
                        Modifier.width(8.dp)
                    )
                        Icon(
                            if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            null
                        )
                    }
                    AnimatedVisibility(target == LoginTarget.SecondClassroom || expanded) {
                        PomStateTextField(
                            secondPassword,
                            fieldModifier(3),
                            label = stringResource(Res.string.extracurricular_password),
                            placeholder = if (selectedAccount?.target?.secondClassroom == true) stringResource(Res.string.use_saved_password) else stringResource(
                                Res.string.optional_student_id_password
                            ),
                            secure = true,
                            visible = secondVisible,
                            enabled = !formLocked,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            onKeyboardAction = KeyboardActionHandler { submit() },
                            leadingIcon = { Icon(Icons.Rounded.LockOpen, null) },
                            trailingIcon = {
                                VisibilityIconButton(
                                    secondVisible,
                                    { secondVisible = it })
                            })
                    }
                }
                if (retry == null) item {
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            Modifier.toggleable(
                                saveAccount,
                                enabled = !formLocked,
                                role = Role.Checkbox,
                                onValueChange = { saveAccount = it }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(saveAccount, onCheckedChange = null, enabled = !formLocked)
                            Text(
                                stringResource(if (gatewayOnly) Res.string.remember_webvpn else Res.string.save_account),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
                item {
                    Button(
                        onClick = submit,
                        enabled = !loggingIn && (!target.academic || !loadingCaptcha),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        if (loggingIn) {
                            PomLoadingIndicator(size = InlineLoadingIndicatorSize); Spacer(
                                Modifier.width(
                                    8.dp
                                )
                            )
                        }
                        Text(
                            stringResource(
                                when {
                                    loggingIn -> Res.string.logging_in
                                    retry != null -> Res.string.retry_second_classroom_sign_in
                                    gatewayOnly -> Res.string.connect_webvpn
                                    saveAccount -> Res.string.sign_in_and_save
                                    else -> Res.string.login
                                }
                            )
                        )
                    }
                }
            }
        }
    }
}

private data class FilledWebVpnOtp(val accountId: Long, val code: String)

@Composable
private fun WebVpnVerificationFields(
    state: WebVpnState,
    enabled: Boolean,
    onVerify: (String) -> Unit,
) {
    val otp = state.stage == WebVpnStage.Otp
    val code = remember { TextFieldState() }
    var filledOtp by remember { mutableStateOf<FilledWebVpnOtp?>(null) }
    var filling by remember { mutableStateOf(false) }
    val repository = koinInject<OtpAccountRepository>()
    val snackbar = LocalSnackbarHostState.current
    val unavailable = stringResource(Res.string.webvpn_otp_unavailable)
    val scope = rememberCoroutineScope()
    val canVerify = enabled && !filling && code.text.isNotBlank()

    fun fillSavedOtp(accountId: Long, submit: Boolean = false) {
        filling = true
        scope.launch {
            val value = try {
                runSuspendCatching { repository.sixDigitCode(accountId) }.getOrNull()
            } finally {
                filling = false
            }
            if (value == null) {
                snackbar.showSnackbar(unavailable)
            } else {
                filledOtp = FilledWebVpnOtp(accountId, value)
                code.setTextAndPlaceCursorAtEnd(value)
                if (submit) onVerify(value)
            }
        }
    }

    fun verify() {
        val enteredCode = code.text.toString()
        if (!enabled || filling || enteredCode.isBlank()) return
        val selectedOtp = filledOtp?.takeIf { it.code == enteredCode }
        if (selectedOtp == null) onVerify(enteredCode)
        else fillSavedOtp(selectedOtp.accountId, submit = true)
    }

    if (otp) {
        ResultEffect<WebVpnOtpSelection> { selection ->
            if (state.revision == selection.challengeRevision && !filling) {
                fillSavedOtp(selection.id)
            }
        }
    }
    Text(
        stringResource(if (otp) Res.string.sso_otp_instruction else Res.string.sso_captcha_instruction),
        style = MaterialTheme.typography.bodyMedium,
    )
    state.captcha?.let { bytes ->
        val bitmap = remember(bytes) { runCatching { bytes.decodeToImageBitmap() }.getOrNull() }
        bitmap?.let {
            Image(
                it,
                stringResource(Res.string.sso_verification_code),
                Modifier.height(56.dp).fillMaxWidth(),
            )
        }
    }
    Column(Modifier.fillMaxWidth()) {
        PomStateTextField(
            code,
            Modifier.fillMaxWidth(),
            label = stringResource(if (otp) Res.string.otp_code else Res.string.image_verification_code),
            enabled = enabled && !filling,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (otp) KeyboardType.Number else KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            onKeyboardAction = KeyboardActionHandler { verify() },
        )
        if (otp) {
            val backStack = LocalBackStack.current
            ChooseSavedOtpButton(
                onClick = {
                    val route = WebVpnOtpPickerRoute(state.revision)
                    if (backStack.lastOrNull() != route) {
                        backStack.add(route)
                    }
                },
                modifier = Modifier.align(Alignment.End),
                enabled = enabled && !filling,
            )
        }
    }
    Button(
        onClick = ::verify,
        enabled = canVerify,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(Res.string.verify_and_connect)) }
}
