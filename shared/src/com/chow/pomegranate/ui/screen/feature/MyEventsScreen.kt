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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.chow.pomegranate.repository.StudyCatalogRepository
import com.chow.pomegranate.service.extracurricular.model.EventState
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.StudyRecord
import com.chow.pomegranate.ui.component.StudyRecordCard
import com.chow.pomegranate.ui.component.openAdaptiveStudyDetail
import com.chow.pomegranate.ui.component.studyDetailRoute
import com.chow.pomegranate.ui.component.ToolbarContentSpacing
import com.chow.pomegranate.ui.navigation.LocalBackStack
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
    onRefresh: () -> Unit,
    bottomPadding: Dp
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
                showCacheTime = true,
                load = { repository.myEvents(state) },
            ) { records ->
                if (records.isEmpty()) {
                    EmptyContent(
                        message = stringResource(
                            Res.string.no_events_with_status,
                            stringResource(label)
                        )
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
                            itemsIndexed(
                                records,
                                key = { _, record -> record.id }) { index, record ->
                                val icon = record.secondClassroomCategoryIcon() ?: Icons.Rounded.Groups
                                StudyRecordCard(record, icon, index) {
                                    backStack.openAdaptiveStudyDetail(record.detail)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
