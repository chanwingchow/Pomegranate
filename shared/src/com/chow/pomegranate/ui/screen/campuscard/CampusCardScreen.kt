package com.chow.pomegranate.ui.screen.campuscard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.ui.component.AnimatedLazyColumn
import com.chow.pomegranate.ui.component.CachedAcademicTimestamp
import com.chow.pomegranate.campus_card
import com.chow.pomegranate.campus_card_balance_electricity
import com.chow.pomegranate.campus_card_balance_water
import com.chow.pomegranate.campus_card_building
import com.chow.pomegranate.campus_card_connect
import com.chow.pomegranate.campus_card_connect_required
import com.chow.pomegranate.campus_card_dorm
import com.chow.pomegranate.campus_card_electricity
import com.chow.pomegranate.campus_card_empty_choices
import com.chow.pomegranate.campus_card_room
import com.chow.pomegranate.campus_card_select_room
import com.chow.pomegranate.campus_card_unit_electricity
import com.chow.pomegranate.campus_card_water
import com.chow.pomegranate.cas_verification_unsupported
import com.chow.pomegranate.connect_webvpn
import com.chow.pomegranate.connection_method
import com.chow.pomegranate.enter_student_id
import com.chow.pomegranate.logging_in
import com.chow.pomegranate.login
import com.chow.pomegranate.open_in_browser
import com.chow.pomegranate.refresh
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.campuscard.CAMPUS_CARD_PORTAL
import com.chow.pomegranate.service.campuscard.CampusCardLogin
import com.chow.pomegranate.service.campuscard.CampusFee
import com.chow.pomegranate.service.campuscard.CampusFeeBalance
import com.chow.pomegranate.service.campuscard.DormChoice
import com.chow.pomegranate.service.campuscard.DormLevel
import com.chow.pomegranate.sso_password
import com.chow.pomegranate.ui.component.AcademicRefreshFeedback
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.CasFeedbackEffect
import com.chow.pomegranate.ui.component.CasVerificationForm
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.ExpressiveActionCard
import com.chow.pomegranate.ui.component.ExpressiveIconBadge
import com.chow.pomegranate.ui.component.InlineErrorCard
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.NotLoggedInContent
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.component.PomPullToRefreshBox
import com.chow.pomegranate.ui.component.PomStateTextField
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.component.StudyTabs
import com.chow.pomegranate.ui.component.VisibilityIconButton
import com.chow.pomegranate.ui.component.scaleBetween
import com.chow.pomegranate.ui.component.withoutBottom
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.navigation.popDestination
import com.chow.pomegranate.ui.screen.login.ConnectionSettingsRoute
import com.chow.pomegranate.ui.screen.login.WebVpnLoginRoute
import com.chow.pomegranate.use_current_account_password
import com.chow.pomegranate.username
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
internal data object CampusCardRoute : NavKey

internal fun EntryProviderScope<NavKey>.campusCardEntry() {
    entry<CampusCardRoute> { CampusCardScreen() }
}

