package com.chow.pomegranate.ui.screen.main.timetable

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.selection_generated
import com.chow.pomegranate.audit_course
import com.chow.pomegranate.class_group
import com.chow.pomegranate.classroom
import com.chow.pomegranate.classroom_example
import com.chow.pomegranate.collapse_course_details
import com.chow.pomegranate.course_details
import com.chow.pomegranate.course_edits_local
import com.chow.pomegranate.course_info_saved
import com.chow.pomegranate.course_name
import com.chow.pomegranate.course_name_hint
import com.chow.pomegranate.course_name_required
import com.chow.pomegranate.course_notes
import com.chow.pomegranate.course_notes_hint
import com.chow.pomegranate.course_outside_selected_week
import com.chow.pomegranate.course_short_name_hint
import com.chow.pomegranate.days_of_week_abbr
import com.chow.pomegranate.displayed_as
import com.chow.pomegranate.edit_course_information
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.instructor
import com.chow.pomegranate.no_notes
import com.chow.pomegranate.not_set
import com.chow.pomegranate.original_name
import com.chow.pomegranate.overlapping_courses
import com.chow.pomegranate.please_retry
import com.chow.pomegranate.repository.*
import com.chow.pomegranate.restore_academic_data
import com.chow.pomegranate.save
import com.chow.pomegranate.save_failed_reason
import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.time
import com.chow.pomegranate.timetable_notes
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.campusmap.campusInLocation
import com.chow.pomegranate.week
import com.chow.pomegranate.weekday_and_period
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.DayOfWeek
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.annotation.KoinViewModel

@Serializable
data class TimetableNotesRoute(val note: String) : NavKey

@Serializable
data class TimetableCourseRoute(
    val detail: StudyDetailRoute,
    val lessons: List<TimetableLesson> = emptyList(),
    val week: Int = 0,
    val semester: Semester? = null,
) : NavKey

@Serializable
data class TimetableEditRoute(
    val lesson: TimetableLesson,
    val customization: TimetableCourseCustomization? = null
) : NavKey

internal fun timetableCourseRoute(
    timetable: Timetable,
    courses: List<TimetableCourse>,
    week: Int,
    row: Int,
    day: Int
): TimetableCourseRoute {
    val lessons = courses.map { it.lesson(timetable.ownerKey()) }
    return TimetableCourseRoute(
        StudyDetailRoute(
            "timetable:$week:$row:$day",
            if (courses.size == 1) courses.first().name else "同一时段的 ${courses.size} 门课程",
            "星期${"一二三四五六日"[day]} · ${row * 2 + 1}-${row * 2 + 2} 节"
        ), lessons, week, timetable.semester
    )
}

