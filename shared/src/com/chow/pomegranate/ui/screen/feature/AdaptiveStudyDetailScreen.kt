package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.close_named_item
import com.chow.pomegranate.course_details
import com.chow.pomegranate.event_details
import com.chow.pomegranate.grade_details
import com.chow.pomegranate.no_details_available
import com.chow.pomegranate.record_details
import com.chow.pomegranate.retry
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** 与成绩详情保持一致的弹窗尺寸、字段密度和大屏阅读宽度。 */
@Composable
internal fun AdaptiveStudyDetailScreen(
    route: AdaptiveStudyDetailRoute,
    viewModel: StudyDetailViewModel = koinViewModel()
) {
    val detail = route.detail
    val isAcademicPlan = detail.id.startsWith("plan:")
    val secondClassroomLog = remember(detail) { detail.secondClassroomLogDetails() }
    val backStack = LocalBackStack.current
    val twoPane = isStudyTwoPane()
    val state by viewModel.state.collectAsState()
    val dynamic = detail.teacherId != null || detail.eventId != null
    val sections = if (dynamic) state.takeIf { it.route == detail }?.sections else detail.sections
    val error = state.takeIf { it.route == detail }?.error
    LaunchedEffect(detail) { viewModel.load(detail) }
    val listState = rememberLazyListState()
    val detailLabel = if (detail.id.startsWith("extracurricular:")) when {
        detail.eventId != null -> stringResource(Res.string.event_details)
        detail.id.startsWith("extracurricular:log:") -> stringResource(Res.string.record_details)
        else -> stringResource(Res.string.grade_details)
    } else stringResource(Res.string.course_details)
    val content: @Composable (Modifier, PaddingValues) -> Unit = { modifier, padding ->
        LazyColumn(
            modifier,
            state = listState,
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (isAcademicPlan) {
                item { AcademicPlanDetailContent(detail) }
                return@LazyColumn
            }
            if (secondClassroomLog != null) {
                item { SecondClassroomLogContent(studyTitleText(detail), detail.summary, secondClassroomLog) }
                return@LazyColumn
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(studyTitleText(detail), style = MaterialTheme.typography.titleLarge)
                    if (detail.summary.isNotBlank()) Text(
                        detail.summary, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            when {
                error != null -> item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ErrorContent(
                            error,
                            Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 240.dp)
                        )
                        TextButton(onClick = { viewModel.load(detail, force = true) }) {
                            Text(
                                stringResource(Res.string.retry)
                            )
                        }
                    }
                }

                sections == null -> item { LoadingContent(Modifier.fillMaxWidth().height(160.dp)) }
                sections.isEmpty() -> item {
                    EmptyContent(
                        Modifier.fillMaxWidth().height(160.dp),
                        message = stringResource(Res.string.no_details_available)
                    )
                }

                else -> items(sections.filter { it.fields.isNotEmpty() }) {
                    CompactStudySectionContent(
                        it
                    )
                }
            }
        }
    }
    if (detail.eventId != null) {
        val maxHeight =
            with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * .75f }
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
            Text(
                detailLabel, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                style = MaterialTheme.typography.titleLarge
            )
            content(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                PaddingValues(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 24.dp),
            )
        }
    } else if (twoPane) Scaffold(topBar = {
        PomTopAppBar(title = { Text(detailLabel) }, actions = {
            IconButton(onClick = { backStack.removeLastOrNull() }) {
                Icon(
                    Icons.Rounded.Close,
                    stringResource(Res.string.close_named_item, detailLabel)
                )
            }
        })
    }, floatingActionButton = { BackToTopButton(listState) }, bottomBar = {
        if (detail.action != null) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            StudyCourseActionButton(
                detail,
                Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            content(Modifier.widthIn(max = 800.dp).fillMaxSize(), padding + PaddingValues(20.dp))
        }
    } else {
        val maxHeight =
            with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * .86f }
        Surface(
            Modifier.padding(horizontal = 24.dp, vertical = 16.dp).widthIn(max = 560.dp)
                .fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                if (secondClassroomLog != null) {
                    Text(
                        detailLabel,
                        Modifier.fillMaxWidth().padding(start = 24.dp, top = 20.dp, end = 24.dp, bottom = 12.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                content(
                    Modifier.fillMaxWidth().weight(1f, fill = false),
                    PaddingValues(
                        start = 24.dp,
                        top = if (secondClassroomLog != null) 4.dp else 24.dp,
                        end = 24.dp,
                        bottom = 24.dp,
                    ),
                )
                if (detail.action != null) StudyCourseActionButton(
                    detail,
                    Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)
                )
            }
        }
    }
}

@Composable
private fun AcademicPlanDetailContent(detail: StudyDetailRoute) {
    val (metrics, fields) = remember(detail.sections) {
        detail.sections.flatMap { it.fields }.filter { it.value.isNotBlank() }
            .partition { it.label == "学分" || it.label == "总学时" }
    }

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                studyTitleText(detail),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            if (detail.summary.isNotBlank()) Text(
                detail.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (metrics.isNotEmpty()) Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            metrics.forEach { metric ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        studyLabel(metric.label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        metric.value,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (fields.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stackFields = maxWidth < 220.dp || LocalDensity.current.fontScale > 1.3f
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    fields.forEach { field ->
                        val label: @Composable (Modifier) -> Unit = { modifier ->
                            Text(
                                studyLabel(field.label), modifier,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (stackFields) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            label(Modifier)
                            StudyFieldValue(field)
                        } else Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            label(Modifier.weight(1f))
                            StudyFieldValue(field, Modifier.weight(1.6f))
                        }
                    }
                }
            }
        }
    }
}
