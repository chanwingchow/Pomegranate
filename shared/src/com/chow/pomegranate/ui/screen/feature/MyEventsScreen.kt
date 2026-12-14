package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.ended
import com.chow.pomegranate.event_not_started
import com.chow.pomegranate.event_registered
import com.chow.pomegranate.in_progress
import com.chow.pomegranate.no_events_with_status
import com.chow.pomegranate.load_failed_retry
import com.chow.pomegranate.service.extracurricular.api.EVENT_PAGE_SIZE
import com.chow.pomegranate.ui.component.InlineLoadingIndicatorSize
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.repository.StudyCatalogRepository
import com.chow.pomegranate.service.extracurricular.model.EventState
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.StudyRecord
import com.chow.pomegranate.ui.component.StudyRecordCard
import com.chow.pomegranate.ui.component.openAdaptiveStudyDetail
import com.chow.pomegranate.ui.component.studyDetailRoute
import com.chow.pomegranate.ui.component.ToolbarContentSpacing
import com.chow.pomegranate.ui.navigation.LocalBackStack
import kotlinx.coroutines.CancellationException
import androidx.paging.LoadState
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.chow.pomegranate.no_matching_records
import com.chow.pomegranate.ui.component.LocalClassroomReplacements
import com.chow.pomegranate.ui.component.LoadingContent
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** 旧版本从独立入口打开时，恢复到第二课堂的同一标签页。 */
@Serializable
internal data object MyEventsRoute : NavKey

private val eventFilters = listOf(
    EventState.Enrolled to Res.string.event_registered,
    EventState.PendingStart to Res.string.event_not_started,
    EventState.Ongoing to Res.string.in_progress,
    EventState.Finished to Res.string.ended,
)

@Composable
internal fun MyEventsContent(
    gridState: LazyGridState,
    refreshToken: Int,
    query: String,
    onRefresh: () -> Unit,
    bottomPadding: Dp,
    cacheStatus: MutableState<QueryCacheStatus>,
) {
    val repository = koinInject<StudyCatalogRepository>()
    val backStack = LocalBackStack.current
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val (state, label) = eventFilters[selected]
    Column(Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(eventFilters) { index, (_, text) ->
                FilterChip(
                    selected = selected == index,
                    onClick = {
                        if (selected != index) {
                            gridState.requestScrollToItem(0)
                            selected = index
                            if (backStack.lastOrNull()
                                    .studyDetailRoute()?.eventId != null
                            ) backStack.removeLastOrNull()
                        }
                    },
                    label = { Text(stringResource(text)) },
                    leadingIcon = if (selected == index) ({
                        Icon(
                            Icons.Rounded.Check,
                            null,
                            Modifier.size(18.dp)
                        )
                    }) else null,
                )
            }
        }
        Box(Modifier.fillMaxSize()) {
            AcademicQueryContent(
                state, secondClassroom = true, refreshToken = refreshToken, onRefresh = onRefresh,
                snapshot = AcademicQuerySnapshot("my_events:${state.name}", ListSerializer(StudyRecord.serializer())),
                cacheStatus = cacheStatus,
                load = { repository.myEvents(state) },
            ) { firstPage ->
                // AcademicQueryContent 按账号和筛选条件隔离，刷新后不再展示上次翻页的结果。
                key(firstPage, refreshToken, query) {
                    MyEventsList(firstPage, state, label, gridState, bottomPadding, repository, query)
                }
            }
        }
    }
}

@Composable
private fun MyEventsList(
    firstPage: List<StudyRecord>,
    state: EventState,
    label: org.jetbrains.compose.resources.StringResource,
    gridState: LazyGridState,
    bottomPadding: Dp,
    repository: StudyCatalogRepository,
    query: String,
) {
    val backStack = LocalBackStack.current
    val rules = LocalClassroomReplacements.current
    val flow = remember(firstPage, state, rules, query) {
        Pager(PagingConfig(pageSize = EVENT_PAGE_SIZE, initialLoadSize = EVENT_PAGE_SIZE, enablePlaceholders = false, prefetchDistance = 4)) {
            MyEventsSource(
                firstPage, query,
                matches = { it.matchesStudyKeyword(query.trim(), rules) },
                fetch = { repository.myEvents(state, it) },
            )
        }.flow
    }
    val records = flow.collectAsLazyPagingItems()
    val refresh = records.loadState.refresh
    if (records.itemCount == 0 && refresh is LoadState.Loading) LoadingContent()
    else if (records.itemCount == 0 && refresh is LoadState.Error) {
        TextButton(onClick = records::retry) { Text(stringResource(Res.string.load_failed_retry)) }
    } else if (records.itemCount == 0) {
        EmptyContent(
            message = if (query.isNotBlank()) stringResource(Res.string.no_matching_records)
            else stringResource(Res.string.no_events_with_status, stringResource(label)),
        )
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(
                    300.dp * LocalDensity.current.fontScale.coerceAtLeast(
                        1f
                    )
                ),
                modifier = Modifier.widthIn(max = 1100.dp).fillMaxSize(),
                state = gridState,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = ToolbarContentSpacing,
                    bottom = 16.dp + bottomPadding
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(records.itemCount, key = records.itemKey { it.id }) { index ->
                    val record = records[index] ?: return@items
                    val icon = record.secondClassroomCategoryIcon() ?: Icons.Rounded.Groups
                    StudyRecordCard(record, icon, index) {
                        backStack.openAdaptiveStudyDetail(record.detail)
                    }
                }
                if (records.loadState.append !is LoadState.NotLoading) item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (records.loadState.append is LoadState.Error) TextButton(onClick = records::retry) {
                            Text(stringResource(Res.string.load_failed_retry))
                        } else PomLoadingIndicator(size = InlineLoadingIndicatorSize)
                    }
                }
            }
        }
    }
}

/** 保留第一屏离线快照，其余页按状态、关键词加载。匹配为空时继续直到出现结果或到达末页。 */
internal class MyEventsSource(
    private val firstPage: List<StudyRecord>,
    private val query: String,
    private val matches: (StudyRecord) -> Boolean,
    private val fetch: suspend (Int) -> List<StudyRecord>,
) : PagingSource<Int, StudyRecord>() {
    private val seen = mutableSetOf<String>()
    override fun getRefreshKey(state: PagingState<Int, StudyRecord>): Int? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, StudyRecord> {
        var page = params.key ?: 1
        val scanned = mutableSetOf<String>()
        try {
            if (page == 1 && query.isNotBlank()) delay(350)
            while (true) {
                val batch = if (page == 1) firstPage else fetch(page)
                val items = batch.distinctBy { it.id }.filter { it.id !in seen && scanned.add(it.id) }
                val result = if (query.isBlank()) items else items.filter(matches)
                val more = batch.size == EVENT_PAGE_SIZE && items.isNotEmpty()
                if (result.isNotEmpty() || !more) {
                    seen.addAll(scanned)
                    return LoadResult.Page(result, null, (page + 1).takeIf { more })
                }
                page++
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return LoadResult.Error(error)
        }
    }
}
