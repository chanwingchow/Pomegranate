package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_program
import com.chow.pomegranate.academic_program_compare
import com.chow.pomegranate.academic_program_edit_filters
import com.chow.pomegranate.academic_program_end_compare
import com.chow.pomegranate.my_academic_program
import com.chow.pomegranate.no_degree_plan
import com.chow.pomegranate.other_academic_programs
import com.chow.pomegranate.refresh
import com.chow.pomegranate.ui.component.CachedAcademicTimestamp
import com.chow.pomegranate.ui.component.AcademicRefreshFeedback
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.DocumentWebView
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.NotLoggedInContent
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.component.PomPullToRefreshBox
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.component.StudyTabs
import com.chow.pomegranate.ui.component.ToolbarShadowElevation
import com.chow.pomegranate.ui.component.withoutBottom
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.LoginRoute
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object AcademicProgramRoute : NavKey

/** 兼容旧版恢复的导航栈。 */
@Serializable
data object AcademicProgramSearchRoute : NavKey

fun EntryProviderScope<NavKey>.academicProgramEntry() {
    entry<AcademicProgramRoute> { AcademicProgramScreen(initialPage = 0) }
    entry<AcademicProgramSearchRoute> { AcademicProgramScreen(initialPage = 1) }
}

@Composable
private fun AcademicProgramScreen(
    initialPage: Int,
    viewModel: AcademicProgramViewModel = koinViewModel(),
    searchViewModel: AcademicProgramSearchViewModel = koinViewModel(),
) {
    val backStack = LocalBackStack.current
    val ownState by viewModel.uiState.collectAsState()
    val searchState by searchViewModel.uiState.collectAsState()
    val refreshing by viewModel.isRefreshing.collectAsState()
    AcademicRefreshFeedback(viewModel.refreshFailures)
    AcademicRefreshFeedback(searchViewModel.refreshFailures)

    val pager = rememberPagerState(initialPage = initialPage) { 2 }
    val scope = rememberCoroutineScope()
    val myLabel = stringResource(Res.string.my_academic_program)
    val otherLabel = stringResource(Res.string.other_academic_programs)
    val searchResult = searchState as? AcademicProgramSearchUiState.Result
    val queried = searchResult?.program as? AcademicProgramUiState.Success
    val saved = ownState as? AcademicProgramUiState.Success
    val hasTwoPrograms = saved?.html?.isNotBlank() == true && queried?.html?.isNotBlank() == true
    var compareRequested by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(pager.settledPage, searchViewModel) {
        if (pager.settledPage == 1) searchViewModel.open()
    }
    LaunchedEffect(hasTwoPrograms) {
        if (!hasTwoPrograms) compareRequested = false
    }

    // Reuse each reader when moving it between the pager and the comparison.
    val ownPage = remember(viewModel, backStack) {
        movableContentOf<AcademicProgramUiState, Boolean, Boolean, PaddingValues> { state, isRefreshing, allowPull, padding ->
            OwnAcademicProgramPage(
                state, isRefreshing, allowPull, padding, viewModel::refresh, onLogin = { backStack.add(LoginRoute) },
            )
        }
    }
    val otherPage = remember(searchViewModel, backStack) {
        movableContentOf<AcademicProgramSearchUiState, Boolean, PaddingValues> { state, showFilters, padding ->
            AcademicProgramSearchPage(state, searchViewModel, showFilters, padding, onLogin = { backStack.add(LoginRoute) })
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val canCompare = hasTwoPrograms && maxWidth >= 720.dp * fontScale
        val comparing = canCompare && compareRequested
        val otherSelected = pager.currentPage == 1
        val searchPending = searchState is AcademicProgramSearchUiState.Loading ||
            (searchState as? AcademicProgramSearchUiState.Filters)?.loadingMajors == true ||
            searchResult?.program == AcademicProgramUiState.Loading || searchResult?.refreshing == true
        val ownPending = refreshing || ownState == AcademicProgramUiState.Loading
        val busy = when {
            comparing -> ownPending || searchPending
            otherSelected -> searchPending
            else -> ownPending
        }
        val refreshingVisiblePlan = when {
            comparing -> refreshing || searchResult?.refreshing == true
            otherSelected -> searchResult?.refreshing == true
            else -> refreshing
        }

        Scaffold(topBar = {
            PomTopAppBar(
                title = { Text(stringResource(Res.string.academic_program)) },
                navigationIcon = { BackIconButton(onClick = { backStack.removeLastOrNull() }) },
                shadowElevation = if (comparing) 0.dp else ToolbarShadowElevation,
                actions = {
                    if (comparing) {
                        TextButton(onClick = {
                            compareRequested = false
                            scope.launch { pager.scrollToPage(1) }
                        }) { Text(stringResource(Res.string.academic_program_edit_filters)) }
                    }
                    if (refreshingVisiblePlan) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            PomLoadingIndicator(size = 22.dp)
                        }
                    } else {
                        IconButton(
                            onClick = {
                                if (comparing || !otherSelected) viewModel.refresh()
                                if (comparing || otherSelected) searchViewModel.refresh()
                            },
                            enabled = !busy && if (otherSelected) searchState != AcademicProgramSearchUiState.NotLoggedIn
                            else ownState != AcademicProgramUiState.NotLoggedIn,
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(Res.string.refresh))
                        }
                    }
                    if (canCompare) {
                        TextButton(onClick = { compareRequested = !compareRequested }) {
                            Text(stringResource(
                                if (comparing) Res.string.academic_program_end_compare else Res.string.academic_program_compare,
                            ))
                        }
                    }
                },
                footer = {
                    if (!comparing) {
                        StudyTabs(
                            labels = listOf(myLabel, otherLabel),
                            selected = pager.currentPage,
                            onSelect = { scope.launch { pager.scrollToPage(it) } },
                        )
                    }
                    if (comparing || pager.currentPage == 0) {
                        CachedAcademicTimestamp(saved?.cachedAtMillis, updating = saved?.updating == true, manualRefresh = refreshing)
                    }
                },
            )
        }) { padding ->
            val viewportPadding = padding.withoutBottom()
            val viewport = Modifier.fillMaxSize().padding(viewportPadding).consumeWindowInsets(viewportPadding)
            val readerPadding = PaddingValues(bottom = padding.calculateBottomPadding())
            if (comparing) {
                Row(viewport) {
                    AcademicProgramComparisonPane(myLabel, Modifier.weight(1f)) {
                        ownPage(ownState, refreshing, false, readerPadding)
                    }
                    VerticalDivider(Modifier.fillMaxHeight())
                    AcademicProgramComparisonPane(otherLabel, Modifier.weight(1f)) {
                        otherPage(searchState, false, readerPadding)
                    }
                }
            } else {
                HorizontalPager(
                    state = pager,
                    modifier = viewport,
                    beyondViewportPageCount = 1,
                    userScrollEnabled = false,
                ) { page ->
                    if (page == 0) ownPage(ownState, refreshing, true, readerPadding)
                    else otherPage(searchState, true, readerPadding)
                }
            }
        }
    }
}

