package com.chow.pomegranate.ui.screen.exam

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import androidx.navigation3.runtime.result.ResultEffect
import com.chow.pomegranate.*
import com.chow.pomegranate.repository.TimetableCustomizationRepository
import com.chow.pomegranate.repository.courseKey
import com.chow.pomegranate.repository.coveredBy
import com.chow.pomegranate.repository.lessonKey
import com.chow.pomegranate.repository.timetableOwnerKey
import com.chow.pomegranate.service.academic.affairs.model.CourseExam
import com.chow.pomegranate.service.academic.affairs.model.ExamSchedule
import com.chow.pomegranate.ui.component.AnimatedLazyColumn
import com.chow.pomegranate.ui.component.LocalCourseNameReplacements
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.component.PomTextField
import com.chow.pomegranate.ui.component.PomStateTextField
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.ui.screen.campusmap.CampusMap
import com.chow.pomegranate.ui.screen.campusmap.CampusPlaceMatch
import com.chow.pomegranate.ui.screen.campusmap.campusInLocation
import com.chow.pomegranate.ui.screen.campusmap.campusMapCampusText
import com.chow.pomegranate.ui.screen.campusmap.loadCampusMaps
import com.chow.pomegranate.ui.screen.campusmap.searchPlaces
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.chow.pomegranate.ui.component.courseNameText
import com.chow.pomegranate.utils.runSuspendCatching
import com.chow.pomegranate.utils.timeFormat
import kotlinx.coroutines.launch
import kotlinx.datetime.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import kotlin.time.Clock

