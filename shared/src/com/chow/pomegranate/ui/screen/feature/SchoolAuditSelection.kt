package com.chow.pomegranate.ui.screen.feature

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.chow.pomegranate.Res
import com.chow.pomegranate.audit_batch_action
import com.chow.pomegranate.audit_batch_operations
import com.chow.pomegranate.audit_batch_deselect_all
import com.chow.pomegranate.audit_batch_hint
import com.chow.pomegranate.audit_batch_remove_action
import com.chow.pomegranate.audit_batch_remove
import com.chow.pomegranate.audit_batch_review
import com.chow.pomegranate.audit_batch_select_all
import com.chow.pomegranate.repository.TimetableRepository
import com.chow.pomegranate.selected_course_count
import com.chow.pomegranate.service.academic.affairs.model.CourseTimetable
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.timetable_session_count
import com.chow.pomegranate.ui.component.PomTooltipBox
import com.chow.pomegranate.ui.component.StudyRecord
import com.chow.pomegranate.ui.component.courseNameText
import com.chow.pomegranate.ui.component.studyDetailRoute
import com.chow.pomegranate.ui.navigation.LocalBackStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.combine
import kotlin.math.abs
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

internal class SchoolAuditSelection(val account: LocalAccount, val source: CourseTimetable) {
    val summaryVisibility = MutableTransitionState(false)
    val active get() = summaryVisibility.targetState
    var anchor by mutableStateOf<SchoolCourseAnchor?>(null)
    var savedAudits by mutableStateOf(emptyList<TimetableCourse>())
        private set
    var extraAudits by mutableStateOf(emptyList<TimetableCourse>())
        private set
    private var pending: Set<TimetableCourse>? = null
    var selected by mutableStateOf(emptySet<TimetableCourse>())
        private set
    var ready by mutableStateOf(false)
        private set
    var eligible by mutableStateOf(emptySet<TimetableCourse>())
        private set

    fun begin(courses: List<TimetableCourse> = emptyList(), anchor: SchoolCourseAnchor? = null) {
        this.anchor = anchor
        // 进入批量模式后才会加载可蹭课次，先保留长按时的筛选结果。
        pending = courses.toSet()
        summaryVisibility.targetState = true
    }

    fun updateSaved(audited: Set<TimetableCourse>) {
        savedAudits = audited.filter { it.isAudited }
    }

    fun update(available: Set<TimetableCourse>, audited: Set<TimetableCourse> = emptySet()) {
        updateSaved(audited)
        val saved = savedAudits
        val catalog = source.courses.toSet()
        extraAudits = saved.filterNot { it.copy(isAudited = false) in catalog }
        eligible = available + saved
        ready = true
        // 已经处理的课次不能因状态反转而自动成为另一种操作的目标。
        selected = pending?.let { selectable(it).toSet() } ?: selected.intersect(eligible)
        pending = null
    }

    fun selectable(courses: Collection<TimetableCourse>): List<TimetableCourse> = courses.mapNotNull { course ->
        when {
            course in eligible -> course
            course.isAudited -> null
            else -> course.copy(isAudited = true).takeIf { it in eligible }
        }
    }.distinct()

    // 搜索和筛选只改变当前展示的课次，保留其他已勾选的课次。
    fun replace(visible: List<TimetableCourse>, checked: List<TimetableCourse>) {
        val scope = visible.toSet()
        selected = (selected - scope) + checked.filter { it in eligible && it in scope }
    }

    fun toggleAll(visible: List<TimetableCourse>) {
        val available = selectable(visible)
        replace(available, if (available.all { it in selected }) emptyList() else available)
    }

    fun finish(anchor: SchoolCourseAnchor? = null) {
        this.anchor = anchor
        pending = null
        extraAudits = emptyList()
        ready = false
        eligible = emptySet()
        selected = emptySet()
        summaryVisibility.targetState = false
    }
}

