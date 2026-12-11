package com.chow.pomegranate.ui.screen.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.*
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_affairs_system
import com.chow.pomegranate.academic_and_second_classroom
import com.chow.pomegranate.account_management
import com.chow.pomegranate.account_operation_failed
import com.chow.pomegranate.add_account
import com.chow.pomegranate.cancel
import com.chow.pomegranate.confirm_delete_account
import com.chow.pomegranate.confirm_logout
import com.chow.pomegranate.current_account
import com.chow.pomegranate.delete
import com.chow.pomegranate.delete_account
import com.chow.pomegranate.delete_failed
import com.chow.pomegranate.extracurricular
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.loginMessageResource
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.logout
import com.chow.pomegranate.logout_failed
import com.chow.pomegranate.no_accounts
import com.chow.pomegranate.please_retry
import com.chow.pomegranate.processing
import com.chow.pomegranate.repository.AccountNicknameRepository
import com.chow.pomegranate.repository.accountNicknameKey
import com.chow.pomegranate.saved_account_count
import com.chow.pomegranate.session.Account
import com.chow.pomegranate.session.LoginTarget
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.AlertDialogSceneStrategy
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.LoginRoute
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object AccountRoute : NavKey

@Serializable
data class AccountConfirmRoute(val userId: String? = null) : NavKey

fun EntryProviderScope<NavKey>.accountEntry() {
    entry<AccountRoute> { AccountScreen() }
    entry<AccountConfirmRoute>(metadata = AlertDialogSceneStrategy.alertDialog()) {
        AccountConfirmDialog(
            it
        )
    }
    entry<AccountNicknameRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
        AccountNicknameSheet(
            it
        )
    }
}