@Composable
private fun CampusCardScreen(viewModel: CampusCardViewModel = koinViewModel()) {
    AcademicRefreshFeedback(viewModel.refreshFailures)
    CasFeedbackEffect(viewModel.loginFeedback)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentAccount by viewModel.currentAccount.collectAsStateWithLifecycle()
    val vpnAccount = state.gatewayAccount.orEmpty()
    val account = vpnAccount.ifEmpty { currentAccount.orEmpty() }
    val backStack = LocalBackStack.current
    val uriHandler = LocalUriHandler.current
    val ready = state.login == CampusCardLogin.Ready
    val fees = CampusFee.entries
    val pager = rememberPagerState(initialPage = state.fee.ordinal) { fees.size }
    val scope = rememberCoroutineScope()
    val selectedFee = fees[pager.settledPage]
    val canSwitchFee = ready && !state.busy
    val feeSettled = selectedFee == state.fee && !pager.isScrollInProgress
    val canRefresh = state.canRefresh && !state.busy && feeSettled
    var showDormPicker by rememberSaveable(ready) { mutableStateOf(false) }
    var showConnectionMenu by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel, selectedFee, canSwitchFee) {
        if (canSwitchFee) viewModel.selectFee(selectedFee)
    }

    Scaffold(topBar = {
        PomTopAppBar(
            title = { Text(stringResource(Res.string.campus_card)) },
            navigationIcon = { BackIconButton(onClick = { backStack.popDestination() }) },
            actions = {
                if (!state.demo) Box {
                    IconButton(onClick = { showConnectionMenu = true }, enabled = !state.busy) {
                        Icon(Icons.Rounded.MoreVert, stringResource(Res.string.connection_method))
                    }
                    DropdownMenu(showConnectionMenu, onDismissRequest = { showConnectionMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.connection_method)) },
                            onClick = {
                                showConnectionMenu = false
                                backStack.add(ConnectionSettingsRoute)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.open_in_browser)) },
                            onClick = {
                                showConnectionMenu = false
                                uriHandler.openUri(CAMPUS_CARD_PORTAL)
                            },
                        )
                    }
                }
                if (ready) {
                    IconButton(
                        onClick = viewModel::refresh,
                        enabled = canRefresh,
                    ) {
                        Icon(Icons.Rounded.Refresh, stringResource(Res.string.refresh))
                    }
                }
            },
            footer = {
                if (ready) {
                    StudyTabs(
                        labels = listOf(
                            stringResource(Res.string.campus_card_electricity),
                            stringResource(Res.string.campus_card_water),
                        ),
                        selected = pager.currentPage,
                        enabled = canSwitchFee,
                    ) { index -> scope.launch { pager.animateScrollToPage(index) } }
                    key(pager.currentPage) {
                        val fee = fees[pager.currentPage]
                        CachedAcademicTimestamp(
                            state.feeResults[fee]?.cachedAtMillis,
                            updating = fee == state.fee && state.busy,
                            manualRefresh = state.refreshing,
                        )
                    }
                }
            },
        )
    }) { padding ->
        PomPullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = viewModel::refresh,
            contentPadding = padding,
            enabled = canRefresh,
        ) {
            if (ready) {
                val pagerPadding = padding.withoutBottom()
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize().padding(pagerPadding).consumeWindowInsets(pagerPadding),
                    verticalAlignment = Alignment.Top,
                    userScrollEnabled = canSwitchFee,
                ) { page ->
                    val fee = fees[page]
                    val active = fee == state.fee
                    val result = state.feeResults[fee]
                    CampusCardList(
                        padding = PaddingValues(bottom = padding.calculateBottomPadding()),
                        error = state.error.takeIf { active },
                    ) {
                        item {
                            CampusCardBalance(
                                fee = fee,
                                balance = result?.balance,
                                loading = active && state.busy && !state.refreshing && result == null,
                            )
                        }
                        item {
                            DormSummary(
                                dorm = if (active) state.dorm else result?.dorm,
                                onClick = { if (active && feeSettled) showDormPicker = true },
                            )
                        }
                    }
                }
                return@PomPullToRefreshBox
            }
            if (state.login == null || state.error == Res.string.cas_verification_unsupported) {
                val error = state.error
                when {
                    state.busy -> LoadingContent(contentPadding = padding)
                    error != null -> ErrorContent(
                        message = stringResource(error),
                        contentPadding = padding,
                    ) {
                        if (state.needsWebVpn) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Button(onClick = { backStack.add(WebVpnLoginRoute) }) {
                                    Text(stringResource(Res.string.connect_webvpn))
                                }
                                TextButton(onClick = viewModel::connect) { Text(stringResource(Res.string.retry)) }
                            }
                        } else {
                            Button(onClick = viewModel::connect) { Text(stringResource(Res.string.retry)) }
                        }
                    }
                    !state.demo -> NotLoggedInContent(
                        onLogin = viewModel::connect,
                        contentPadding = padding,
                        message = stringResource(Res.string.campus_card_connect_required),
                        buttonLabel = stringResource(Res.string.campus_card_connect),
                    )
                }
                return@PomPullToRefreshBox
            }
            BoxWithConstraints(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                val gutter = minOf(maxWidth, maxHeight).scaleBetween(320.dp, 400.dp, 12.dp, 20.dp)
                val wide = maxWidth >= 680.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val formWidth = if (state.login == CampusCardLogin.Credentials) 760.dp else 520.dp
                Column(
                    Modifier.widthIn(max = formWidth).fillMaxWidth().verticalScroll(rememberScrollState()).padding(gutter),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (val stage = state.login) {
                        CampusCardLogin.Credentials -> CampusCardCredentials(
                            account, currentAccount, vpnAccount.isNotEmpty(), state.busy, wide, viewModel::signIn,
                        )
                        is CampusCardLogin.Captcha, is CampusCardLogin.Verification -> {
                            val verification = stage as? CampusCardLogin.Verification
                            CasVerificationForm(
                                method = verification?.method,
                                requireSixDigitOtp = false,
                                methods = verification?.methods.orEmpty(),
                                image = (stage as? CampusCardLogin.Captcha)?.image,
                                enabled = !state.busy,
                                canResend = state.codeDelivery != null,
                                onMethod = viewModel::selectVerification,
                                onRefresh = viewModel::refreshCaptcha,
                                onSendCode = viewModel::sendVerificationCode,
                                onVerify = if (verification == null) viewModel::submitCaptcha else viewModel::submitVerification,
                                onCancel = viewModel::cancelLogin,
                            )
                        }
                        CampusCardLogin.Ready, null -> Unit
                    }
                }
            }
        }
    }
    if (ready && showDormPicker) {
        DormPicker(state, onDismiss = { showDormPicker = false }, onChoice = viewModel::select)
    }
}

