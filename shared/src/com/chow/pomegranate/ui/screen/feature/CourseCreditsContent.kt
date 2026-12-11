package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.course_drop_details
import com.chow.pomegranate.course_drop_history_failed
import com.chow.pomegranate.credit_count
import com.chow.pomegranate.date_not_provided
import com.chow.pomegranate.no_credit_quota
import com.chow.pomegranate.no_dropped_courses
import com.chow.pomegranate.quota_exceeded
import com.chow.pomegranate.quota_limit
import com.chow.pomegranate.quota_reached
import com.chow.pomegranate.quota_remaining
import com.chow.pomegranate.no_matching_records
import com.chow.pomegranate.registered_credits
import com.chow.pomegranate.repository.credit
import com.chow.pomegranate.repository.fields
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.academic.affairs.model.CourseDropLog
import com.chow.pomegranate.service.academic.affairs.model.CreditSummary
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import org.jetbrains.compose.resources.stringResource

/** 学分上限是选课配额，不是需要修满的毕业目标；不合计可能相互包含的分类。 */
@Composable
internal fun CourseCreditsContent(
    value: CourseSelectionUiState.Success, state: LazyGridState, bottomPadding: Dp,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
            state = state,
            modifier = Modifier.widthIn(max = 1000.dp).fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = ToolbarContentSpacing,
                bottom = 24.dp + bottomPadding
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (value.overview.credits.progress.isEmpty()) item(
                key = "no-credit",
                span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(Res.string.no_credit_quota),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            itemsIndexed(
                value.overview.credits.progress,
                key = { index, _ -> "credit:$index" }) { _, progress -> CreditQuotaCard(progress) }
        }
    }
}

@Composable
internal fun CourseDropLogsContent(
    value: CourseSelectionUiState.Success,
    state: LazyGridState,
    bottomPadding: Dp,
    query: String,
    onRetry: () -> Unit,
) {
    val matches = remember(value.logs, query) { value.logs.orEmpty().matchingDropLogs(query) }
    val backStack = LocalBackStack.current
    val selected = if (isStudyTwoPane()) backStack.lastOrNull().studyDetailRoute()?.id else null
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(320.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
            state = state,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.widthIn(max = 1000.dp).fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = ToolbarContentSpacing,
                bottom = 24.dp + bottomPadding
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                value.loadingLogs -> item(
                    key = "loading-logs",
                    span = { GridItemSpan(maxLineSpan) }) { LoadingContent(Modifier.height(96.dp)) }

                value.logError != null -> item(
                    key = "log-error",
                    span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            stringResource(Res.string.course_drop_history_failed),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        TextButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
                    }
                }

                matches.isEmpty() -> item(
                    key = "empty-logs",
                    span = { GridItemSpan(maxLineSpan) }) {
                    EmptyContent(
                        Modifier.height(160.dp),
                        message = stringResource(
                            if (value.logs.isNullOrEmpty()) Res.string.no_dropped_courses else Res.string.no_matching_records
                        )
                    )
                }

                else -> matches
                    .groupBy { it.dropTime.substringBefore('T').substringBefore(' ') }
                    .forEach { (date, logs) ->
                        item(key = "date:$date", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                date.ifBlank { stringResource(Res.string.date_not_provided) },
                                Modifier.padding(top = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        itemsIndexed(
                            logs,
                            key = { index, _ -> "log:$date:$index" },
                        ) { _, log ->
                            CourseDropRow(log, selected = selected == log.detailId) {
                                backStack.openAdaptiveStudyDetail(log.detailRoute())
                            }
                        }
                    }
            }
        }
    }
}

@Composable
private fun CreditQuotaCard(progress: CreditSummary.CreditProgress) {
    val selected = progress.selected.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    val limit = progress.limit.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    val exceeded = selected != null && limit != null && selected > limit
    val accent =
        if (exceeded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Surface(
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(progress.category, style = MaterialTheme.typography.titleSmall)
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    selected?.let(::credit) ?: progress.selected,
                    style = MaterialTheme.typography.headlineSmall,
                    color = accent
                )
                Text(
                    stringResource(Res.string.registered_credits),
                    Modifier.padding(bottom = 3.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected != null && limit != null) {
                StudyProgress((selected / limit).toFloat())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(Res.string.quota_limit, credit(limit)),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        when {
                            exceeded -> stringResource(
                                Res.string.quota_exceeded,
                                credit(selected - limit)
                            ); selected == limit -> stringResource(Res.string.quota_reached); else -> stringResource(
                            Res.string.quota_remaining,
                            credit(limit - selected)
                        )
                        },
                        style = MaterialTheme.typography.labelMedium, color = accent
                    )
                }
            } else Text(
                stringResource(Res.string.quota_limit, progress.limit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CourseDropRow(log: CourseDropLog, selected: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val detailLabel = stringResource(Res.string.course_drop_details)
    ExpressiveActionCard(
        onClick = open,
        selected = selected,
        modifier = Modifier.semantics { onClick(label = detailLabel, action = null) },
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(courseNameText(log.courseName), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                log.dropTime.replace('T', ' ').substringAfter(' ', "").trim().take(5)
                    .takeIf(String::isNotBlank)?.let {
                        Text(it, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    listOf(log.teacher, stringResource(Res.string.credit_count, credit(log.credits)))
                        .filter(String::isNotBlank).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                )
                if (log.dropType.isNotBlank()) Text(
                    log.dropType, style = MaterialTheme.typography.labelLarge, color = colors.tertiary,
                )
            }
        }
    }
}

internal fun List<CourseDropLog>.matchingDropLogs(query: String): List<CourseDropLog> {
    if (query.isBlank()) return this
    val terms = query.trim().split(Regex("""\s+"""))
    return filter { log ->
        val values = listOf(
            log.courseName, log.teacher, log.courseId, log.dropTime, log.dropType, log.description,
            log.operator, log.courseAttribute, log.selectionCategory,
        ) + log.schedule
        terms.all { term -> values.any { it.contains(term, ignoreCase = true) } }
    }
}

private val CourseDropLog.detailId get() = "course-drop:$courseId:$dropTime"

internal fun CourseDropLog.detailRoute() = StudyDetailRoute(
    detailId, courseName,
    summary = "$teacher · ${credit(credits)} 学分", sections = listOf(
        StudySection(
            "退课详情", fields(
                "退课时间" to dropTime,
                "退课类型" to dropType,
                "课程编号" to courseId,
                "教师" to teacher,
                "学分" to credit(credits),
                "课程属性" to courseAttribute,
                "课程分类" to selectionCategory,
                "上课安排" to schedule.joinToString("\n"),
                "操作者" to operator,
                "说明" to description
            )
        )
    )
)