@Composable
internal fun ExamEditSheet(
    model: ExamViewModel,
    local: ExamViewModel.ImportState,
    official: ExamSchedule?,
    original: CourseExam?,
    push: (ExamOverlay) -> Unit,
    finish: () -> Unit,
) {
    val names = manualCourseNames(local)
    val courses = remember(local.courses) {
        local.courses.filterNot { it.isAudited }.map { it.name }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val replacements = LocalCourseNameReplacements.current
    val choices = remember(courses, names, replacements) {
        courses.map { ExamCourseChoice(it, replacements.format(it), names[it]) }
    }
    val state by model.uiState.collectAsState()
    val showImports by model.showImportsWithOfficial.collectAsState()
    val displayed = (state as? ExamUiState.Success)?.examSchedule?.takeIf { it.semester == local.term }
    val scheduled = remember(displayed, local, official, showImports, original) {
        val exams = displayed?.exams ?: (official?.exams.orEmpty() + local.manual +
            if (showImports || official?.exams.isNullOrEmpty()) local.exams else emptyList())
        exams.filterNot { it == original }.mapTo(mutableSetOf()) { it.courseName.courseKey() }
    }
    var hideScheduled by rememberSaveable { mutableStateOf(false) }
    val available = if (hideScheduled) choices.filterNot { it.original.courseKey() in scheduled } else choices
    var selected by rememberSaveable { mutableStateOf(original?.courseName.orEmpty()) }
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    val input = query ?: selected
    val resolved = choices.resolveExamCourse(input)
    val courseLabel = query ?: if (resolved.isEmpty()) selected else replacements.format(selected, names[selected])
    val published = displayed?.exams?.filter { it.manualId == null && !it.imported } ?: official?.exams.orEmpty()
    val officialNames = remember(published, replacements) {
        published.map { it.courseName }.distinct().map { ExamCourseChoice(it, replacements.format(it), null) }
    }
    val course = resolved.ifEmpty { officialNames.resolveExamCourse(input) }.ifEmpty { input.trim() }
    val room = rememberTextFieldState(original?.classroom.orEmpty())
    val location = room.text.toString().trim()
    val maps by produceState(emptyMap<Campus, CampusMap>()) {
        value = runSuspendCatching { withContext(Dispatchers.Default) { loadCampusMaps() } }.getOrDefault(emptyMap())
    }
    var building by rememberSaveable { mutableStateOf("") }
    var campusName by rememberSaveable { mutableStateOf(original?.campus?.name) }
    val campus = campusName?.let { Campus.valueOf(it) }
    val rooms = remember(maps, location, campus, building) {
        if (campus == null || location.isBlank() || (building.isNotBlank() && location.startsWith(building))) emptyList()
        else maps.examRooms(location, campus)
    }
    val defaultDay by rememberSaveable {
        val now = Clock.System.now().toLocalDateTime(examZone)
        val nextDay = if (now.time >= LocalTime(8, 40)) 1 else 0
        mutableStateOf(original?.startTime?.date?.toEpochDays() ?: (now.date.toEpochDays() + nextDay))
    }
    val cet = matchExamCet(course).takeUnless { original?.courseName == course }
    val matchedDate = cet?.let { cetDate(it, local.term) }
    var pickedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickedStart by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickedEnd by rememberSaveable { mutableStateOf<Int?>(null) }
    ResultEffect<ExamTimeSelection> { if (it.start) pickedStart = it.seconds else pickedEnd = it.seconds }
    ResultEffect<ExamDateSelection> { pickedDay = it.date.toEpochDays() }
    val needsDate = cet != null && pickedDay == null && matchedDate == null
    val oral = cet != null && cet.start == null
    val needsTime = oral && (pickedStart == null || pickedEnd == null)
    val date = LocalDate.fromEpochDays(pickedDay ?: matchedDate?.toEpochDays() ?: defaultDay)
    val start = pickedStart ?: (cet?.start ?: original?.startTime?.time ?: LocalTime(8, 40)).toSecondOfDay()
    val end = pickedEnd ?: (cet?.end ?: original?.endTime?.time ?: LocalTime(10, 40)).toSecondOfDay()
    val from = LocalTime.fromSecondOfDay(start)
    val to = LocalTime.fromSecondOfDay(end)
    val exam = CourseExam(
        "", course, LocalDateTime(date, from), LocalDateTime(date, to), campus, location,
        customCourse = resolved.isEmpty(),
    )
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    var activeField by remember { mutableIntStateOf(0) }
    // Only lift the sheet by the part of the keyboard that overlaps the active row.
    val gap = with(LocalDensity.current) { 12.dp.roundToPx() }
    val belowField by remember(list, gap) {
        derivedStateOf {
            val layout = list.layoutInfo
            val row = layout.visibleItemsInfo.firstOrNull { it.index == activeField }
            // With fill = false, viewportEndOffset can exceed the measured list height.
            if (row == null) 0 else (layout.viewportSize.height - row.offset - row.size - gap).coerceAtLeast(0)
        }
    }
    ExamSheet(Modifier.windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets(bottom = belowField)))) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(if (original == null) Res.string.exam_add else Res.string.exam_edit), style = type.titleLarge)
                Text(local.term.toString(), style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            Button(enabled = !busy && course.isNotBlank() && !needsDate && !needsTime && start < end, onClick = {
                busy = true
                scope.launch {
                    runSuspendCatching { model.updateManual(local, original, exam) }
                        .onSuccess { finish() }.onFailure { failed = true }
                    busy = false
                }
            }) {
                if (busy) PomLoadingIndicator(size = ButtonDefaults.IconSize)
                else Text(stringResource(Res.string.save))
            }
        }
        AnimatedLazyColumn(
            Modifier.weight(1f, fill = false), state = list,
            contentPadding = PaddingValues(bottom = 16.dp + examBottomInset()),
        ) {
            item {
                ExamCourseInput(
                    choices = available,
                    hasTimetable = choices.isNotEmpty(),
                    onFocus = { activeField = 0 },
                    value = courseLabel,
                    enabled = !busy,
                    onInput = { query = it; selected = "" },
                    onChoose = { selected = it; query = null },
                )
                ExamHint(
                    if (course.isNotBlank() && exam.coveredBy(published)) stringResource(Res.string.exam_conflict) else null,
                    colors.onSurfaceVariant,
                )
                val hint = when {
                    cetName(input) in listOf("cet", "四六级", "英语四六级") -> stringResource(Res.string.exam_cet_level)
                    needsDate -> stringResource(Res.string.exam_cet_check)
                    needsTime -> stringResource(Res.string.exam_cet_oral, date.toString())
                    cet != null -> stringResource(Res.string.exam_cet_match, date.toString(), exam.timeRange())
                    else -> null
                }
                ExamHint(hint, colors.primary)
            }
            item {
                if (choices.isEmpty()) Spacer(Modifier.height(12.dp)) else ExamFilterCheckbox(
                    label = stringResource(Res.string.exam_hide_scheduled),
                    checked = hideScheduled,
                    enabled = !busy,
                    onCheckedChange = { hideScheduled = it },
                )
                ExamCampusField(campus, enabled = !busy) {
                    campusName = it?.name
                    building = ""
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                var focused by remember { mutableStateOf(false) }
                var dismissed by remember(location, campus) { mutableStateOf(false) }
                Box(Modifier.fillMaxWidth()) {
                    PomStateTextField(
                        room, Modifier.fillMaxWidth().onFocusChanged {
                            focused = it.hasFocus
                            if (focused) activeField = 2
                        },
                        label = stringResource(Res.string.exam_classroom),
                        placeholder = stringResource(Res.string.exam_optional), enabled = !busy,
                    )
                    ExamSuggestions(focused && !dismissed && rooms.isNotEmpty(), focused, { dismissed = true }) {
                        rooms.forEach { match ->
                            DropdownMenuItem(
                                text = { Text(match.examRoom) },
                                trailingIcon = { Text(campusMapCampusText(match.campus)) },
                                onClick = {
                                    building = match.place.name
                                    room.setTextAndPlaceCursorAtEnd(match.examRoom)
                                    dismissed = true
                                },
                            )
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                ExamField(Icons.Rounded.CalendarToday, stringResource(Res.string.exam_date),
                    if (needsDate) stringResource(Res.string.select_date) else date.toString()
                ) {
                    push(ExamDateRoute(local.ownerKey, date))
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ExamTimeField(stringResource(Res.string.exam_start), from.takeUnless { oral && pickedStart == null }) {
                        push(ExamTimeRoute(local.ownerKey, true, start))
                    }
                    ExamTimeField(stringResource(Res.string.exam_end), to.takeUnless { oral && pickedEnd == null }) {
                        push(ExamTimeRoute(local.ownerKey, false, end))
                    }
                }
                ExamHint(if (!needsTime && start >= end) stringResource(Res.string.exam_invalid_time) else null, colors.error)
                ExamHint(if (failed) stringResource(Res.string.exam_import_failed) else null, colors.error)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExamHint(message: String?, color: Color) {
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = message,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = {
            (fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()))
                .using(SizeTransform { _, _ -> motion.fastSpatialSpec() })
        },
        label = "Exam hint",
    ) { text ->
        if (text != null) Text(
            text, Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(top = 6.dp),
            style = MaterialTheme.typography.bodySmall, color = color,
        )
    }
}

internal data class ExamCourseChoice(val original: String, val shortName: String, val custom: String?) {
    val label get() = custom ?: shortName
    fun matches(text: String) = original.contains(text, true) || shortName.contains(text, true) || label.contains(text, true)
}

internal fun List<ExamCourseChoice>.resolveExamCourse(input: String): String {
    val text = input.trim()
    if (text.isEmpty()) return ""
    return firstOrNull { it.original == text }?.original ?: singleOrNull {
        it.original.equals(text, true) || it.shortName.equals(text, true) || it.label.equals(text, true)
    }?.original.orEmpty()
}

internal val CampusPlaceMatch.examRoom get() = place.name + room.orEmpty().uppercase()

internal fun Map<Campus, CampusMap>.examRooms(input: String, campus: Campus? = null): List<CampusPlaceMatch> {
    val specified = campusInLocation(input)
    if (specified != null && campus != null && campus != specified) return emptyList()
    return searchPlaces(input, campus ?: specified, matchLocation = specified != null)
}

@Composable
private fun ExamCampusField(campus: Campus?, enabled: Boolean, onSelect: (Campus?) -> Unit) {
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(Res.string.campus), Modifier.padding(start = 4.dp),
            style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant,
        )
        Box {
            Surface(
                onClick = { focus.clearFocus(); expanded = true }, enabled = enabled,
                shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow,
                border = BorderStroke(0.5.dp, colors.outlineVariant),
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (campus == null) stringResource(Res.string.exam_optional) else campusMapCampusText(campus),
                        Modifier.weight(1f), color = if (campus == null) colors.onSurfaceVariant else colors.onSurface,
                    )
                    if (campus != null) IconButton(onClick = { onSelect(null) }, enabled = enabled) {
                        Icon(Icons.Rounded.Close, stringResource(Res.string.exam_clear_campus))
                    }
                    Icon(Icons.Rounded.ExpandMore, stringResource(Res.string.choose_named_item, stringResource(Res.string.campus)))
                }
            }
            DropdownMenu(expanded, { expanded = false }) {
                Campus.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(campusMapCampusText(option)) },
                        onClick = { onSelect(option); expanded = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun ExamSuggestions(
    expanded: Boolean,
    focused: Boolean,
    dismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val position = if (focused) MenuAnchorPosition.Above else MenuAnchorPosition.Below
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = dismiss,
        popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(position),
        properties = PopupProperties(focusable = !focused),
    ) {
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 4.dp) {
            Column(
                Modifier.widthIn(min = 220.dp, max = 340.dp).heightIn(max = 256.dp)
                    .verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun ExamCourseInput(
    choices: List<ExamCourseChoice>,
    hasTimetable: Boolean,
    onFocus: () -> Unit,
    value: String,
    enabled: Boolean,
    onInput: (String) -> Unit,
    onChoose: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    val options = if (showAll) choices else choices.filter { it.matches(value.trim()) }
    val labels = remember(choices) {
        val counts = choices.groupingBy { it.label }.eachCount()
        choices.associateWith { if (counts[it.label] == 1) it.label else it.original }
    }
    Box(Modifier.fillMaxWidth()) {
        PomTextField(
            value,
            onValueChange = {
                onInput(it)
                showAll = false
                expanded = it.isNotBlank()
            },
            modifier = Modifier.fillMaxWidth()
                .onFocusChanged {
                    if (it.hasFocus) onFocus()
                    if (!it.hasFocus) expanded = false
                    focused = it.hasFocus
                },
            label = stringResource(Res.string.course_name),
            placeholder = stringResource(Res.string.course_name_hint),
            enabled = enabled,
            trailingIcon = {
                Row {
                    if (value.isNotEmpty()) IconButton(onClick = {
                        expanded = false
                        onInput("")
                    }, enabled = enabled) {
                        Icon(Icons.Rounded.Close, stringResource(Res.string.search_clear))
                    }
                    if (hasTimetable) IconButton(enabled = enabled, onClick = {
                        showAll = true
                        expanded = true
                    }) {
                        Icon(Icons.Rounded.ExpandMore, stringResource(Res.string.exam_pick_course))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        ExamSuggestions(enabled && expanded && hasTimetable && (showAll || options.isNotEmpty()), focused, { expanded = false }) {
            if (options.isEmpty() && showAll) DropdownMenuItem(
                text = { Text(stringResource(Res.string.no_matching_courses)) },
                enabled = false, onClick = {},
            )
            options.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(labels.getValue(choice)) },
                    onClick = {
                        expanded = false
                        focus.clearFocus()
                        onChoose(choice.original)
                    },
                )
            }
        }
    }
}

@Composable
internal fun manualCourseNames(local: ExamViewModel.ImportState): Map<String, String> {
    val owner = local.owner ?: return emptyMap()
    val customizations = koinInject<TimetableCustomizationRepository>()
    val names by produceState(emptyMap<String, String>(), owner, local.term, local.courses) {
        val overrides = customizations.get(timetableOwnerKey(owner.userId, local.term))
        value = local.courses.filterNot { it.isAudited }.mapNotNull { course ->
            overrides[course.lessonKey()]?.name?.let { course.name to it }
        }.toMap()
    }
    return names
}

@Composable
private fun ExamField(icon: ImageVector, label: String, value: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun RowScope.ExamTimeField(label: String, value: LocalTime?, onClick: () -> Unit) {
    Box(Modifier.weight(1f)) {
        ExamField(Icons.Rounded.Schedule, label, value?.let { timeFormat.format(it) } ?: "--:--", onClick)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExamTimeDialog(route: ExamTimeRoute, close: () -> Unit, confirm: (Int) -> Unit) {
    val value = LocalTime.fromSecondOfDay(route.seconds)
    val state = rememberTimePickerState(value.hour, value.minute, is24Hour = true)
    var dial by rememberSaveable { mutableStateOf(false) }
    TimePickerDialog(
        onDismissRequest = close,
        title = {
            Text(stringResource(if (route.start) Res.string.exam_start else Res.string.exam_end),
                style = MaterialTheme.typography.labelLarge)
        },
        modeToggleButton = {
            TimePickerDialogDefaults.DisplayModeToggle(
                onDisplayModeChange = { dial = !dial },
                displayMode = if (dial) TimePickerDisplayMode.Picker else TimePickerDisplayMode.Input,
            )
        },
        confirmButton = {
            TextButton(onClick = { confirm((state.hour * 60 + state.minute) * 60) }) {
                Text(stringResource(Res.string.confirm))
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(Res.string.cancel)) } },
    ) {
        if (dial) TimePicker(state) else TimeInput(state)
    }
}

@Composable
internal fun ExamRemoveDialog(
    model: ExamViewModel,
    local: ExamViewModel.ImportState,
    exam: CourseExam?,
    close: () -> Unit,
    finish: () -> Unit,
) {
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = close,
        title = {
            if (exam == null) Text(stringResource(Res.string.exam_manual_clear, local.term.toString()))
            else Text(stringResource(Res.string.exam_remove, courseNameText(exam.courseName, manualCourseNames(local)[exam.courseName])))
        },
        text = {
            Text(when {
                failed -> stringResource(Res.string.exam_import_failed)
                exam == null -> stringResource(Res.string.exam_manual_warning, local.manual.size)
                else -> "${exam.startTime.date} · ${exam.timeRange()}"
            })
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    runSuspendCatching {
                        if (exam == null) model.clearManual(local) else model.updateManual(local, exam, null)
                    }.onSuccess { finish() }.onFailure { failed = true }
                    busy = false
                }
            }) { Text(stringResource(Res.string.delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = close) { Text(stringResource(Res.string.cancel)) } },
    )
}
