package com.chow.pomegranate.ui.screen.transcript

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.close_grade_details
import com.chow.pomegranate.collapse
import com.chow.pomegranate.course_information
import com.chow.pomegranate.course_overview
import com.chow.pomegranate.exam_grade
import com.chow.pomegranate.expand
import com.chow.pomegranate.got_it
import com.chow.pomegranate.grade_details
import com.chow.pomegranate.grade_history
import com.chow.pomegranate.no_course_overview
import com.chow.pomegranate.not_passed
import com.chow.pomegranate.overall_grade
import com.chow.pomegranate.repository.credit
import com.chow.pomegranate.repository.fields
import com.chow.pomegranate.service.academic.affairs.model.LevelGrade
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.AlertDialogSceneStrategy
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.DialogListDetailSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

private const val GradeBreakdownTitle = "成绩构成"

@Serializable
internal data class TranscriptDetailRoute(
    val detail: StudyDetailRoute,
    val score: String,
    val failed: Boolean = false,
    val history: List<TranscriptGradeRecord> = emptyList(),
) : NavKey {
    val isLevelGrade: Boolean get() = detail.id.startsWith("level:")
}

@Serializable
internal data class TranscriptGradeRecord(
    val detail: StudyDetailRoute,
    val score: String,
    val failed: Boolean,
)

@Serializable
internal data class TranscriptOverviewRoute(val description: String) : NavKey

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun EntryProviderScope<NavKey>.transcriptDetailEntries() {
    val detailPane = ListDetailSceneStrategy.detailPane(sceneKey = "transcript")
    entry<TranscriptDetailRoute>(metadata = { route ->
        detailPane + if (route.isLevelGrade) DialogListDetailSceneStrategy.metadata() else BottomSheetSceneStrategy.adaptiveDetail()
    }) { TranscriptDetail(it) }
    entry<TranscriptOverviewRoute>(metadata = AlertDialogSceneStrategy.alertDialog()) { route ->
        val backStack = LocalBackStack.current
        // 接口概览为一段原始描述，不拆成指标卡片。
        AlertDialog(
            onDismissRequest = { backStack.removeLastOrNull() },
            title = { Text(stringResource(Res.string.course_overview)) },
            text = {
                SelectionContainer {
                    Text(route.description.ifBlank { stringResource(Res.string.no_course_overview) })
                }
            },
            confirmButton = {
                TextButton(onClick = { backStack.removeLastOrNull() }) {
                    Text(stringResource(Res.string.got_it))
                }
            })
    }
}

internal fun MutableList<NavKey>.openTranscriptDetail(route: TranscriptDetailRoute) {
    if (lastOrNull() is TranscriptDetailRoute) removeAt(lastIndex)
    add(route)
}

internal fun CourseGradeGroup.detailRoute(): TranscriptDetailRoute {
    val latest = attempts.last().detailRecord(includeCourseInfo = true)
    return TranscriptDetailRoute(
        latest.detail,
        latest.score,
        latest.failed,
        history = attempts.asReversed().drop(1).map { it.detailRecord() },
    )
}

private fun GradeAttempt.detailRecord(includeCourseInfo: Boolean = false): TranscriptGradeRecord {
    val g = grade
    val sections = buildList {
        val breakdown = fields(
            "平时成绩" to g.regularScore,
            "实验成绩" to g.labScore,
            "期末成绩" to g.finalScore,
        )
        if (breakdown.isNotEmpty()) add(StudySection(GradeBreakdownTitle, breakdown))
        if (includeCourseInfo) {
            add(
                StudySection(
                    "课程信息",
                    fields(
                        "课程编号" to g.courseId,
                        "学分" to credit(g.credits),
                        "学时" to credit(g.hours),
                        "考核方式" to g.assessment,
                        "课程属性" to g.attribute,
                        "课程性质" to g.category,
                        "通选课分类" to g.electiveCategory,
                        "成绩标识" to g.mark,
                        "备注" to g.note,
                    )
                )
            )
        }
    }
    return TranscriptGradeRecord(
        StudyDetailRoute(id, g.name, "${g.semester} · ${g.examCategory}", sections),
        g.score,
        g.isFailed,
    )
}

internal fun LevelGrade.detailRoute(index: Int) = TranscriptDetailRoute(
    StudyDetailRoute("level:$name:$date:$index", name, date.toString()), score,
)

