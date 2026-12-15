package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.result.ResultEffect
import com.chow.pomegranate.Res
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.loginMessageResource
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.refresh
import com.chow.pomegranate.refresh_failed
import com.chow.pomegranate.repository.AcademicSnapshotRepository
import com.chow.pomegranate.repository.LocalAcademicLoad
import com.chow.pomegranate.repository.loadLocalFirst
import com.chow.pomegranate.repository.SyncPolicy
import com.chow.pomegranate.repository.syncPolicy
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.isLoggedInWithWait
import com.chow.pomegranate.switch_semester
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.NotLoggedInContent
import com.chow.pomegranate.ui.component.PomPullToRefreshBox
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.component.withoutBottom
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.LoginRoute
import com.chow.pomegranate.ui.screen.login.SecondClassLoginRoute
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.serialization.KSerializer
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
internal fun AcademicQueryScaffold(
    title: String,
    filters: @Composable ColumnScope.() -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    scrollBehindNavigationBar: Boolean = false,
    content: @Composable (bottomInset: Dp) -> Unit,
) {
    val backStack = LocalBackStack.current
    Scaffold(topBar = {
        PomTopAppBar(
            title = { Text(title) },
            navigationIcon = { BackIconButton(onClick = { backStack.removeLastOrNull() }) },
            actions = actions,
            footer = filters,
        )
    }, floatingActionButton = floatingActionButton) { padding ->
        val viewport = if (scrollBehindNavigationBar) padding.withoutBottom() else padding
        Box(Modifier.fillMaxSize().padding(viewport), contentAlignment = Alignment.TopCenter) {
            content(if (scrollBehindNavigationBar) padding.calculateBottomPadding() else 0.dp)
        }
    }
}

internal data class QueryCacheStatus(val timestamp: Long? = null, val updating: Boolean = false)

internal data class AcademicQuerySnapshot<T>(val key: String, val serializer: KSerializer<T>)

@Composable
internal fun <T : Any> AcademicQueryContent(
    request: Any?,
    secondClassroom: Boolean = false,
    refreshToken: Int = 0,
    onRefresh: (() -> Unit)? = null,
    snapshot: AcademicQuerySnapshot<T>? = null,
    cacheStatus: MutableState<QueryCacheStatus>? = null,
    load: suspend () -> T,
    content: @Composable (T) -> Unit,
) {
    val language = LocalAppLanguage.current
    val session = koinInject<SessionManager>()
    val snapshots = koinInject<AcademicSnapshotRepository>()
    var accountChecked by remember(session) { mutableStateOf(false) }
    val account by produceState<LocalAccount?>(null, session) {
        session.localAccount.collect {
            value = it
            accountChecked = true
        }
    }
    val sessionState by session.state.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    key(accountChecked, account, request) {
        var retry by remember { mutableIntStateOf(0) }
        var handledRefresh by remember { mutableIntStateOf(refreshToken) }
        var updating by remember { mutableStateOf(false) }
        var refreshing by remember { mutableStateOf(false) }
        var refreshFailure by remember { mutableStateOf<Throwable?>(null) }
        val result by produceState<LocalAcademicLoad<T>?>(
            null, retry, refreshToken, sessionState.takeIf { snapshot == null },
        ) {
            val manual = handledRefresh != refreshToken || retry > 0
            handledRefresh = refreshToken
            refreshFailure = null
            refreshing = manual
            try {
                val owner = account
                when {
                    !accountChecked -> value = null
                    owner == null -> value = LocalAcademicLoad.NotLoggedIn
                    snapshot != null -> snapshots.loadLocalFirst(
                        session, owner, snapshot.key, snapshot.serializer, secondClassroom, manual = manual,
                        policy = (request as? Semester)?.syncPolicy(SyncPolicy.OnEntry) ?: SyncPolicy.OnEntry,
                        fetch = {
                            updating = !manual
                            load()
                        },
                    ).collect { next ->
                        if (value !is LocalAcademicLoad.Data || next is LocalAcademicLoad.Data) {
                            value = next
                        } else if (next is LocalAcademicLoad.Failure) {
                            refreshFailure = next.error
                        }
                        if (next is LocalAcademicLoad.Data) refreshFailure = null
                        if (next is LocalAcademicLoad.NotLoggedIn) {
                            refreshing = false
                            if (value is LocalAcademicLoad.Data) refreshFailure = SessionExpiredException()
                        }
                    }
                    else -> value = runSuspendCatching {
                        if (!session.isLoggedInWithWait(manual)) throw SessionExpiredException()
                        load()
                    }.fold(
                        onSuccess = { LocalAcademicLoad.Data(it) },
                        onFailure = {
                            if (it is SessionExpiredException) LocalAcademicLoad.NotLoggedIn
                            else LocalAcademicLoad.Failure(it)
                        },
                    )
                }
            } finally {
                updating = false
                refreshing = false
            }
        }
        if (cacheStatus != null) {
            val timestamp = if (refreshing) null else (result as? LocalAcademicLoad.Data)?.cachedAtMillis
            DisposableEffect(cacheStatus, timestamp, updating) {
                cacheStatus.value = QueryCacheStatus(timestamp, updating)
                onDispose { cacheStatus.value = QueryCacheStatus() }
            }
        }
        LaunchedEffect(refreshFailure) {
            refreshFailure?.let {
                snackbar.showSnackbar(
                    it.loginMessageResource?.let { resource -> language.text(resource) }
                        ?: language.text(Res.string.refresh_failed)
                )
            }
        }
        AcademicQueryResult(result, refreshing, onRefresh, { retry++ }, secondClassroom, content = content)
    }
}

