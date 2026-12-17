package com.chow.pomegranate.ui.screen.exam

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.*
import com.chow.pomegranate.repository.ExamOption
import com.chow.pomegranate.repository.SchoolTimetableRepository
import com.chow.pomegranate.repository.coveredBy
import com.chow.pomegranate.service.academic.affairs.model.CourseExam
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.ui.component.AnimatedLazyColumn
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.component.StudySearch
import com.chow.pomegranate.ui.component.courseNameText
import com.chow.pomegranate.ui.component.rememberSchoolFilePicker
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
private fun examListPadding() = PaddingValues(bottom = 16.dp + examBottomInset())

@Composable
internal fun ExamSheet(
    modifier: Modifier = Modifier.imePadding(),
    spacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * .82f }
    Column(
        modifier.fillMaxWidth().heightIn(max = height).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

@Composable
internal fun ExamDeleteDialog(
    model: ExamViewModel,
    local: ExamViewModel.ImportState,
    route: ExamDeleteRoute,
    close: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val title = if (route.imported) Res.string.exam_import_clear else Res.string.exam_cache_clear
    val warning = if (route.imported) Res.string.exam_import_warning else Res.string.exam_cache_warning
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(stringResource(title, route.term.toString())) },
        text = { Text(stringResource(if (failed) Res.string.exam_import_failed else warning)) },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    runSuspendCatching {
                        if (route.imported) model.saveImports(local, null, route.term)
                        else model.deleteOfficialCache(local, route.term)
                    }.onSuccess { close() }.onFailure { failed = true }
                    busy = false
                }
            }) {
                if (busy) PomLoadingIndicator(size = ButtonDefaults.IconSize)
                else Text(stringResource(Res.string.delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = close) { Text(stringResource(Res.string.cancel)) }
        },
    )
}