@Composable
internal fun TimetableNotesSheet(route: TimetableNotesRoute) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(Res.string.timetable_notes),
            style = MaterialTheme.typography.titleLarge
        )
        SelectionContainer {
            Text(
                route.note.ifBlank { stringResource(Res.string.no_notes) },
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

@Composable
internal fun TimetableCourseSheet(route: TimetableCourseRoute) {
    val backStack = LocalBackStack.current
    val repository = koinInject<TimetableRepository>()
    val customizationRepository = koinInject<TimetableCustomizationRepository>()
    val current by repository.current.collectAsState()
    val preferences = koinInject<AppPreferenceRepository>()
    val campusOrdinal by remember(preferences) { preferences.observe(com.chow.pomegranate.data.local.PreferenceKeys.CAMPUS) }.collectAsState(
        initial = null
    )
    val campus = com.chow.pomegranate.service.foundation.Campus.entries.getOrNull(
        campusOrdinal?.toIntOrNull() ?: -1
    )
        ?: com.chow.pomegranate.service.foundation.Campus.Canton
    val owner = route.lessons.firstOrNull()?.owner
    val account = if (route.lessons.any { it.isAudited }) {
        val session = koinInject<SessionManager>()
        val activeAccount by remember(session) { session.localAccount }.collectAsState(initial = null)
        activeAccount?.takeIf { route.semester?.let { term -> timetableOwnerKey(it.userId, term) } == owner }
    } else null
    val customizations by remember(owner) {
        owner?.let(customizationRepository::observe) ?: kotlinx.coroutines.flow.flowOf(emptyMap())
    }
        .collectAsState(initial = emptyMap())
    val pane = LocalTimetableDetailPane.current
    val weekdays = stringArrayResource(Res.array.days_of_week_abbr)
    Column(
        Modifier.fillMaxSizeIf(pane).verticalScroll(rememberScrollState())
            .then(
                if (pane) Modifier.windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.End
                    )
                ) else Modifier
            )
            .padding(horizontal = 24.dp).padding(top = if (pane) 16.dp else 0.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (pane) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.course_details),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(
                onClick = { backStack.removeLastOrNull() },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Outlined.Close,
                    stringResource(Res.string.collapse_course_details),
                    Modifier.size(20.dp)
                )
            }
        }
        if (route.lessons.size != 1) {
            val title = if (route.lessons.isEmpty()) route.detail.title else stringResource(
                Res.string.overlapping_courses,
                route.lessons.size
            )
            Text(title, style = MaterialTheme.typography.titleLarge)
        }
        if (route.lessons.isEmpty()) {
            route.detail.sections.forEach { StudySectionContent(it) }
        }
        route.lessons.forEach { snapshot ->
            val lesson = current?.takeIf { it.ownerKey() == snapshot.owner }?.courses
                ?.map { it.lesson(snapshot.owner) }?.firstOrNull { it.key == snapshot.key }
                ?: snapshot
            val customization = customizations[lesson.key]
            val original = TimetableCourse(
                lesson.name,
                lesson.teacher,
                lesson.weeks,
                lesson.classroom,
                DayOfWeek.entries[lesson.day],
                lesson.sections.toSet(),
                lesson.clazz,
                lesson.isAudited,
            )
            if (!original.isInWeek(route.week)) Text(
                stringResource(Res.string.course_outside_selected_week),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    courseNameText(lesson.name, customization?.name),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge
                )
                IconButton(onClick = {
                    backStack.add(
                        TimetableEditRoute(
                            lesson,
                            customization
                        )
                    )
                }) { Icon(Icons.Outlined.Edit, stringResource(Res.string.edit_course_information)) }
            }
            if (courseNameText(lesson.name, customization?.name) != lesson.name) Text(
                stringResource(Res.string.original_name, lesson.name),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (lesson.isAudited || lesson.isFromSelection) Text(
                stringResource(if (lesson.isFromSelection) Res.string.selection_generated else Res.string.audit_course),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(
                    Res.string.weekday_and_period,
                    weekdays[lesson.day],
                    lesson.sections.joinToString("、")
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val lessonCampus = if (lesson.isAudited) lesson.classroom?.let(::campusInLocation) ?: campus else campus
                val time = timetableTimeFor(lesson.sections, lessonCampus)
                if (time != null) DetailRow(
                    StudyField(stringResource(Res.string.time), time),
                    Icons.Outlined.Schedule
                )
                DetailRow(
                    StudyField(
                        stringResource(Res.string.classroom),
                        (customization?.classroom
                            ?: lesson.classroom.orEmpty()).ifBlank { stringResource(Res.string.not_set) },
                        originalValue = lesson.classroom.orEmpty()
                            .ifBlank { stringResource(Res.string.not_set) },
                        applyReplacements = customization?.classroom == null,
                        classroomLocation = true,
                    ), Icons.Outlined.LocationOn
                )
                lesson.teacher?.takeIf { it.isNotBlank() }?.let {
                    DetailRow(
                        StudyField(
                            stringResource(Res.string.instructor),
                            it,
                            teacherQuery = it
                        ), Icons.Outlined.PersonOutline
                    )
                }
                DetailRow(
                    StudyField(stringResource(Res.string.week), lesson.weeks),
                    Icons.Outlined.DateRange
                )
                lesson.clazz?.takeIf { it.isNotBlank() }?.let {
                    DetailRow(
                        StudyField(stringResource(Res.string.class_group), it),
                        Icons.Outlined.Groups
                    )
                }
            }
            customization?.note?.takeIf { it.isNotBlank() }?.let { note ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Notes,
                                null,
                                Modifier.size(20.dp)
                            ); Text(
                            stringResource(Res.string.course_notes),
                            style = MaterialTheme.typography.titleSmall
                        )
                        }
                        SelectionContainer {
                            Text(
                                note,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
            if (lesson.isAudited && account != null && route.semester != null) {
                AuditCourseButton(account, route.semester, original, added = true) {
                    if (backStack.lastOrNull() == route) {
                        val remaining = route.lessons - snapshot
                        if (remaining.isEmpty()) backStack.removeLastOrNull()
                        else backStack[backStack.lastIndex] = route.copy(lessons = remaining)
                    }
                }
            }
            if (route.lessons.size > 1) HorizontalDivider()
        }
        if (pane) Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

private fun Modifier.fillMaxSizeIf(pane: Boolean): Modifier =
    if (pane) fillMaxSize() else fillMaxWidth()

@Composable
private fun DetailRow(field: StudyField, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val largeText = LocalDensity.current.fontScale > 1.3f
    if (largeText) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, null, Modifier.size(20.dp)); Text(
            field.label,
            style = MaterialTheme.typography.labelLarge
        )
        }
        StudyFieldValue(field, Modifier.padding(start = 28.dp))
    } else Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = if (field.isClassroomLocation) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            field.label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        StudyFieldValue(field, Modifier.weight(2.4f))
    }
}

