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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.service.academic.affairs.model.AcademicAlertItem
import com.chow.pomegranate.service.academic.affairs.model.AcademicAlertLevel
import com.chow.pomegranate.ui.component.BackToTopButton
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.InlineLoadingIndicatorSize
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.NotLoggedInContent
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.component.PomPullToRefreshBox
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.LoginRoute
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object AcademicAlertRoute : NavKey

@Composable
internal fun AcademicAlertScreen(viewModel: AcademicAlertViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsState()
    val gridState = rememberLazyGridState()
    val backStack = LocalBackStack.current
    val snackbar = LocalSnackbarHostState.current
    val page = state.page
    val filteredItems = state.filteredItems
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
            AcademicAlertLoad.Refresh -> "刷新失败，已保留当前预警"
            AcademicAlertLoad.NextPage -> "加载失败，请稍后重试。"
        }
        if (snackbar.showSnackbar(message, actionLabel = "重试") == SnackbarResult.ActionPerformed) {
            if (load == AcademicAlertLoad.Refresh) viewModel.refresh() else viewModel.retryLoadMore()
        }
    }

    AcademicQueryScaffold(title = "学业预警", filters = {
        if (page != null) AcademicAlertFilters(
            state = state,
            semesterMenuExpanded = semesterMenuExpanded,
            onSemesterMenuExpandedChange = { semesterMenuExpanded = it },
            onFilterChange = setFilter,
            onRetry = viewModel::retryLoadMore,
        )
    }, actions = {
        IconButton(onClick = viewModel::refresh, enabled = loading != AcademicAlertLoad.Initial && loading != AcademicAlertLoad.Refresh) {
            Icon(Icons.Rounded.Refresh, "刷新")
        }
    }, floatingActionButton = { BackToTopButton(gridState) }) {
        PomPullToRefreshBox(loading == AcademicAlertLoad.Refresh, viewModel::refresh, enabled = page != null) {
            when {
                state.notLoggedIn -> NotLoggedInContent(onLogin = { backStack.add(LoginRoute) })
                page == null && error != null -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    ErrorContent(error.cause, Modifier.weight(1f))
                    TextButton(onClick = viewModel::refresh) { Text("重试") }
                }
                page == null -> LoadingContent()
                filteredItems.isEmpty() && !state.hasMorePages ->
                    EmptyContent(message = if (state.filter.isActive) "没有符合筛选条件的预警" else "暂无学业预警")
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(300.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
                    modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 1100.dp).fillMaxSize(),
                    state = gridState,
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(filteredItems) { AcademicAlertCard(it) }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            when {
                                loading == AcademicAlertLoad.NextPage -> Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PomLoadingIndicator(size = InlineLoadingIndicatorSize)
                                    if (state.filter.isActive && filteredItems.isEmpty()) Text("正在查找符合条件的预警…")
                                }
                                error?.load == AcademicAlertLoad.NextPage -> TextButton(onClick = viewModel::retryLoadMore) {
                                    Text("加载失败，点击重试")
                                }
                                else -> Text(
                                    if (state.hasMorePages) "继续上拉加载更多"
                                    else if (state.filter.isActive) "已显示全部 ${filteredItems.size} 条匹配预警"
                                    else "已显示全部 ${filteredItems.size} 条预警",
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
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Box {
                AssistChip(
                    onClick = { onSemesterMenuExpandedChange(true) },
                    label = { Text(state.filter.semester?.toString() ?: "全部学期") },
                    trailingIcon = { Icon(Icons.Rounded.ExpandMore, "按学期筛选") },
                )
                DropdownMenu(semesterMenuExpanded, onDismissRequest = { onSemesterMenuExpandedChange(false) }) {
                    for (semester in listOf(null) + semesters) {
                        DropdownMenuItem(
                            text = { Text(semester?.toString() ?: "全部学期") },
                            onClick = {
                                onSemesterMenuExpandedChange(false)
                                onFilterChange(state.filter.copy(semester = semester))
                            },
                            trailingIcon = if (state.filter.semester == semester) ({ Icon(Icons.Rounded.Check, null) }) else null,
                        )
                    }
                    if (state.hasMorePages) {
                        if (state.error?.load == AcademicAlertLoad.NextPage) {
                            DropdownMenuItem(text = { Text("学期加载失败，重试") }, onClick = onRetry)
                        } else {
                            DropdownMenuItem(text = { Text("正在查找更多学期…") }, onClick = {}, enabled = false)
                        }
                    }
                }
            }
        }
        items(listOf(null) + AcademicAlertLevel.entries) { level ->
            FilterChip(
                selected = state.filter.level == level,
                onClick = { onFilterChange(state.filter.copy(level = level)) },
                label = { Text(level?.label ?: "全部等级") },
            )
        }
    }
}

private val AcademicAlertLevel.label: String
    get() = when (this) {
        AcademicAlertLevel.High -> "红色预警"
        AcademicAlertLevel.Medium -> "黄色预警"
        AcademicAlertLevel.Low -> "蓝色预警"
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
                Surface(shape = MaterialTheme.shapes.small, color = container, contentColor = foreground) {
                    Text(item.level.label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                }
                Text("${item.semester}", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Text(item.description.ifBlank { "学业预警" }, style = MaterialTheme.typography.titleMedium)
            if (item.actualValue.isNotBlank()) {
                Text("实际值：${item.actualValue}", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}