@Composable
private fun AccountScreen(viewModel: AccountViewModel = koinViewModel()) {
    val backStack = LocalBackStack.current
    val session = koinInject<SessionManager>()
    val accounts by session.accounts.collectAsState()
    val nicknameRepository = koinInject<AccountNicknameRepository>()
    val nicknames by nicknameRepository.names.collectAsState(initial = emptyMap())
    val currentId by session.userId.collectAsState()
    val switchingId by viewModel.switchingUserId.collectAsState()
    val error by viewModel.switchError.collectAsState()
    val operating = switchingId != null
    val listState = rememberLazyStaggeredGridState()
    val ordered = remember(accounts, currentId) { accounts.sortedByDescending { it.userId == currentId } }
    Scaffold(
        topBar = {
            PomTopAppBar(
                title = { Text(stringResource(Res.string.account_management)) },
                navigationIcon = { BackIconButton(onClick = { backStack.removeLastOrNull() }) },
            )
        },
        floatingActionButton = { BackToTopButton(listState) },
    ) { padding ->
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val gutter = if (maxWidth < 360.dp) 12.dp else 20.dp
            val width = maxWidth.coerceAtMost(1080.dp) - gutter * 2
            val otherCount = ordered.count { it.userId != currentId }
            val columns = ((width + 12.dp) / (320.dp * fontScale + 12.dp)).toInt()
                .coerceIn(1, otherCount.coerceIn(1, 3))
            val compact = width < 340.dp * fontScale
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(columns),
                modifier = Modifier.widthIn(max = if (columns == 1) 640.dp else 1080.dp).fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(start = gutter, end = gutter, top = 16.dp, bottom = 88.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalItemSpacing = if (columns > 1) 12.dp else 3.dp,
            ) {
                item(key = "actions", span = StaggeredGridItemSpan.FullLine) {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (accounts.isEmpty()) stringResource(Res.string.no_accounts)
                            else stringResource(Res.string.saved_account_count, accounts.size),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics { heading() }.padding(end = 8.dp),
                        )
                        FilledTonalButton(onClick = { backStack.add(LoginRoute) }, enabled = !operating) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.add_account))
                        }
                    }
                }
                error?.let { failure ->
                    item(key = "error", span = StaggeredGridItemSpan.FullLine) {
                        InlineErrorCard(
                            failure.loginMessageResource?.let { stringResource(it) }
                                ?: failure.message ?: stringResource(Res.string.account_operation_failed),
                        )
                    }
                }
                itemsIndexed(
                    ordered,
                    key = { _, account -> accountNicknameKey(account.userId, account.isDemo) },
                    span = { _, account ->
                        if (account.userId == currentId) StaggeredGridItemSpan.FullLine else StaggeredGridItemSpan.SingleLane
                    },
                ) { index, account ->
                    val nickname = nicknames[accountNicknameKey(account.userId, account.isDemo)]
                    val current = account.userId == currentId
                    SavedAccountCard(
                        account = account,
                        current = current,
                        compact = compact,
                        first = columns > 1 || index == 0 || ordered[index - 1].userId == currentId,
                        last = columns > 1 || index == ordered.lastIndex,
                        switching = switchingId == account.userId,
                        operating = operating,
                        nickname = nickname,
                        modifier = Modifier.animateItem(),
                        onSwitch = { viewModel.switchAccount(account.userId) },
                        onEditNickname = {
                            backStack.add(AccountNicknameRoute(account.userId, account.isDemo, nickname.orEmpty()))
                        },
                        onDelete = { backStack.add(AccountConfirmRoute(account.userId)) },
                    )
                }
                if (currentId != null) item(key = "logout", span = StaggeredGridItemSpan.FullLine) {
                    TextButton(
                        onClick = { backStack.add(AccountConfirmRoute()) },
                        enabled = !operating,
                        modifier = Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(Res.string.logout))
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedAccountCard(
    account: Account,
    current: Boolean,
    compact: Boolean,
    first: Boolean,
    last: Boolean,
    switching: Boolean,
    operating: Boolean,
    nickname: String?,
    onSwitch: () -> Unit,
    onEditNickname: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val top = if (first) 22.dp else 5.dp
    val bottom = if (last) 22.dp else 5.dp
    val services = stringResource(
        when (account.target) {
            LoginTarget.Both -> Res.string.academic_and_second_classroom
            LoginTarget.Academic -> Res.string.academic_affairs_system
            LoginTarget.SecondClassroom -> Res.string.extracurricular
        }
    )
    val title = nickname?.takeIf(String::isNotBlank) ?: account.userId
    var menu by remember(operating) { mutableStateOf(false) }
    Surface(
        modifier = modifier.fillMaxWidth().padding(bottom = if (current && !last) 12.dp else 0.dp),
        shape = if (current) MaterialTheme.shapes.extraLarge else RoundedCornerShape(top, top, bottom, bottom),
        color = if (current) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor = if (current) colors.onPrimaryContainer else colors.onSurface,
    ) {
        Row(
            modifier = Modifier
                .then(if (!current && !operating) Modifier.clickable(role = Role.Button, onClick = onSwitch) else Modifier)
                .padding(start = 16.dp, end = 6.dp, top = if (current) 20.dp else 12.dp, bottom = if (current) 20.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!compact && current) {
                Surface(shape = MaterialTheme.shapes.large, color = colors.primary) {
                    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Person, null, Modifier.size(30.dp))
                    }
                }
            } else if (!compact) {
                ExpressiveIconBadge(
                    icon = when (account.target) {
                        LoginTarget.Both -> Icons.Rounded.PersonOutline
                        LoginTarget.Academic -> Icons.Rounded.School
                        LoginTarget.SecondClassroom -> Icons.Rounded.Groups
                    },
                    variant = account.target.ordinal,
                    pressed = switching,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (current) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(Res.string.current_account), style = MaterialTheme.typography.labelLarge)
                }
                Text(title, style = if (current) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
                val detailColor = if (current) colors.onPrimaryContainer else colors.onSurfaceVariant
                if (title != account.userId) Text(account.userId, style = MaterialTheme.typography.bodyMedium, color = detailColor)
                Text(
                    services,
                    style = MaterialTheme.typography.bodySmall,
                    color = detailColor,
                )
            }
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (switching) PomLoadingIndicator(size = InlineLoadingIndicatorSize)
                else if (account.isDemo) IconButton(onClick = onEditNickname, enabled = !operating) {
                    Icon(Icons.Rounded.Edit, stringResource(Res.string.edit_account_nickname, title))
                } else IconButton(onClick = { menu = true }, enabled = !operating) {
                    Icon(Icons.Rounded.MoreVert, stringResource(Res.string.otp_account_actions, title))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.edit_nickname)) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = { menu = false; onEditNickname() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.delete_account), color = colors.error) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = colors.error) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountConfirmDialog(
    route: AccountConfirmRoute,
    viewModel: AccountViewModel = koinViewModel()
) {
    val language = LocalAppLanguage.current
    val backStack = LocalBackStack.current
    var operating by remember { mutableStateOf(false) }
    val snackbar = LocalSnackbarHostState.current
    val scope = LocalAppCoroutineScope.current ?: rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!operating) backStack.removeLastOrNull() },
        properties = DialogProperties(
            dismissOnBackPress = !operating,
            dismissOnClickOutside = !operating
        ),
        title = {
            Text(
                if (route.userId == null) stringResource(Res.string.logout) else stringResource(
                    Res.string.delete_account
                )
            )
        },
        text = {
            Column {
                Text(
                    if (route.userId == null) stringResource(Res.string.confirm_logout)
                    else stringResource(Res.string.confirm_delete_account, route.userId)
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !operating, onClick = {
                operating = true
                val onResult: (Throwable?) -> Unit = { failure ->
                    operating = false
                    backStack.removeLastOrNull()
                    if (failure != null) scope.launch {
                        val action =
                            if (route.userId == null) language.text(Res.string.logout_failed) else language.text(
                                Res.string.delete_failed
                            )
                        val detail = failure.loginMessageResource?.let { language.text(it) }
                            ?: failure.message ?: language.text(Res.string.please_retry)
                        snackbar.showSnackbar("$action：$detail")
                    }
                }
                if (route.userId == null) viewModel.logout(onResult) else viewModel.deleteAccount(
                    route.userId,
                    onResult
                )
            }) {
                Text(
                    if (operating) stringResource(Res.string.processing) else if (route.userId == null) stringResource(
                        Res.string.logout
                    ) else stringResource(Res.string.delete)
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = !operating,
                onClick = { backStack.removeLastOrNull() }) { Text(stringResource(Res.string.cancel)) }
        })
}