@Composable
private fun TranscriptDetail(route: TranscriptDetailRoute) {
    val pane = isStudyTwoPane()
    val backStack = LocalBackStack.current
    val close: () -> Unit = { backStack.removeLastOrNull() }
    val content: @Composable (Modifier, PaddingValues) -> Unit = { modifier, padding ->
        if (route.isLevelGrade) {
            LazyColumn(modifier, contentPadding = padding) {
                item { LevelGradeOverview(route) }
            }
        } else {
            CourseGradeDetails(route, modifier, padding)
        }
    }
    if (pane) Scaffold(topBar = {
        PomTopAppBar(
            title = { Text(stringResource(Res.string.grade_details)) },
            actions = { CloseGradeDetailButton(close) },
        )
    }) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            content(Modifier.widthIn(max = 640.dp).fillMaxSize(), padding + PaddingValues(20.dp))
        }
    } else if (route.isLevelGrade) {
        val maxHeight =
            with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * .86f }
        Surface(
            Modifier.padding(horizontal = 24.dp, vertical = 16.dp).widthIn(max = 560.dp)
                .fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            content(Modifier.fillMaxWidth().heightIn(max = maxHeight), PaddingValues(24.dp))
        }
    } else {
        Column(Modifier.fillMaxWidth()) {
            Text(
                stringResource(Res.string.grade_details),
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            content(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                PaddingValues(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun CourseGradeDetails(
    route: TranscriptDetailRoute,
    modifier: Modifier,
    contentPadding: PaddingValues,
) {
    val sections = remember(route.detail.sections) { route.detail.sections.filter { it.fields.isNotEmpty() } }
    val breakdown = sections.firstOrNull { it.title == GradeBreakdownTitle }
    val courseInfo = sections.filter { it.title != GradeBreakdownTitle }
    val hasHistory = route.history.isNotEmpty()
    LazyColumn(
        modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { CourseGradeOverview(route, breakdown) }
        if (hasHistory) {
            item(key = "gradeHistory") { GradeHistory(route.history, Modifier.padding(top = 8.dp)) }
        }
        if (courseInfo.isNotEmpty()) {
            item(key = "courseInformation") {
                // 历史记录行的底部已留有内边距。
                CourseGradeInformation(courseInfo, Modifier.padding(top = if (hasHistory) 0.dp else 8.dp))
            }
        }
    }
}

@Composable
private fun CloseGradeDetailButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Rounded.Close, stringResource(Res.string.close_grade_details))
    }
}

@Composable
private fun CourseGradeOverview(route: TranscriptDetailRoute, breakdown: StudySection?) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val gradeStatus = if (route.failed) stringResource(Res.string.not_passed) else null
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                courseNameText(route.detail.title),
                Modifier.semantics { heading() },
                style = typography.headlineSmall,
            )
            Text(
                localizedCourseGradeSummary(route.detail.summary),
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        GradeValues(breakdown?.fields.orEmpty()) {
            GradeValue(
                label = stringResource(Res.string.overall_grade),
                value = route.score,
                modifier = Modifier.weight(1f).semantics { gradeStatus?.let { stateDescription = it } },
                valueColor = if (route.failed) colors.error else colors.primary,
            )
        }
    }
}

@Composable
private fun LevelGradeOverview(route: TranscriptDetailRoute) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(route.detail.title, style = MaterialTheme.typography.titleLarge)
            Text(
                route.detail.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(Res.string.exam_grade),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(route.score, Modifier.widthIn(max = 160.dp), style = MaterialTheme.typography.headlineMedium)
            }
        }
    }
}

@Composable
private fun GradeValues(
    fields: List<StudyField>,
    leading: (@Composable FlowRowScope.() -> Unit)? = null,
) {
    val count = fields.size + if (leading == null) 0 else 1
    val spacing = 16.dp
    val minColumnWidth = 76.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableColumns = ((maxWidth + spacing) / (minColumnWidth + spacing)).toInt()
        val columns = when {
            availableColumns >= count -> count.coerceAtLeast(1)
            availableColumns >= 2 -> 2
            else -> 1
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            maxItemsInEachRow = columns,
        ) {
            leading?.invoke(this)
            fields.forEach { field ->
                GradeValue(studyLabel(field.label), field.value, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun GradeValue(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SelectionContainer {
            Text(transcriptLabel(value), style = MaterialTheme.typography.titleMedium, color = valueColor)
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GradeHistory(records: List<TranscriptGradeRecord>, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            stringResource(Res.string.grade_history),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        records.forEach { record ->
            key(record.detail.id) { GradeHistoryRow(record) }
        }
    }
}

@Composable
private fun GradeHistoryRow(record: TranscriptGradeRecord) {
    val breakdown = record.detail.sections.firstOrNull { it.title == GradeBreakdownTitle }?.fields.orEmpty()
    var expanded by rememberSaveable(record.detail.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val gradeStatus = if (record.failed) stringResource(Res.string.not_passed) else null
    val semester = record.detail.summary.substringBefore(" · ")
    val examCategory = record.detail.summary.substringAfter(" · ", missingDelimiterValue = "")

    Column {
        GradeDisclosureRow(
            expanded = expanded,
            onClick = if (breakdown.isNotEmpty()) ({ expanded = !expanded }) else null,
            modifier = Modifier.semantics { gradeStatus?.let { stateDescription = it } },
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(transcriptLabel(examCategory).ifBlank { semester }, style = typography.bodyMedium)
                if (examCategory.isNotBlank()) {
                    Text(semester, style = typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            Text(
                transcriptLabel(record.score),
                Modifier.widthIn(max = 100.dp),
                style = typography.titleMedium,
                color = if (record.failed) colors.error else colors.onSurface,
                textAlign = TextAlign.End,
            )
        }
        AnimatedVisibility(visible = expanded && breakdown.isNotEmpty()) {
            Box(Modifier.padding(bottom = 8.dp)) {
                GradeValues(breakdown)
            }
        }
    }
}

@Composable
private fun CourseGradeInformation(sections: List<StudySection>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(Res.string.course_information),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        GradeMetadata(sections.flatMap { it.fields })
    }
}

@Composable
private fun GradeDisclosureRow(
    expanded: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val rowModifier = if (onClick == null) modifier else modifier.clickable(
        role = Role.Button,
        onClickLabel = stringResource(if (expanded) Res.string.collapse else Res.string.expand),
        onClick = onClick,
    )
    Row(
        rowModifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        content()
        if (onClick == null) Spacer(Modifier.size(20.dp)) else Icon(
            if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GradeMetadata(fields: List<StudyField>) {
    Column {
        fields.forEach { field ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    studyLabel(field.label),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SelectionContainer(Modifier.weight(1.4f)) {
                    Text(
                        transcriptLabel(field.value),
                        Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}
