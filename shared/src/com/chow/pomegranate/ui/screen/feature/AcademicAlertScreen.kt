package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_alert
import com.chow.pomegranate.academic_alert_blue
import com.chow.pomegranate.academic_alert_red
import com.chow.pomegranate.academic_alert_refresh_failed
import com.chow.pomegranate.academic_alert_yellow
import com.chow.pomegranate.actual_value
import com.chow.pomegranate.all_alert_levels
import com.chow.pomegranate.all_alerts_shown
import com.chow.pomegranate.all_matching_alerts_shown
import com.chow.pomegranate.all_semesters
import com.chow.pomegranate.filter_by_semester
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.load_failed
import com.chow.pomegranate.load_failed_retry
import com.chow.pomegranate.no_academic_alerts
import com.chow.pomegranate.no_matching_academic_alerts
import com.chow.pomegranate.pull_up_to_load_more
import com.chow.pomegranate.refresh
import com.chow.pomegranate.retry
import com.chow.pomegranate.searching_matching_alerts
import com.chow.pomegranate.searching_more_semesters
import com.chow.pomegranate.semester_load_failed
import com.chow.pomegranate.service.academic.affairs.model.AcademicAlertItem
import com.chow.pomegranate.service.academic.affairs.model.AcademicAlertLevel
import com.chow.pomegranate.ui.component.AnimatedCardGrid
import com.chow.pomegranate.ui.component.AnimatedLazyRow
import com.chow.pomegranate.ui.component.BackToTopButton
import com.chow.pomegranate.ui.component.CachedAcademicTimestamp
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.InlineLoadingIndicatorSize
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.NotLoggedInContent
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.component.PomPullToRefreshBox
import com.chow.pomegranate.ui.component.ToolbarContentSpacing
import com.chow.pomegranate.ui.component.occurrenceKeys
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.LoginRoute
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object AcademicAlertRoute : NavKey

