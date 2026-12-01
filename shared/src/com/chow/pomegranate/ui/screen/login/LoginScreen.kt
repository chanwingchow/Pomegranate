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
import com.chow.pomegranate.*
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_affairs_password
import com.chow.pomegranate.captcha
import com.chow.pomegranate.captcha_autofill_hint
import com.chow.pomegranate.captcha_display_failed
import com.chow.pomegranate.captcha_load_failed
import com.chow.pomegranate.captcha_refresh_hint
import com.chow.pomegranate.choose_saved_account
import com.chow.pomegranate.enter_academic_affairs_password
import com.chow.pomegranate.enter_student_id
import com.chow.pomegranate.extracurricular_password
import com.chow.pomegranate.forget_password
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.logging_in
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object LoginRoute : NavKey

@Serializable
data object SecondClassLoginRoute : NavKey

@Serializable
data class LoginErrorRoute(val message: String, val detail: String) : NavKey

fun EntryProviderScope<NavKey>.loginEntry() {
    entry<LoginRoute> { LoginScreen() }
    entry<SecondClassLoginRoute> { LoginScreen(initialTarget = LoginTarget.SecondClassroom) }
    entry<ConnectionSettingsRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) { ConnectionSettingsSheet() }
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
    initialTarget: LoginTarget = LoginTarget.Both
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
    // 密码仅存在于当前页面内存，不写入导航参数或 SavedState。
    val password = remember { TextFieldState() }
    val secondPassword = remember { TextFieldState() }
    val captcha = rememberTextFieldState()
    var targetIndex by rememberSaveable { mutableIntStateOf(initialTarget.ordinal) }
    val target =
        if (targetIndex == LoginTarget.SecondClassroom.ordinal) LoginTarget.SecondClassroom else LoginTarget.Both
    val targetListState = rememberLazyListState()
    LaunchedEffect(target) { targetListState.animateScrollToItem(if (target == LoginTarget.SecondClassroom) 1 else 0) }
    var saveAccount by rememberSaveable { mutableStateOf(true) }
    var passwordVisible by remember { mutableStateOf(false) }
    var secondVisible by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var accountMenu by remember { mutableStateOf(false) }
    val accounts by viewModel.accounts.collectAsState()
    val hasSavedAccount = accounts.any { it.userId == username.text.toString() }
    val loggingIn by viewModel.isLoggingIn.collectAsState()
    val loadingCaptcha by viewModel.isLoadingCaptcha.collectAsState()
    val bytes by viewModel.captcha.collectAsState()
    val connection = org.koin.compose.koinInject<com.chow.pomegranate.network.WebVpnSession>()
    val connectionState by connection.state.collectAsState()
    LaunchedEffect(
        target,
        connectionState.policy,
        connectionState.stage == com.chow.pomegranate.network.WebVpnStage.Connected
    ) { viewModel.connectionChanged(target) }
    LaunchedEffect(viewModel, language) {
        viewModel.errors.collectLatest { error ->
            val message =
                if (error.message == Res.string.captcha) language.text(Res.string.captcha_load_failed) else language.text(
                    error.message
                )
            val detail = error.detail?.takeIf { it.isNotBlank() }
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
    val submit = {
        focus.clearFocus()
        viewModel.login(
            username.text.toString(), password.text.toString(), secondPassword.text.toString(),
            captcha.text.toString(), target, saveAccount
        ) { backStack.popDestination() }
    }
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing, topBar = {
        Column {
            PomTopAppBar(
                title = { Text(stringResource(Res.string.login)) },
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
            LazyRow(
                state = targetListState,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(2) { index ->
                    val option = if (index == 0) LoginTarget.Both else LoginTarget.SecondClassroom
                    FilterChip(
                        target == option,
                        onClick = { if (!loggingIn) targetIndex = option.ordinal },
                        enabled = !loggingIn,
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
                item { ConnectionModeCard() }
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
                            enabled = !loggingIn,
                            leadingIcon = { Icon(Icons.Rounded.PersonOutline, null) },
                            trailingIcon = {
                                if (accounts.isNotEmpty()) IconButton(onClick = {
                                    accountMenu = true
                                }, enabled = !loggingIn) {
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
                if (target.academic) {
                    item {
                        PomStateTextField(
                            password,
                            fieldModifier(1),
                            label = stringResource(Res.string.academic_affairs_password),
                            placeholder = if (hasSavedAccount) stringResource(Res.string.use_saved_password) else stringResource(
                                Res.string.enter_academic_affairs_password
                            ),
                            secure = true,
                            visible = passwordVisible,
                            enabled = !loggingIn,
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
                    item {
                        PomStateTextField(
                            captcha,
                            fieldModifier(2),
                            label = stringResource(Res.string.captcha),
                            placeholder = stringResource(Res.string.captcha_autofill_hint),
                            enabled = !loggingIn,
                            inputTransformation = InputTransformation.maxLength(4),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                imeAction = if (target == LoginTarget.Both && expanded) ImeAction.Next else ImeAction.Done
                            ),
                            onKeyboardAction = if (target == LoginTarget.Both && expanded) null else KeyboardActionHandler { submit() },
                            leadingContent = {
                                Surface(
                                    onClick = viewModel::refreshCaptcha,
                                    enabled = !loadingCaptcha && !loggingIn,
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
                            placeholder = if (hasSavedAccount) stringResource(Res.string.use_saved_password) else stringResource(
                                Res.string.optional_student_id_password
                            ),
                            secure = true,
                            visible = secondVisible,
                            enabled = !loggingIn,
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
                item {
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            Modifier.toggleable(
                                saveAccount,
                                enabled = !loggingIn,
                                role = Role.Checkbox,
                                onValueChange = { saveAccount = it }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(saveAccount, onCheckedChange = null, enabled = !loggingIn)
                            Text(
                                stringResource(Res.string.save_account),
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
                            if (loggingIn) stringResource(Res.string.logging_in) else if (saveAccount) stringResource(
                                Res.string.sign_in_and_save
                            ) else stringResource(Res.string.login)
                        )
                    }
                }
            }
        }
    }
}