@Composable
private fun AcademicProgramComparisonPane(
    label: String,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxHeight()) {
        Text(label, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
        Box(Modifier.weight(1f).fillMaxSize()) { content() }
    }
}

@Composable
private fun OwnAcademicProgramPage(
    state: AcademicProgramUiState,
    refreshing: Boolean,
    allowPullToRefresh: Boolean,
    contentPadding: PaddingValues,
    onRefresh: () -> Unit,
    onLogin: () -> Unit,
) {
    PomPullToRefreshBox(
        isRefreshing = refreshing && allowPullToRefresh && state is AcademicProgramUiState.Success,
        onRefresh = onRefresh,
        enabled = allowPullToRefresh && state is AcademicProgramUiState.Success,
    ) {
        when (state) {
            AcademicProgramUiState.Loading -> LoadingContent(contentPadding = contentPadding)
            AcademicProgramUiState.NotLoggedIn -> NotLoggedInContent(onLogin = onLogin, contentPadding = contentPadding)
            is AcademicProgramUiState.Error -> ErrorContent(throwable = state.throwable, contentPadding = contentPadding)
            is AcademicProgramUiState.Success -> AcademicProgramDocument(html = state.html, contentPadding = contentPadding)
        }
    }
}

@Composable
internal fun AcademicProgramDocument(
    html: String,
    contentPadding: PaddingValues,
    title: String = "",
    subtitle: String = "",
    onScroll: ((Int) -> Unit)? = null,
) {
    val uriHandler = LocalUriHandler.current
    Box(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.TopCenter) {
        if (html.isBlank()) {
            EmptyContent(message = stringResource(Res.string.no_degree_plan), contentPadding = contentPadding)
        } else {
            DocumentWebView(
                html = html,
                onOpenLink = { runCatching { uriHandler.openUri(it) } },
                modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
                title = title,
                subtitle = subtitle,
                showBackToTop = true,
                useAcademicProgramLayout = true,
                contentPadding = contentPadding,
                onScroll = onScroll,
            )
        }
    }
}