@Composable
internal fun AcademicAlertScreen(viewModel: AcademicAlertViewModel = koinViewModel()) {
    val language = LocalAppLanguage.current
    val state by viewModel.uiState.collectAsState()
    val gridState = rememberLazyGridState()
    val backStack = LocalBackStack.current
    val snackbar = LocalSnackbarHostState.current
    val page = state.page
    val filteredItems = state.filteredItems
    val alertKeys = remember(filteredItems) {
        filteredItems.occurrenceKeys { "${it.semester}:${it.level}:${it.description}" }
    }
    val loading = state.loading
    val error = state.error
    var appliedRefreshes by rememberSaveable { mutableIntStateOf(state.successfulRefreshes) }
    var semesterMenuExpanded by rememberSaveable { mutableStateOf(false) }
    val setFilter: (AcademicAlertFilter) -> Unit = { filter ->
        if (filter != state.filter) {
            gridState.requestScrollToItem(0)
            viewModel.setFilter(filter)
        }
    }

    LaunchedEffect(state.successfulRefreshes) {
        if (appliedRefreshes != state.successfulRefreshes) {
            gridState.requestScrollToItem(0)
            appliedRefreshes = state.successfulRefreshes
        }
    }
    LaunchedEffect(page?.pageIndex, state.canLoadMore) {
        if (!state.canLoadMore) return@LaunchedEffect
        snapshotFlow {
            val layout = gridState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible >= 0 && lastVisible >= layout.totalItemsCount - 3
        }.collect { nearEnd -> if (nearEnd) viewModel.loadMore() }
    }
    LaunchedEffect(semesterMenuExpanded, page?.pageIndex, state.canLoadMore) {
        if (semesterMenuExpanded && state.canLoadMore) viewModel.loadMore()
    }
    LaunchedEffect(error) {
        val load = error?.load ?: return@LaunchedEffect
        val message = when (load) {
            AcademicAlertLoad.Initial -> return@LaunchedEffect
            AcademicAlertLoad.Refresh -> language.text(Res.string.academic_alert_refresh_failed)
            AcademicAlertLoad.NextPage -> language.text(Res.string.load_failed)
        }
        if (snackbar.showSnackbar(
                message,
                actionLabel = language.text(Res.string.retry)
            ) == SnackbarResult.ActionPerformed
        ) {
            if (load == AcademicAlertLoad.Refresh) viewModel.refresh() else viewModel.retryLoadMore()
        }
    }

    AcademicQueryScaffold(title = stringResource(Res.string.academic_alert), filters = {
        if (page != null) AcademicAlertFilters(
            state = state,
            semesterMenuExpanded = semesterMenuExpanded,
            onSemesterMenuExpandedChange = { semesterMenuExpanded = it },
            onFilterChange = setFilter,
            onRetry = viewModel::retryLoadMore,
        )
        CachedAcademicTimestamp(
            state.cachedAtMillis,
            updating = loading == AcademicAlertLoad.Initial,
            manualRefresh = loading == AcademicAlertLoad.Refresh,
        )
    }, actions = {
        IconButton(
            onClick = viewModel::refresh,
            enabled = loading != AcademicAlertLoad.Initial && loading != AcademicAlertLoad.Refresh
        ) {
            Icon(Icons.Rounded.Refresh, stringResource(Res.string.refresh))
        }
    }, floatingActionButton = { BackToTopButton(gridState) }) {
        PomPullToRefreshBox(
            loading == AcademicAlertLoad.Refresh,
            viewModel::refresh,
            enabled = page != null
        ) {
            when {
                state.notLoggedIn -> NotLoggedInContent(onLogin = { backStack.add(LoginRoute) })
                page == null && error != null -> Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ErrorContent(error.cause, Modifier.weight(1f))
                    TextButton(onClick = viewModel::refresh) { Text(stringResource(Res.string.retry)) }
                }

                page == null -> LoadingContent()
                filteredItems.isEmpty() && !state.hasMorePages ->
                    EmptyContent(
                        message = if (state.filter.isActive) stringResource(Res.string.no_matching_academic_alerts) else stringResource(
                            Res.string.no_academic_alerts
                        )
                    )

                else -> AnimatedCardGrid(
                    minWidth = 300.dp * LocalDensity.current.fontScale.coerceAtLeast(1f),
                    modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 1100.dp).fillMaxSize(),
                    state = gridState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = ToolbarContentSpacing, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    gap = 12.dp,
                ) {
                    items(filteredItems.size, key = alertKeys::get) { AcademicAlertCard(filteredItems[it]) }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            Modifier.fillMaxWidth().padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                loading == AcademicAlertLoad.NextPage -> Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PomLoadingIndicator(size = InlineLoadingIndicatorSize)
                                    if (state.filter.isActive && filteredItems.isEmpty()) Text(
                                        stringResource(Res.string.searching_matching_alerts)
                                    )
                                }

                                error?.load == AcademicAlertLoad.NextPage -> TextButton(onClick = viewModel::retryLoadMore) {
                                    Text(stringResource(Res.string.load_failed_retry))
                                }

                                else -> Text(
                                    if (state.hasMorePages) stringResource(Res.string.pull_up_to_load_more)
                                    else if (state.filter.isActive) stringResource(
                                        Res.string.all_matching_alerts_shown,
                                        filteredItems.size
                                    )
                                    else stringResource(
                                        Res.string.all_alerts_shown,
                                        filteredItems.size
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AcademicAlertFilters(
    state: AcademicAlertUiState,
    semesterMenuExpanded: Boolean,
    onSemesterMenuExpandedChange: (Boolean) -> Unit,
    onFilterChange: (AcademicAlertFilter) -> Unit,
    onRetry: () -> Unit,
) {
    val semesters = state.page?.items.orEmpty().map { it.semester }.distinct().sortedDescending()
    AnimatedLazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Box {
                AssistChip(
                    onClick = { onSemesterMenuExpandedChange(true) },
                    label = {
                        Text(
                            state.filter.semester?.toString()
                                ?: stringResource(Res.string.all_semesters)
                        )
                    },
                    trailingIcon = {
                        Icon(
                            Icons.Rounded.ExpandMore,
                            stringResource(Res.string.filter_by_semester)
                        )
                    },
                )
                DropdownMenu(
                    semesterMenuExpanded,
                    onDismissRequest = { onSemesterMenuExpandedChange(false) }) {
                    for (semester in listOf(null) + semesters) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    semester?.toString() ?: stringResource(Res.string.all_semesters)
                                )
                            },
                            onClick = {
                                onSemesterMenuExpandedChange(false)
                                onFilterChange(state.filter.copy(semester = semester))
                            },
                            trailingIcon = if (state.filter.semester == semester) ({
                                Icon(
                                    Icons.Rounded.Check,
                                    null
                                )
                            }) else null,
                        )
                    }
                    if (state.hasMorePages) {
                        if (state.error?.load == AcademicAlertLoad.NextPage) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.semester_load_failed)) },
                                onClick = onRetry
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.searching_more_semesters)) },
                                onClick = {},
                                enabled = false
                            )
                        }
                    }
                }
            }
        }
        items(listOf(null) + AcademicAlertLevel.entries, key = { it?.name ?: "all" }) { level ->
            FilterChip(
                selected = state.filter.level == level,
                onClick = { onFilterChange(state.filter.copy(level = level)) },
                label = { Text(stringResource(level?.label ?: Res.string.all_alert_levels)) },
            )
        }
    }
}

private val AcademicAlertLevel.label: StringResource
    get() = when (this) {
        AcademicAlertLevel.High -> Res.string.academic_alert_red
        AcademicAlertLevel.Medium -> Res.string.academic_alert_yellow
        AcademicAlertLevel.Low -> Res.string.academic_alert_blue
    }

@Composable
private fun AcademicAlertCard(item: AcademicAlertItem) {
    val colors = MaterialTheme.colorScheme
    val (container, foreground) = when (item.level) {
        AcademicAlertLevel.High -> colors.errorContainer to colors.onErrorContainer
        AcademicAlertLevel.Medium -> colors.tertiaryContainer to colors.onTertiaryContainer
        AcademicAlertLevel.Low -> colors.secondaryContainer to colors.onSecondaryContainer
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
        border = BorderStroke(0.5.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = container,
                    contentColor = foreground
                ) {
                    Text(
                        stringResource(item.level.label),
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Text(
                    "${item.semester}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            }
            Text(
                item.description.ifBlank { stringResource(Res.string.academic_alert) },
                style = MaterialTheme.typography.titleMedium
            )
            if (item.actualValue.isNotBlank()) {
                Text(
                    stringResource(Res.string.actual_value, item.actualValue),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}