@Composable
internal fun <T : Any> AcademicQueryResult(
    result: LocalAcademicLoad<T>?,
    refreshing: Boolean,
    onRefresh: (() -> Unit)?,
    onRetry: () -> Unit,
    secondClassroom: Boolean = false,
    bottomInset: Dp = 0.dp,
    content: @Composable (T) -> Unit,
) {
    val backStack = LocalBackStack.current
    when (val current = result) {
        null -> LoadingContent()
        LocalAcademicLoad.NotLoggedIn -> NotLoggedInContent(
            onLogin = { backStack.add(if (secondClassroom) SecondClassLoginRoute else LoginRoute) },
        )
        is LocalAcademicLoad.Failure -> Column(
            Modifier.fillMaxSize().padding(bottom = bottomInset),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ErrorContent(current.error, Modifier.weight(1f))
            TextButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
        }
        is LocalAcademicLoad.Data -> if (onRefresh == null) content(current.value) else {
            PomPullToRefreshBox(refreshing, onRefresh, enabled = !refreshing) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    content(current.value)
                }
            }
        }
    }
}

@Composable
internal fun AcademicRefreshAction(onRefresh: () -> Unit) {
    IconButton(onClick = onRefresh) {
        Icon(
            Icons.Rounded.Refresh,
            stringResource(Res.string.refresh)
        )
    }
}

@Composable
internal fun AcademicSemesterChip(
    semester: Semester,
    offline: List<Semester> = emptyList(),
    manageExemptions: Boolean = false,
    manageCalendars: Boolean = false,
    onSelect: (Semester) -> Unit,
) {
    val backStack = LocalBackStack.current
    ResultEffect<SchoolSemesterSelection> { result -> onSelect(Semester.parse(result.semester)) }
    AssistChip(
        onClick = {
            backStack.add(
                SchoolSemesterRoute(
                    semester.toString(), offline.map(Semester::toString),
                    manageExemptions = manageExemptions, manageCalendars = manageCalendars,
                )
            )
        },
        label = { Text(semester.toString()) },
        trailingIcon = {
            Icon(
                Icons.Rounded.ExpandMore,
                stringResource(Res.string.switch_semester)
            )
        },
    )
}

@Composable
internal fun AcademicQueryCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