@Composable
private fun CampusCardList(
    padding: PaddingValues,
    error: StringResource?,
    content: LazyListScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        AnimatedLazyColumn(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxSize().consumeWindowInsets(padding),
            contentPadding = padding + PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
            if (error != null) {
                item { InlineErrorCard(stringResource(error)) }
            }
        }
    }
}

@Composable
private fun CampusCardCredentials(
    account: String,
    currentAccount: String?,
    lockAccount: Boolean,
    busy: Boolean,
    wide: Boolean,
    onSubmit: (String, String) -> Unit,
) {
    val user = rememberSaveable(account, saver = TextFieldState.Saver) { TextFieldState(account) }
    val password = remember(account) { TextFieldState() }
    var passwordVisible by remember(account) { mutableStateOf(false) }
    val canReusePassword = currentAccount != null && user.text.toString().trim() == currentAccount
    val focus = LocalFocusManager.current
    val canSubmit = !busy && user.text.isNotBlank() && (canReusePassword || password.text.isNotBlank())
    fun submit() {
        if (!canSubmit) return
        focus.clearFocus()
        onSubmit(user.text.toString(), password.text.toString())
        password.clearText()
        passwordVisible = false
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val fieldModifier = if (wide) Modifier.weight(1f) else Modifier.fillMaxWidth()
            PomStateTextField(
                user,
                fieldModifier,
                label = stringResource(Res.string.username),
                enabled = !busy && !lockAccount,
                leadingIcon = { Icon(Icons.Rounded.PersonOutline, null) },
                placeholder = stringResource(Res.string.enter_student_id),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            )
            PomStateTextField(
                password,
                fieldModifier,
                label = stringResource(Res.string.sso_password),
                secure = true,
                visible = passwordVisible,
                trailingIcon = { VisibilityIconButton(passwordVisible, { passwordVisible = it }) },
                enabled = !busy,
                leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                onKeyboardAction = { submit() },
            )
        }
        if (canReusePassword && password.text.isEmpty()) {
            Text(
                stringResource(Res.string.use_current_account_password),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(
            onClick = ::submit,
            enabled = canSubmit,
            modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 480.dp).fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(if (busy) Res.string.logging_in else Res.string.login)) }
    }
}

