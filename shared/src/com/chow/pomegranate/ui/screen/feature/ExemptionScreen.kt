package com.chow.pomegranate.ui.screen.feature

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.application_date_value
import com.chow.pomegranate.application_reason_value
import com.chow.pomegranate.collapse_course_info
import com.chow.pomegranate.course_code_value
import com.chow.pomegranate.credit_hours_summary
import com.chow.pomegranate.exemption
import com.chow.pomegranate.exemption_deleted
import com.chow.pomegranate.exemption_search
import com.chow.pomegranate.expand_course_info
import com.chow.pomegranate.no_exemptions_this_semester
import com.chow.pomegranate.no_matching_records
import com.chow.pomegranate.repository.LocalAcademicLoad
import com.chow.pomegranate.service.academic.affairs.model.ExemptionItem
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.ui.component.AcademicRefreshFeedback
import com.chow.pomegranate.ui.component.AnimatedLazyColumn
import com.chow.pomegranate.ui.component.AnimatedLazyRow
import com.chow.pomegranate.ui.component.CachedAcademicTimestamp
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.StudySearch
import com.chow.pomegranate.ui.component.ToolbarContentSpacing
import com.chow.pomegranate.ui.component.occurrenceKeys
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object ExemptionRoute : NavKey

@Composable
internal fun ExemptionScreen(viewModel: ExemptionViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsState()
    AcademicRefreshFeedback(viewModel.refreshFailures)
    var selectedSemester by rememberSaveable { mutableStateOf(Semester.now().toString()) }
    val semester = Semester.parse(selectedSemester)
    LaunchedEffect(viewModel, semester) { viewModel.selectSemester(semester) }
    val data = state.result as? LocalAcademicLoad.Data
    var query by rememberSaveable(semester) { mutableStateOf("") }
    val listState = key(semester) { rememberLazyListState() }
    var selectedStatus by rememberSaveable(semester) { mutableStateOf<String?>(null) }
    val options = remember(data?.value) { data?.value?.items.orEmpty().map { it.statusKey() }.distinct() }
    LaunchedEffect(data, options, state.deleted) {
        if ((data != null || state.deleted) && selectedStatus !in options) selectedStatus = null
    }
    AcademicQueryScaffold(
        title = stringResource(Res.string.exemption),
        filters = {
            Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 760.dp).fillMaxWidth()) {
                StudySearch(
                    query,
                    {
                        query = it
                        listState.requestScrollToItem(0)
                    },
                    stringResource(Res.string.exemption_search),
                    Modifier.padding(horizontal = 16.dp).padding(top = 8.dp),
                )
                AnimatedLazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        AcademicSemesterChip(semester, manageExemptions = true) {
                            if (it == semester && state.deleted) viewModel.refresh()
                            selectedSemester = it.toString()
                        }
                    }
                    items(listOf(null) + options, key = { "status:$it" }) { status ->
                        FilterChip(
                            selected = selectedStatus == status,
                            onClick = {
                                selectedStatus = status
                                listState.requestScrollToItem(0)
                            },
                            label = { Text(exemptionStatusLabel(status)) },
                        )
                    }
                }
                key(semester) {
                    CachedAcademicTimestamp(data?.cachedAtMillis, state.updating, state.refreshing)
                }
            }
        },
        actions = { AcademicRefreshAction(viewModel::refresh) },
        scrollBehindNavigationBar = true,
    ) { bottomInset ->
        Box(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
            if (state.deleted) {
                EmptyContent(message = stringResource(Res.string.exemption_deleted))
                return@Box
            }
            AcademicQueryResult(
                state.result,
                refreshing = state.refreshing,
                onRefresh = viewModel::refresh,
                onRetry = viewModel::refresh,
                bottomInset = bottomInset,
            ) { exemption ->
                val labels = options.associateWith { exemptionStatusLabel(it) }
                val results = remember(exemption.items, query, selectedStatus, labels) {
                    exemption.items.filterExemptions(query, selectedStatus, labels)
                }
                if (exemption.items.isEmpty()) {
                    EmptyContent(message = stringResource(Res.string.no_exemptions_this_semester))
                } else if (results.isEmpty()) {
                    EmptyContent(message = stringResource(Res.string.no_matching_records))
                } else {
                    val keys = remember(results) {
                        results.occurrenceKeys { "${it.courseId}:${it.teacher}:${it.appliedDate}" }
                    }
                    AnimatedLazyColumn(
                        Modifier.widthIn(max = 760.dp).fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 16.dp, end = 16.dp,
                            top = ToolbarContentSpacing, bottom = 16.dp + bottomInset,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(results.size, key = keys::get) { index ->
                            ExemptionCard(results[index])
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExemptionCard(item: ExemptionItem) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = BorderStroke(0.5.dp, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.animateContentSize().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(item.courseName, Modifier.weight(1f), style = type.titleMedium)
                if (!item.status.isNullOrBlank()) {
                    ExemptionStatusBadge(item.statusKey())
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) Res.string.collapse_course_info else Res.string.expand_course_info
                    ),
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
            val summary = listOfNotNull(
                item.teacher.takeIf(String::isNotBlank),
                item.appliedDate?.let { stringResource(Res.string.application_date_value, it) },
            ).joinToString(" · ")
            if (summary.isNotEmpty()) {
                Text(summary, style = type.bodySmall, color = colors.onSurfaceVariant)
            }
            if (!item.reason.isNullOrBlank()) {
                Text(
                    stringResource(Res.string.application_reason_value, item.reason),
                    style = type.bodyMedium,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (expanded) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    shape = MaterialTheme.shapes.small,
                    color = colors.surfaceContainerHigh,
                    contentColor = colors.onSurfaceVariant,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (item.department.isNotBlank()) {
                            Text(item.department, style = type.labelLarge)
                        }
                        if (item.courseId.isNotBlank()) {
                            Text(stringResource(Res.string.course_code_value, item.courseId), style = type.bodySmall)
                        }
                        Text(
                            stringResource(Res.string.credit_hours_summary, item.credits, item.hours, item.assessment),
                            style = type.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExemptionStatusBadge(status: String) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .5f
    val (background, foreground) = when (status) {
        "审核中" ->
            if (dark) Color(0xFF503810) to Color(0xFFFFD98A)
            else Color(0xFFFFEBC2) to Color(0xFF794600)
        "审核通过" ->
            if (dark) Color(0xFF123F30) to Color(0xFF94E5B9)
            else Color(0xFFD7F5E3) to Color(0xFF11633D)
        "未通过" ->
            colors.errorContainer to colors.onErrorContainer
        else -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    }
    Surface(
        modifier = Modifier.widthIn(max = 128.dp),
        shape = CircleShape,
        color = background,
        contentColor = foreground,
    ) {
        Text(
            exemptionStatusLabel(status),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
