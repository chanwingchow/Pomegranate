package com.chow.pomegranate.ui.screen.campuscard

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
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
import com.chow.pomegranate.cancel
import com.chow.pomegranate.captcha
import com.chow.pomegranate.captcha_display_failed
import com.chow.pomegranate.confirm
import com.chow.pomegranate.connect_webvpn
import com.chow.pomegranate.connection_method
import com.chow.pomegranate.login
import com.chow.pomegranate.logging_in
import com.chow.pomegranate.network.NetworkService
import com.chow.pomegranate.open_in_browser
import com.chow.pomegranate.otp_code
import com.chow.pomegranate.refresh
import com.chow.pomegranate.refresh_captcha
import com.chow.pomegranate.repository.OtpAccountRepository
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
import com.chow.pomegranate.ui.component.ChooseSavedOtpButton
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.ExpressiveActionCard
import com.chow.pomegranate.ui.component.ExpressiveIconBadge
import com.chow.pomegranate.ui.component.InlineErrorCard
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.NotLoggedInContent
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.component.PomPullToRefreshBox
import com.chow.pomegranate.ui.component.PomStateTextField
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.component.SavedOtpPickerContent
import com.chow.pomegranate.ui.component.StudyTabs
import com.chow.pomegranate.ui.component.withoutBottom
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.navigation.popDestination
import com.chow.pomegranate.ui.screen.login.ConnectionSettingsRoute
import com.chow.pomegranate.ui.screen.login.WebVpnLoginRoute
import com.chow.pomegranate.username
import com.chow.pomegranate.utils.runSuspendCatching
import com.chow.pomegranate.webvpn_otp_unavailable
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Serializable
internal data object CampusCardRoute : NavKey

internal fun EntryProviderScope<NavKey>.campusCardEntry() {
    entry<CampusCardRoute> { CampusCardScreen() }
}

