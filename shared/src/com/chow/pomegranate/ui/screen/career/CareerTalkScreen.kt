package com.chow.pomegranate.ui.screen.career

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.twotone.Campaign
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.career_talk_cancelled
import com.chow.pomegranate.career_talk_search
import com.chow.pomegranate.career_talks
import com.chow.pomegranate.career_talks_empty
import com.chow.pomegranate.career_talks_off_campus
import com.chow.pomegranate.career_talks_on_campus
import com.chow.pomegranate.ended
import com.chow.pomegranate.event_not_started
import com.chow.pomegranate.in_progress
import com.chow.pomegranate.load_failed
import com.chow.pomegranate.notice_filter_all
import com.chow.pomegranate.numeric_full_date
import com.chow.pomegranate.refresh
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.career.CareerTalk
import com.chow.pomegranate.service.career.CareerTalkCampus
import com.chow.pomegranate.service.career.CareerTalkSchedule
import com.chow.pomegranate.service.career.CareerTalkStatus
import com.chow.pomegranate.ui.component.AnimatedLazyColumn
import com.chow.pomegranate.ui.component.AnimatedLazyRow
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.BackToTopButton
import com.chow.pomegranate.ui.component.ExpressiveActionCard
import com.chow.pomegranate.ui.component.ExpressiveIconBadge
import com.chow.pomegranate.ui.component.InlineLoadingIndicatorSize
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.component.PomPullToRefreshBox
import com.chow.pomegranate.ui.component.PomSearchBar
import com.chow.pomegranate.ui.component.PomSearchTopBar
import com.chow.pomegranate.ui.component.StudyDetailPlaceholder
import com.chow.pomegranate.ui.component.StudyTabs
import com.chow.pomegranate.ui.component.classroomText
import com.chow.pomegranate.ui.navigation.AlertDialogSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.navigation.popDestination
import kotlinx.datetime.number
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
internal data object CareerTalkRoute : NavKey

@Serializable
internal data class CareerTalkDetailRoute(val id: Long, val title: String) : NavKey

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun EntryProviderScope<NavKey>.careerTalkEntries() {
    entry<CareerTalkRoute>(
        metadata = ListDetailSceneStrategy.listPane(
            sceneKey = "careerTalks",
            detailPlaceholder = { StudyDetailPlaceholder() },
        ),
    ) { CareerTalkScreen() }
    entry<CareerTalkDetailRoute>(
        metadata = ListDetailSceneStrategy.detailPane(sceneKey = "careerTalks"),
    ) { CareerTalkDetailScreen(it) }
    entry<CareerTalkImageRoute>(metadata = AlertDialogSceneStrategy.contentOverlay()) { CareerTalkImagePreview(it) }
}

@Composable
private fun CareerTalkScreen(viewModel: CareerTalkViewModel = koinViewModel()) {
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        CareerTalkList(viewModel, compactHeight = maxHeight < 400.dp)
    }
}