@Composable
internal fun ExamDataSheet(
    model: ExamViewModel,
    local: ExamViewModel.ImportState,
    push: (ExamOverlay) -> Unit,
    onSelect: (ExamSelection) -> Unit,
) {
    val catalog = koinInject<SchoolTimetableRepository>()
    val available by produceState(emptyList<Semester>(), catalog, local.owner, local.term) {
        value = runSuspendCatching { catalog.semesters(local.term) }.getOrDefault(emptyList())
    }
    val picker = rememberSchoolFilePicker(exams = true)
    val scope = rememberCoroutineScope()
    val saved by remember(local.owner, local.manual) { model.savedExams(local.owner) }.collectAsState(null)
    var expandedTerm by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(saved) {
        if (saved?.none { it.hasData && it.term.toString() == expandedTerm } == true) expandedTerm = null
    }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    ExamSheet {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.exam_data_manage), Modifier.weight(1f), style = type.titleLarge)
            TextButton(
                enabled = !busy,
                onClick = {
                    failed = false
                    busy = true
                    scope.launch {
                        runSuspendCatching {
                            val bytes = picker.open() ?: return@runSuspendCatching
                            onSelect(ExamSelection(model.importFile(local, bytes), imported = true))
                        }.onFailure { failed = true }
                        busy = false
                    }
                },
            ) {
                if (busy) PomLoadingIndicator(size = ButtonDefaults.IconSize)
                else Icon(Icons.Rounded.FolderOpen, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(Res.string.school_import_action))
            }
        }
        if (failed) Text(stringResource(Res.string.exam_import_invalid), color = colors.error)
        val current = Semester.now()
        val entries = remember(saved, available, current, local.term) {
            examSemesterEntries(current, local.term, available, saved.orEmpty())
        }
        AnimatedLazyColumn(
            Modifier.weight(1f, fill = false),
            contentPadding = examListPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(stringResource(Res.string.exam_import_hint), style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            items(entries, key = { it.term.toString() }) { entry ->
                val term = entry.term
                val selected = term == local.term
                val expanded = entry.hasData && expandedTerm == term.toString()
                Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth()) {
                        Surface(color = if (selected) colors.secondaryContainer else colors.surfaceContainerLow) {
                            Row(
                                Modifier.fillMaxWidth().padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    Modifier.weight(1f).selectable(selected, enabled = !busy) { onSelect(ExamSelection(term)) }
                                        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(term.toString(), Modifier.weight(1f), style = type.bodyLarge)
                                    if (term == current) Text(stringResource(Res.string.this_semester), style = type.labelMedium)
                                }
                                if (entry.hasData) IconButton(
                                    enabled = !busy,
                                    onClick = { expandedTerm = if (expanded) null else term.toString() },
                                ) {
                                    Icon(
                                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        stringResource(if (expanded) Res.string.collapse else Res.string.expand),
                                    )
                                }
                            }
                        }
                        AnimatedVisibility(visible = expanded) {
                            Column {
                                entry.officialCount?.takeIf { it > 0 }?.let { count ->
                                    Surface(
                                        color = colors.onSurface.copy(alpha = 0.02f).compositeOver(colors.surfaceContainerLow),
                                        contentColor = colors.onSurface,
                                    ) {
                                        ExamDataRow(
                                            stringResource(Res.string.exam_cache_count, count),
                                            stringResource(Res.string.exam_cache_clear, term.toString()),
                                            enabled = !busy,
                                            onDelete = { push(ExamDeleteRoute(local.ownerKey, term, false)) },
                                        )
                                    }
                                }
                                if (entry.manual.isNotEmpty()) {
                                    Surface(color = colors.surfaceContainer, contentColor = colors.onSurface) {
                                        ExamDataRow(
                                            stringResource(Res.string.exam_manual_count, entry.manual.size),
                                            stringResource(Res.string.exam_manual_clear, term.toString()),
                                            enabled = !busy,
                                            onClick = { push(ExamManualListRoute(local.ownerKey, term)) },
                                            onDelete = { push(ExamRemoveRoute(local.ownerKey, term)) },
                                        )
                                    }
                                }
                                entry.importCount?.takeIf { it > 0 }?.let { count ->
                                    Surface(color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer) {
                                        ExamDataRow(
                                            stringResource(Res.string.exam_file_count, count),
                                            stringResource(Res.string.exam_import_clear, term.toString()),
                                            enabled = !busy, onClick = { push(ExamChoicesRoute(local.ownerKey, term)) },
                                            onDelete = { push(ExamDeleteRoute(local.ownerKey, term, true)) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExamManualList(local: ExamViewModel.ImportState, push: (ExamOverlay) -> Unit) {
    val names = manualCourseNames(local)
    val exams = remember(local.manual) { local.manual.sortedBy { it.startTime } }
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    ExamSheet {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.exam_manual_count, exams.size), style = type.titleLarge)
                Text(local.term.toString(), style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            IconButton(onClick = { push(ExamEditRoute(local.ownerKey, local.term)) }) {
                Icon(Icons.Rounded.Add, stringResource(Res.string.exam_add))
            }
        }
        AnimatedLazyColumn(
            Modifier.weight(1f, fill = false), contentPadding = examListPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(exams, key = { checkNotNull(it.manualId) }) { exam ->
                val id = checkNotNull(exam.manualId)
                val title = courseNameText(exam.courseName, names[exam.courseName])
                Surface(
                    onClick = { push(ExamEditRoute(local.ownerKey, local.term, id)) },
                    shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow,
                ) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                            Text(title, style = type.titleMedium)
                            Text(exam.summary(), style = type.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        IconButton(onClick = { push(ExamRemoveRoute(local.ownerKey, local.term, id)) }) {
                            Icon(Icons.Rounded.DeleteOutline, stringResource(Res.string.exam_remove, title), tint = colors.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExamDataRow(
    label: String,
    deleteLabel: String,
    enabled: Boolean,
    onClick: (() -> Unit)? = null,
    onDelete: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f)
                .then(if (onClick == null) Modifier else Modifier.clickable(enabled = enabled, onClick = onClick))
                .padding(vertical = 2.dp).heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (onClick != null) Icon(Icons.Rounded.ChevronRight, null)
        }
        IconButton(
            enabled = enabled,
            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.error),
            onClick = onDelete,
        ) {
            Icon(Icons.Rounded.DeleteOutline, deleteLabel)
        }
    }
}

private fun CourseExam.summary() = "${startTime.date} · ${timeRange()}"

@Composable
internal fun ExamFilterCheckbox(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.heightIn(min = 48.dp).toggleable(
            value = checked, enabled = enabled, role = Role.Checkbox,
            interactionSource = null, indication = null, onValueChange = onCheckedChange,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ExamChoiceSheet(
    model: ExamViewModel,
    host: ExamViewModel.ImportState,
    local: ExamViewModel.ImportState,
    displayed: List<CourseExam>,
    push: (ExamOverlay) -> Unit,
    onSelect: (ExamSelection) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val table = local.table ?: return
    var draft by remember(table) { mutableStateOf(table) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var timetableOnly by rememberSaveable(local.term.toString()) { mutableStateOf(true) }
    val options = remember(draft, local, timetableOnly) { local.visibleOptions(draft, timetableOnly) }
    val groups = remember(options, query) {
        options.groupBy { it.exam.courseName }.values.filter { group -> group.any { it.matchesOption(query) } }
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val list = rememberLazyListState()
    ExamSheet(spacing = 0.dp) {
        Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(local.term.toString(), Modifier.weight(1f), style = type.titleLarge)
            if (draft != table) TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    runSuspendCatching { model.saveImports(host, draft, local.term) }
                        .onSuccess { onSelect(ExamSelection(local.term)) }
                        .onFailure { failed = true }
                    busy = false
                }
            }) {
                if (busy) PomLoadingIndicator(size = ButtonDefaults.IconSize)
                else Text(stringResource(Res.string.save))
            }
        }
        StudySearch(query, { query = it; list.requestScrollToItem(0) }, stringResource(Res.string.exam_option_search))
        if (local.hasTimetable) ExamFilterCheckbox(
            label = stringResource(Res.string.exam_timetable_only),
            checked = timetableOnly,
            enabled = !busy,
            onCheckedChange = {
                list.requestScrollToItem(0)
                timetableOnly = it
            },
        ) else Spacer(Modifier.height(12.dp))
        if (failed) Text(
            stringResource(Res.string.exam_import_failed), Modifier.padding(bottom = 12.dp), color = colors.error,
        )
        AnimatedLazyColumn(
            Modifier.weight(1f, fill = false), state = list,
            contentPadding = examListPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (query.isBlank()) item {
                Text(stringResource(Res.string.exam_import_saved, table.records.size), style = type.titleMedium)
                val hint = when {
                    !local.hasTimetable || !timetableOnly -> Res.string.exam_import_manual
                    options.isEmpty() -> Res.string.exam_import_empty
                    else -> Res.string.exam_import_matched
                }
                Text(stringResource(hint), style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (groups.isEmpty() && query.isNotBlank()) item {
                Text(stringResource(Res.string.no_matching_courses), color = colors.onSurfaceVariant)
            }
            items(groups, key = { it.first().exam.courseName }) { group ->
                ExamChoices(
                    group, displayed,
                    onClasses = { push(ExamClassesRoute(local.ownerKey, local.term, it.row)) },
                    onChoose = { if (!busy) draft = draft.choose(it) },
                )
            }
        }
    }
}

@Composable
private fun ExamChoices(
    options: List<ExamOption>,
    displayed: List<CourseExam>,
    onClasses: (ExamOption) -> Unit,
    onChoose: (ExamOption) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val official = options.all { it.exam.coveredBy(displayed) }
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh) {
        Column {
            options.forEachIndexed { index, option ->
                if (index > 0) HorizontalDivider()
                val exam = option.exam
                val name = courseNameText(exam.courseName)
                val summary = exam.summary()
                Row(
                    Modifier.fillMaxWidth().clickable { onClasses(option) }.padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        if (index == 0) {
                            Text(name, style = type.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (official || options.any { it.needsReview }) {
                                Text(
                                    stringResource(if (official) Res.string.exam_import_official else Res.string.exam_import_review),
                                    style = type.bodySmall, color = colors.primary,
                                )
                            }
                        }
                        Text(summary, style = type.bodyMedium)
                        val classes = remember(option) {
                            compactClasses(exam.courseName, option.classes.values.flatten())
                        }
                        if (classes.isNotBlank()) Text(
                            classes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = type.bodySmall, color = colors.onSurfaceVariant,
                        )
                    }
                    if (!official) {
                        val label = Modifier.semantics { contentDescription = "$name $summary" }
                        if (options.size > 1) RadioButton(option.selected, { onChoose(option) }, label)
                        else Checkbox(option.selected, { onChoose(option) }, label)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExamClassesSheet(local: ExamViewModel.ImportState, route: ExamClassesRoute) {
    val option = local.options.firstOrNull { it.row == route.row }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    ExamSheet {
        if (option != null) {
            val exam = option.exam
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ExamTitle(exam, originalName = option.originalName)
                if (exam.courseId.isNotBlank()) Text(
                    stringResource(Res.string.course_code_value, exam.courseId),
                    style = type.bodyMedium, color = colors.onSurfaceVariant,
                )
            }
        }
        AnimatedLazyColumn(
            Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = examListPadding(),
        ) {
            if (option != null) item {
                val exam = option.exam
                val date = exam.startTime.date
                val weekday = stringArrayResource(Res.array.days_of_week)[date.dayOfWeek.ordinal]
                Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = MaterialTheme.shapes.large, color = colors.secondaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(Res.string.exam_time), style = type.labelLarge)
                            Text(exam.timeRange(), style = type.headlineMedium)
                            Text("$date · $weekday", style = type.bodyLarge)
                        }
                    }
                    ExamInfoRow(stringResource(Res.string.academic_program_college), option.departments)
                    ExamInfoRow(stringResource(Res.string.campus), option.campuses)
                }
            }
            if (option != null) examClassGroups(option)
            else item { Text(stringResource(Res.string.no_matching_records)) }
        }
    }
}

internal fun LazyListScope.examClassGroups(option: ExamOption) {
    val groups = option.classGroups("")
    val campuses = option.campuses
    if (groups.isEmpty()) item { Text(stringResource(Res.string.no_matching_records)) }
    groups.forEach { (teacher, classes) ->
        stickyHeader {
            val colors = MaterialTheme.colorScheme
            val type = MaterialTheme.typography
            Surface(
                color = if (option.matchesTeacher(teacher)) colors.tertiaryContainer
                    else colors.surfaceContainerHigh,
                shape = MaterialTheme.shapes.medium,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(teacher.ifBlank { stringResource(Res.string.exam_teacher_unknown) },
                        Modifier.weight(1f), style = type.titleSmall)
                    Text(stringResource(Res.string.exam_import_classes, classes.size), style = type.labelMedium)
                }
            }
        }
        items(classes) { group ->
            val colors = MaterialTheme.colorScheme
            val type = MaterialTheme.typography
            val places = option.classCampuses[teacher to group].orEmpty()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(group, Modifier.weight(1f), style = type.bodyMedium)
                if (campuses.size > 1 && places.isNotEmpty() && places.none { group.startsWith(it) }) {
                    Text(places.joinToString("、"), style = type.labelMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
internal fun ExamInfoRow(label: String, values: Set<String>) {
    if (values.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(values.joinToString("、"), style = MaterialTheme.typography.bodyMedium)
    }
}