@Composable
private fun CampusCardScreen(viewModel: CampusCardViewModel = koinViewModel()) {
    AcademicRefreshFeedback(viewModel.refreshFailures)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val connection by viewModel.vpnState.collectAsStateWithLifecycle()
    val vpnAccount = connection.account.takeIf {
        connection.usesProxy(NetworkService.CampusCard)
    }.orEmpty()
    val account = vpnAccount.ifEmpty { accounts.firstOrNull { it.isActive && !it.isDemo }?.userId.orEmpty() }
    val backStack = LocalBackStack.current
    val uriHandler = LocalUriHandler.current
    val openPortal = { uriHandler.openUri(CAMPUS_CARD_PORTAL) }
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
                                openPortal()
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
                            CachedAcademicTimestamp(result?.cachedAtMillis)
                        }
                        item {
                            DormSummary(
                                dorm = if (active) state.dorm else result?.dorm ?: state.dorm,
                                onClick = { if (active && feeSettled) showDormPicker = true },
                            )
                        }
                    }
                }
                return@PomPullToRefreshBox
            }
            if (state.login == null) {
                val error = state.error
                when {
                    state.busy -> LoadingContent(contentPadding = padding)
                    error != null -> ErrorContent(
                        message = stringResource(error),
                        contentPadding = padding,
                    ) {
                        FlowRow(horizontalArrangement = Arrangement.Center) {
                            if (state.needsWebVpn) {
                                TextButton(onClick = { backStack.add(WebVpnLoginRoute) }) {
                                    Text(stringResource(Res.string.connect_webvpn))
                                }
                            }
                            TextButton(onClick = viewModel::connect) { Text(stringResource(Res.string.retry)) }
                            TextButton(onClick = openPortal) { Text(stringResource(Res.string.open_in_browser)) }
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
            CampusCardList(padding, state.error) {
                when (val stage = state.login) {
                    CampusCardLogin.Credentials -> item {
                        CampusCardCredentials(account, vpnAccount.isNotEmpty(), state.busy, viewModel::signIn)
                    }
                    is CampusCardLogin.Captcha -> item {
                        CampusCardChallenge(
                            label = stringResource(Res.string.captcha),
                            busy = state.busy,
                            image = stage.image,
                            onRefresh = viewModel::refreshCaptcha,
                            onCancel = viewModel::cancelLogin,
                            onSubmit = viewModel::submitCaptcha,
                        )
                    }
                    CampusCardLogin.Otp -> item {
                        CampusCardChallenge(
                            label = stringResource(Res.string.otp_code),
                            busy = state.busy,
                            otp = true,
                            onCancel = viewModel::cancelLogin,
                            onSubmit = viewModel::submitOtp,
                        )
                    }
                    CampusCardLogin.Ready, null -> Unit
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
        LazyColumn(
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
    lockAccount: Boolean,
    busy: Boolean,
    onSubmit: (String, String) -> Unit,
) {
    val user = remember(account) { TextFieldState(account) }
    val password = remember(account) { TextFieldState() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PomStateTextField(
            user,
            Modifier.fillMaxWidth(),
            label = stringResource(Res.string.username),
            enabled = !busy && !lockAccount,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        )
        PomStateTextField(
            password,
            Modifier.fillMaxWidth(),
            label = stringResource(Res.string.sso_password),
            secure = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Button(
            onClick = {
                onSubmit(user.text.toString(), password.text.toString())
                password.clearText()
            },
            enabled = !busy && user.text.isNotBlank() && password.text.isNotBlank(),
        ) { Text(stringResource(if (busy) Res.string.logging_in else Res.string.login)) }
    }
}

private data class FilledCampusOtp(val accountId: Long, val code: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CampusCardChallenge(
    label: String,
    busy: Boolean,
    onCancel: () -> Unit,
    onSubmit: (String) -> Unit,
    image: ByteArray? = null,
    onRefresh: (() -> Unit)? = null,
    otp: Boolean = false,
) {
    val code = remember(label, image) { TextFieldState() }
    var filledOtp by remember(code) { mutableStateOf<FilledCampusOtp?>(null) }
    var showOtpPicker by remember { mutableStateOf(false) }
    var filling by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val repository = koinInject<OtpAccountRepository>()
    val snackbar = LocalSnackbarHostState.current
    val unavailable = stringResource(Res.string.webvpn_otp_unavailable)
    val enabled = !busy && !filling

    fun generateSavedOtp(accountId: Long, onGenerated: (String) -> Unit) {
        filling = true
        scope.launch {
            val value = try {
                runSuspendCatching { repository.sixDigitCode(accountId) }.getOrNull()
            } finally {
                filling = false
            }
            if (value == null) snackbar.showSnackbar(unavailable)
            else onGenerated(value)
        }
    }

    fun submit(value: String) {
        onSubmit(value)
        code.clearText()
        filledOtp = null
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (image != null && onRefresh != null) {
            val bitmap = remember(image) { runCatching { image.decodeToImageBitmap() }.getOrNull() }
            if (bitmap == null) Text(stringResource(Res.string.captcha_display_failed))
            else Image(bitmap, contentDescription = label, modifier = Modifier.heightIn(max = 54.dp))
            TextButton(onClick = onRefresh, enabled = !busy) {
                Text(stringResource(Res.string.refresh_captcha))
            }
        }
        PomStateTextField(
            code,
            Modifier.fillMaxWidth(),
            label = label,
            keyboardOptions = KeyboardOptions(keyboardType = if (otp) KeyboardType.Number else KeyboardType.Ascii),
            enabled = enabled,
        )
        if (otp) {
            ChooseSavedOtpButton(
                onClick = { showOtpPicker = true },
                modifier = Modifier.align(Alignment.End),
                enabled = enabled,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val enteredCode = code.text.toString()
                    val selectedOtp = filledOtp?.takeIf { it.code == enteredCode }
                    if (selectedOtp == null) submit(enteredCode)
                    else generateSavedOtp(selectedOtp.accountId, ::submit)
                },
                enabled = enabled && if (otp) code.text.length == 6 && code.text.all { it in '0'..'9' }
                else code.text.isNotBlank(),
            ) { Text(stringResource(if (busy) Res.string.logging_in else Res.string.confirm)) }
            TextButton(onClick = onCancel, enabled = !busy) { Text(stringResource(Res.string.cancel)) }
        }
    }

    if (otp && showOtpPicker) {
        val sheetState = rememberBottomSheetState(
            SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(onDismissRequest = { showOtpPicker = false }, sheetState = sheetState) {
            SavedOtpPickerContent(onSelect = { id ->
                if (showOtpPicker && enabled) {
                    showOtpPicker = false
                    generateSavedOtp(id) { value ->
                        filledOtp = FilledCampusOtp(id, value)
                        code.setTextAndPlaceCursorAtEnd(value)
                    }
                }
            })
        }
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
        LazyColumn(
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
