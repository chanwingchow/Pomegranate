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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.result.ResultEffect
import com.chow.pomegranate.Res
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.loginMessageResource
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.refresh
import com.chow.pomegranate.refresh_failed
import com.chow.pomegranate.repository.DemoModeRepository
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.isLoggedInWithWait
import com.chow.pomegranate.session.isSecondClassroomLoggedInWithWait
import com.chow.pomegranate.switch_semester
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.NotLoggedInContent
import com.chow.pomegranate.ui.component.PomPullToRefreshBox
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.component.StudyTopBar
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.LoginRoute
import com.chow.pomegranate.ui.screen.login.SecondClassLoginRoute
import com.chow.pomegranate.utils.runSuspendCatching
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
internal fun AcademicQueryScaffold(
    title: String,
    filters: @Composable ColumnScope.() -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val backStack = LocalBackStack.current
    Scaffold(topBar = {
        StudyTopBar {
            PomTopAppBar(
                title = { Text(title) },
                shadowElevation = 0.dp,
                navigationIcon = { BackIconButton(onClick = { backStack.removeLastOrNull() }) },
                actions = actions,
            )
            filters()
        }
    }, floatingActionButton = floatingActionButton) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            content()
        }
    }
}

private sealed interface QueryResult<out T> {
    data object Loading : QueryResult<Nothing>
    data object NotLoggedIn : QueryResult<Nothing>
    data class Success<T>(val data: T) : QueryResult<T>
    data class Failure(val error: Throwable) : QueryResult<Nothing>
}

@Composable
internal fun <T : Any> AcademicQueryContent(
    request: Any?,
    secondClassroom: Boolean = false,
    refreshToken: Int = 0,
    onRefresh: (() -> Unit)? = null,
    load: suspend () -> T,
    content: @Composable (T) -> Unit,
) {
    val language = LocalAppLanguage.current
    val session = koinInject<SessionManager>()
    val userId by session.userId.collectAsState()
    val sessionState by (if (secondClassroom) session.secondClassroomState else session.state).collectAsState()
    val backStack = LocalBackStack.current
    val demoEnabled by koinInject<DemoModeRepository>().enabled.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    key(userId, sessionState, demoEnabled) {
        val cachedResults = remember { mutableMapOf<Any?, T>() }
        key(request) {
            var retry by remember { mutableIntStateOf(0) }
            var handledRefresh by remember { mutableIntStateOf(refreshToken) }
            var refreshing by remember { mutableStateOf(false) }
            var refreshFailure by remember { mutableStateOf<Throwable?>(null) }
            val initial =
                cachedResults[request]?.let { QueryResult.Success(it) } ?: QueryResult.Loading
            val result by produceState<QueryResult<T>>(initial, retry, refreshToken) {
                val cached = cachedResults[request]
                val requestedRefresh = handledRefresh != refreshToken
                handledRefresh = refreshToken
                if (cached != null && !requestedRefresh) return@produceState
                refreshFailure = null
                refreshing = cached != null
                if (cached == null) value = QueryResult.Loading
                try {
                    val response = runSuspendCatching {
                        val active =
                            if (secondClassroom) session.isSecondClassroomLoggedInWithWait() else session.isLoggedInWithWait()
                        if (!active) throw SessionExpiredException()
                        load()
                    }
                    response.fold(
                        onSuccess = { data ->
                            if (onRefresh != null) cachedResults[request] = data
                            value = QueryResult.Success(data)
                        },
                        onFailure = { error ->
                            when {
                                error is SessionExpiredException -> {
                                    cachedResults.clear()
                                    value = QueryResult.NotLoggedIn
                                }

                                cached != null -> refreshFailure = error
                                else -> value = QueryResult.Failure(error)
                            }
                        },
                    )
                } finally {
                    refreshing = false
                }
            }
            LaunchedEffect(refreshFailure) {
                refreshFailure?.let {
                    snackbar.showSnackbar(
                        it.loginMessageResource?.let { resource -> language.text(resource) }
                            ?: it.message ?: language.text(Res.string.refresh_failed)
                    )
                }
            }
            when (val current = result) {
                QueryResult.Loading -> LoadingContent()
                QueryResult.NotLoggedIn -> NotLoggedInContent(
                    onLogin = { backStack.add(if (secondClassroom) SecondClassLoginRoute else LoginRoute) },
                )

                is QueryResult.Failure -> Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ErrorContent(current.error, Modifier.weight(1f))
                    TextButton(onClick = { retry++ }) { Text(stringResource(Res.string.retry)) }
                }

                is QueryResult.Success -> if (onRefresh == null) content(current.data) else {
                    PomPullToRefreshBox(refreshing, onRefresh, enabled = !refreshing) {
                        Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) { content(current.data) }
                    }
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
internal fun AcademicSemesterChip(semester: Semester, onSelect: (Semester) -> Unit) {
    val backStack = LocalBackStack.current
    ResultEffect<SchoolSemesterSelection> { result -> onSelect(Semester.parse(result.semester)) }
    AssistChip(
        onClick = { backStack.add(SchoolSemesterRoute(semester.toString())) },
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