@Composable
internal fun SchoolAuditToolbar(selection: SchoolAuditSelection, auditedOnly: Boolean, onFinish: () -> Unit) {
    val stack = LocalBackStack.current
    val account = selection.account
    val source = selection.source
    val selected = selection.selected
    if (!selection.active) {
        if (auditedOnly) {
            val repository = koinInject<TimetableRepository>()
            LaunchedEffect(selection) {
                repository.observeAuditedCourses(account, source.semester).collect { selection.updateSaved(it.toSet()) }
            }
        }
        AuditActionIcon(Icons.Rounded.Checklist, stringResource(Res.string.audit_batch_operations)) {
            if (stack.lastOrNull().studyDetailRoute()?.schoolTimetable != null) stack.removeLastOrNull()
            selection.begin()
        }
        return
    }
    val repository = koinInject<TimetableRepository>()
    val (remove, add) = remember(selected) { selected.partition { it.isAudited } }
    PomTooltipBox(tooltip = { PlainTooltip { Text(stringResource(Res.string.audit_batch_remove)) } }) {
        FilledTonalButton(
            enabled = remove.isNotEmpty(),
            contentPadding = PaddingValues(horizontal = 12.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
            onClick = {
                stack.openAuditBatch(account, source.semester, AuditBatchMode.ReviewRemoval, remove.sortedBy { it.name })
            },
        ) { Text(stringResource(Res.string.audit_batch_remove_action)) }
    }
    Spacer(Modifier.width(6.dp))
    PomTooltipBox(tooltip = { PlainTooltip { Text(stringResource(Res.string.audit_batch_review)) } }) {
        FilledTonalButton(
            enabled = add.isNotEmpty(),
            contentPadding = PaddingValues(horizontal = 12.dp),
            onClick = { stack.openAuditBatch(account, source.semester, AuditBatchMode.Review, add.sortedBy { it.name }) },
        ) { Text(stringResource(Res.string.audit_batch_action)) }
    }
    LaunchedEffect(selection) {
        combine(
            repository.observeAuditedCourses(account, source.semester),
            repository.observeEnrolledCourses(account, source.semester),
        ) { audited, enrolled ->
            val saved = audited.toSet()
            source.courses.auditCandidates(saved, enrolled).add.toSet() to saved
        }.flowOn(Dispatchers.Default).collect { (available, saved) ->
            if (selection.active) selection.update(available, saved)
        }
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = stack.lastOrNull() == CourseTimetableRoute,
        onBackCompleted = onFinish,
    )
}

@Composable
internal fun SchoolAuditSummary(
    selection: SchoolAuditSelection,
    records: List<StudyRecord>,
) {
    val eligible = selection.eligible
    val visible = remember(records, eligible) {
        selection.selectable(records.flatMap { it.detail.schoolTimetable?.courses.orEmpty() })
    }
    val selected = selection.selected
    val count = remember(selected) { selected.map { it.name }.distinct().size }
    val summary = stringResource(Res.string.selected_course_count, count.toString()) + " · " +
        stringResource(Res.string.timetable_session_count, selected.size.toString())
    val all = visible.isNotEmpty() && visible.all { it in selected }
    // 退场期间保持最后一次显示的数量和按钮文案，避免先闪回零。
    var lastSummary by remember(selection) { mutableStateOf(summary to all) }
    if (selection.active) SideEffect { lastSummary = summary to all }
    val (displaySummary, displayAll) = if (selection.active) summary to all else lastSummary
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.widthIn(max = 1100.dp).fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(displaySummary, style = MaterialTheme.typography.labelLarge)
                Text(stringResource(Res.string.audit_batch_hint), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(enabled = visible.isNotEmpty(), onClick = { selection.toggleAll(visible) }) {
                Text(stringResource(if (displayAll) Res.string.audit_batch_deselect_all else Res.string.audit_batch_select_all))
            }
        }
    }
}

@Composable
internal fun SchoolAuditCheckbox(
    selection: SchoolAuditSelection,
    courses: List<TimetableCourse>,
    title: String,
) {
    val count = courses.count { it in selection.selected }
    val state = when (count) {
        0 -> ToggleableState.Off
        courses.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    val name = courseNameText(title)
    Column(
        Modifier.padding(end = 6.dp).sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { contentDescription = name }
            .triStateToggleable(state, enabled = courses.isNotEmpty(), role = Role.Checkbox) {
                selection.toggleAll(courses)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        TriStateCheckbox(
            state = state,
            enabled = courses.isNotEmpty(),
            onClick = null,
        )
        if (courses.isNotEmpty()) Text("$count/${courses.size}", style = MaterialTheme.typography.labelSmall)
    }
}

internal data class SchoolCourseAnchor(
    val id: String,
    val bottomToCenter: Int,
    val initialHeight: Int,
) {
    fun targetTop(viewportEnd: Int, bottomPadding: Int, height: Int): Int {
        val lastTop = (viewportEnd - bottomPadding - height).coerceAtLeast(0)
        return (viewportEnd - bottomToCenter - height / 2).coerceIn(0, lastTop)
    }
}

internal fun LazyGridState.courseAnchor(id: String? = null): SchoolCourseAnchor? {
    val layout = layoutInfo
    val middle = (layout.viewportEndOffset - layout.afterContentPadding) / 2
    val item = if (id == null) {
        layout.visibleItemsInfo.minByOrNull { abs(it.offset.y + it.size.height / 2 - middle) }
    } else {
        layout.visibleItemsInfo.firstOrNull { it.key == id }
    } ?: return null
    val center = item.offset.y + item.size.height / 2
    return SchoolCourseAnchor(item.key as? String ?: return null, layout.viewportEndOffset - center, item.size.height)
}

@Composable
internal fun KeepCoursePosition(
    selection: SchoolAuditSelection,
    grid: LazyGridState,
    records: List<StudyRecord>,
) {
    val anchor = selection.anchor ?: return
    LaunchedEffect(grid, anchor, records, selection.active) {
        val index = records.indexOfFirst { it.id == anchor.id }
        if (index >= 0) {
            // 已选栏进退场时列表底边不动。按卡片的新高度反推顶部位置，不累加每帧的误差。
            snapshotFlow {
                val settled = (!selection.active || selection.ready) && selection.summaryVisibility.isIdle
                Triple(grid.layoutInfo, grid.isScrollInProgress, settled)
            }.first { (layout, scrolling, settled) ->
                if (scrolling) return@first true
                val item = layout.visibleItemsInfo.firstOrNull { it.key == anchor.id }
                val top = anchor.targetTop(
                    layout.viewportEndOffset, layout.afterContentPadding, item?.size?.height ?: anchor.initialHeight,
                )
                if (item == null) {
                    grid.scrollToItem(index, -top)
                } else {
                    val delta = item.offset.y - top
                    if (delta != 0) grid.scrollBy(delta.toFloat())
                }
                settled
            }
        }
        selection.anchor = null
    }
}