@KoinViewModel
class TimetableEditViewModel(private val repository: TimetableCustomizationRepository) :
    ViewModel() {
    fun save(
        lesson: TimetableLesson,
        name: String,
        classroom: String,
        note: String,
        onResult: (Throwable?) -> Unit
    ) {
        viewModelScope.launch {
            try {
                repository.save(lesson, classroom, note, name); onResult(null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                onResult(error)
            }
        }
    }
}

@Composable
internal fun TimetableEditSheet(
    route: TimetableEditRoute,
    viewModel: TimetableEditViewModel = koinViewModel()
) {
    val language = LocalAppLanguage.current
    val backStack = LocalBackStack.current
    val snackbar = LocalSnackbarHostState.current
    val scope = LocalAppCoroutineScope.current ?: rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(route.customization?.name ?: route.lesson.name) }
    var classroom by rememberSaveable {
        mutableStateOf(
            route.customization?.classroom ?: route.lesson.classroom.orEmpty()
        )
    }
    var note by rememberSaveable { mutableStateOf(route.customization?.note.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                stringResource(Res.string.edit_course_information),
                style = MaterialTheme.typography.titleLarge
            )
            PomTextField(
                name,
                { name = it },
                Modifier.fillMaxWidth(),
                label = stringResource(Res.string.course_name),
                placeholder = stringResource(Res.string.course_name_hint),
                singleLine = false,
                enabled = !saving,
                isError = name.isBlank(),
                supportingText = if (name.isBlank()) stringResource(Res.string.course_name_required) else stringResource(
                    Res.string.course_short_name_hint
                )
            )
            val editedRoom =
                classroom.trim().takeUnless { it == route.lesson.classroom.orEmpty().trim() }
            val displayRoom = classroomText(classroom, editedRoom)
            PomTextField(
                classroom,
                { classroom = it },
                Modifier.fillMaxWidth(),
                label = stringResource(Res.string.classroom),
                placeholder = stringResource(Res.string.classroom_example),
                enabled = !saving,
                supportingText = if (displayRoom != classroom) stringResource(
                    Res.string.displayed_as,
                    displayRoom
                ) else null
            )
            PomTextField(
                note,
                { note = it },
                Modifier.fillMaxWidth(),
                label = stringResource(Res.string.course_notes),
                placeholder = stringResource(Res.string.course_notes_hint),
                singleLine = false,
                enabled = !saving
            )
            Text(
                stringResource(Res.string.course_edits_local),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (route.customization != null) TextButton(onClick = {
                name = route.lesson.name; classroom = route.lesson.classroom.orEmpty(); note = ""
            }, enabled = !saving) {
                Text(stringResource(Res.string.restore_academic_data))
            }
        }
        Button(
            onClick = {
                saving = true
                viewModel.save(route.lesson, name, classroom, note) { failure ->
                    saving = false
                    if (failure == null) backStack.removeLastOrNull()
                    scope.launch {
                        snackbar.showSnackbar(
                            if (failure == null) language.text(Res.string.course_info_saved) else language.text(
                                Res.string.save_failed_reason,
                                failure.message ?: language.text(Res.string.please_retry)
                            )
                        )
                    }
                }
            },
            enabled = !saving && name.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(24.dp)
        ) {
            if (saving) PomLoadingIndicator(size = InlineLoadingIndicatorSize) else Text(
                stringResource(Res.string.save)
            )
        }
    }
}