@Composable
private fun CareerTalkList(viewModel: CareerTalkViewModel, compactHeight: Boolean) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val backStack = LocalBackStack.current
    val selection = backStack.lastOrNull() as? CareerTalkDetailRoute
    val focusManager = LocalFocusManager.current

    val filters: @Composable () -> Unit = {
        CareerTalkFilters(
            state = state,
            showDivider = !compactHeight,
            onCampusSelected = { campus ->
                if (campus != state.campus) listState.requestScrollToItem(0)
                viewModel.selectCampus(campus)
            },
            onStatusSelected = { status ->
                if (status != state.status) listState.requestScrollToItem(0)
                viewModel.selectStatus(status)
            },
        )
    }
    LaunchedEffect(listState, state.nextPage, state.isLoading, state.failedPage) {
        if (state.nextPage == null || state.isLoading || state.failedPage != null) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: return@snapshotFlow false
            lastVisible >= layout.totalItemsCount - 3
        }.collect { nearEnd -> if (nearEnd) viewModel.loadMore() }
    }

    Scaffold(
        topBar = {
            PomSearchTopBar(
                title = {
                    Text(stringResource(Res.string.career_talks), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = { BackIconButton(onClick = { backStack.popDestination() }) },
                actions = {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(Icons.Rounded.Refresh, stringResource(Res.string.refresh))
                    }
                },
                searchBar = {
                    PomSearchBar(
                        query = state.query,
                        onQueryChange = { query ->
                            if (query != state.query) listState.requestScrollToItem(0)
                            viewModel.updateQuery(query)
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        placeholder = stringResource(Res.string.career_talk_search),
                        onSearch = {
                            focusManager.clearFocus()
                            viewModel.refresh()
                        },
                    )
                },
                footer = filters.takeUnless { compactHeight },
            )
        },
        floatingActionButton = { BackToTopButton(listState) },
    ) { innerPadding ->
        PomPullToRefreshBox(
            isRefreshing = state.loadingPage == 1 && state.talks.isNotEmpty(),
            onRefresh = viewModel::refresh,
            contentPadding = innerPadding,
            enabled = !state.isLoading,
        ) {
            AnimatedLazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = innerPadding + PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (compactHeight) item(key = "filters") { filters() }
                items(state.talks, key = CareerTalk::id) { talk ->
                    CareerTalkCard(talk, selected = selection?.id == talk.id) {
                        if (selection?.id != talk.id) {
                            focusManager.clearFocus()
                            if (selection != null) backStack.removeAt(backStack.lastIndex)
                            backStack.add(CareerTalkDetailRoute(talk.id, talk.title))
                        }
                    }
                }
                if (state.talks.isEmpty()) item(key = "empty") {
                    val messageModifier = if (compactHeight) Modifier.fillMaxWidth().heightIn(min = 120.dp)
                    else Modifier.fillParentMaxSize()
                    Box(messageModifier, contentAlignment = Alignment.Center) {
                        when {
                            state.isLoading -> LoadingContent()
                            state.failedPage != null -> CareerTalkLoadError(viewModel::retry)
                            else -> Text(
                                stringResource(Res.string.career_talks_empty),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }
                } else {
                    if (state.failedPage != null) item(key = "error") {
                        CareerTalkLoadError(viewModel::retry, Modifier.fillMaxWidth().padding(12.dp))
                    }
                    if (state.isLoading && state.loadingPage != 1) item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            PomLoadingIndicator(size = InlineLoadingIndicatorSize)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CareerTalkFilters(
    state: CareerTalkUiState,
    showDivider: Boolean,
    onCampusSelected: (CareerTalkCampus) -> Unit,
    onStatusSelected: (CareerTalkStatus) -> Unit,
) {
    StudyTabs(
        labels = listOf(
            stringResource(Res.string.career_talks_on_campus),
            stringResource(Res.string.career_talks_off_campus),
        ),
        selected = state.campus.ordinal,
        showDivider = showDivider,
        onSelect = { onCampusSelected(CareerTalkCampus.entries[it]) },
    )
    AnimatedLazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(CareerTalkStatus.entries, key = { it.name }) { status ->
            val label = when (status) {
                CareerTalkStatus.All -> Res.string.notice_filter_all
                CareerTalkStatus.Upcoming -> Res.string.event_not_started
                CareerTalkStatus.InProgress -> Res.string.in_progress
                CareerTalkStatus.Ended -> Res.string.ended
            }
            FilterChip(
                selected = state.status == status,
                onClick = { onStatusSelected(status) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
private fun CareerTalkCard(talk: CareerTalk, selected: Boolean, onClick: () -> Unit) {
    ExpressiveActionCard(onClick = onClick, selected = selected) { pressed ->
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpressiveIconBadge(
                Icons.TwoTone.Campaign, talk.id.hashCode().and(Int.MAX_VALUE), pressed,
                Modifier.size(40.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    talk.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                CareerTalkMetadata(
                    talk.company.takeUnless { it == talk.title }.orEmpty(),
                    talk.schedule.displayText(),
                    if (talk.isOnCampus) classroomText(talk.location) else talk.location,
                )
                if (talk.cancelled) Text(
                    stringResource(Res.string.career_talk_cancelled),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
internal fun CareerTalkSchedule.displayText(): String {
    val date = date ?: return time
    val label = stringResource(
        Res.string.numeric_full_date, date.year.toString(), date.month.number.toString(), date.day.toString(),
    )
    return if (time.isBlank()) label else "$label $time"
}

@Composable
internal fun CareerTalkMetadata(vararg values: String) {
    values.filter(String::isNotBlank).forEach { value ->
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun CareerTalkLoadError(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(Res.string.load_failed), textAlign = TextAlign.Center)
        TextButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
    }
}