@Composable
private fun CampusCardBalance(fee: CampusFee, balance: CampusFeeBalance?, loading: Boolean) {
    val electricity = fee == CampusFee.Electricity
    val title = if (electricity) Res.string.campus_card_balance_electricity
    else Res.string.campus_card_balance_water
    val amount = balance?.amount
    val display = when {
        amount == null -> "—"
        electricity -> stringResource(Res.string.campus_card_unit_electricity, amount)
        else -> "¥$amount"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ExpressiveIconBadge(
                if (electricity) Icons.Rounded.ElectricBolt else Icons.Rounded.WaterDrop,
                variant = if (electricity) 0 else 1,
                pressed = false,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = display,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (loading) PomLoadingIndicator(size = 22.dp)
        }
    }
}

@Composable
private fun DormSummary(dorm: DormSelection?, onClick: () -> Unit) {
    val selected = DormLevel.entries.mapNotNull { dorm?.selected(it)?.name }.joinToString(" · ")
    val title = if (dorm?.selected(DormLevel.Room) == null) Res.string.campus_card_select_room
    else Res.string.campus_card_dorm
    ExpressiveActionCard(onClick = onClick) { pressed ->
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveIconBadge(Icons.Rounded.Home, variant = 2, pressed = pressed)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                if (selected.isNotEmpty()) {
                    Text(
                        selected,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DormPicker(
    state: CampusCardState,
    onDismiss: () -> Unit,
    onChoice: (DormLevel, DormChoice) -> Unit,
) {
    var choosingBuilding by rememberSaveable(state.fee) {
        mutableStateOf(state.selected(DormLevel.Building) == null)
    }
    val canSelect = !state.busy && state.dorm?.fee == state.fee
    val building = state.selected(DormLevel.Building)
    val level = if (choosingBuilding || building == null) DormLevel.Building else DormLevel.Room
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * .78f }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        AnimatedLazyColumn(
            modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp)
                .fillMaxWidth().heightIn(max = height),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(stringResource(Res.string.campus_card_select_room), style = MaterialTheme.typography.titleLarge)
            }
            item {
                FlowRow(
                    modifier = Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.choices[DormLevel.Campus].orEmpty().forEach { campus ->
                        FilterChip(
                            selected = state.selection[DormLevel.Campus] == campus.id,
                            onClick = {
                                if (state.selection[DormLevel.Campus] != campus.id) {
                                    choosingBuilding = true
                                    onChoice(DormLevel.Campus, campus)
                                }
                            },
                            enabled = canSelect,
                            label = { Text(campus.name) },
                        )
                    }
                }
            }
            if (building != null && !choosingBuilding) item {
                Surface(
                    onClick = { choosingBuilding = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    ListItem(
                        headlineContent = { Text(building.name) },
                        overlineContent = { Text(stringResource(Res.string.campus_card_building)) },
                        trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                        colors = ListItemDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    )
                }
            }
            if (state.selected(DormLevel.Campus) == null && state.choices[DormLevel.Campus].orEmpty().isNotEmpty()) {
                return@AnimatedLazyColumn
            }
            item {
                Text(
                    stringResource(if (level == DormLevel.Building) Res.string.campus_card_building else Res.string.campus_card_room),
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            val choices = state.choices[level].orEmpty()
            items(choices, key = { "${level.name}:${it.id}" }) { choice ->
                val isSelected = choice.id == state.selection[level]
                Surface(
                    onClick = {
                        onChoice(level, choice)
                        if (level == DormLevel.Building) choosingBuilding = false else onDismiss()
                    },
                    enabled = canSelect,
                    modifier = Modifier.fillMaxWidth().semantics {
                        role = Role.RadioButton
                        selected = isSelected
                    },
                    shape = MaterialTheme.shapes.large,
                    color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RadioButton(isSelected, onClick = null)
                        Text(choice.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (choices.isEmpty()) item {
                when {
                    state.busy -> PomLoadingIndicator(size = 24.dp)
                    state.error != null -> Text(stringResource(state.error), color = MaterialTheme.colorScheme.error)
                    else -> Text(
                        stringResource(Res.string.campus_card_empty_choices),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
