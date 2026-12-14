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
import com.chow.pomegranate.no_notes
import com.chow.pomegranate.not_set
import com.chow.pomegranate.original_field_value
import com.chow.pomegranate.original_name
import com.chow.pomegranate.overlapping_courses
import com.chow.pomegranate.please_retry
import com.chow.pomegranate.repository.*
import com.chow.pomegranate.restore_academic_data
import com.chow.pomegranate.save
import com.chow.pomegranate.save_failed_reason
import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.timetable_notes
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.campusmap.CampusMapLocationText
import com.chow.pomegranate.ui.screen.campusmap.campusInLocation
import com.chow.pomegranate.ui.screen.feature.schoolPeriods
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
    day: Int,
    sources: Map<TimetableCourse, List<TimetableCourse>> = emptyMap(),
): TimetableCourseRoute {
    val lessons = courses.map { it.lesson(timetable.ownerKey()).copy(sources = sources[it].orEmpty()) }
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
    val campus = Campus.entries.getOrNull(
        campusOrdinal?.toIntOrNull() ?: -1
    )
        ?: Campus.Canton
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
    val lessons = remember(current, route.lessons) {
        val live = current?.takeIf { it.ownerKey() == owner }?.courses.orEmpty()
            .map { it.lesson(owner.orEmpty()) }.associateBy { it.key }
        route.lessons.map { if (it.sources.isEmpty()) live[it.key] ?: it else it }
    }
    val times = remember(lessons, campus) { lessons.map { it.meetingTime(campus) } }
    val sharedTime = times.distinct().singleOrNull()
    val header = sharedTime?.label() ?: if (lessons.isEmpty()) route.detail.title
        else stringResource(Res.string.overlapping_courses, lessons.size)
    val modifier = if (pane) Modifier.fillMaxSize().windowInsetsPadding(
        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End + WindowInsetsSides.Bottom)
    ) else Modifier.fillMaxWidth()
    Column(modifier.padding(horizontal = 16.dp).padding(top = if (pane) 12.dp else 0.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(header, style = MaterialTheme.typography.titleMedium)
                sharedTime?.clock?.let { clock ->
                    Text(clock, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (pane) IconButton(onClick = { if (backStack.lastOrNull() == route) backStack.removeLastOrNull() }) {
                Icon(Icons.Outlined.Close, stringResource(Res.string.collapse_course_details), Modifier.size(20.dp))
            }
        }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (lessons.isEmpty()) route.detail.sections.forEach { StudySectionContent(it) }
            lessons.forEachIndexed { index, lesson ->
                key(lesson.key) {
                    PersonalLessonCard(
                        lesson, customizations[lesson.sources.firstOrNull()?.lessonKey() ?: lesson.key], route.week, route.semester, account,
                        time = if (sharedTime == null) times[index] else null,
                    )
                }
            }
        }
    }
}

// 同一格可能包含不同节次，校区不同也会导致实际钟点不同。
internal data class LessonTime(val day: Int, val sections: Set<Int>, val clock: String?)

internal fun TimetableLesson.meetingTime(campus: Campus): LessonTime {
    val location = if (isAudited) classroom?.let(::campusInLocation) ?: campus else campus
    return LessonTime(day, sections.toSet(), timetableTimeFor(sections, location))
}

@Composable
private fun LessonTime.label(): String = stringResource(
    Res.string.weekday_and_period, stringArrayResource(Res.array.days_of_week_abbr)[day], sections.schoolPeriods(),
)

@Composable
private fun PersonalLessonCard(
    lesson: TimetableLesson,
    customization: TimetableCourseCustomization?,
    week: Int,
    semester: Semester?,
    account: LocalAccount?,
    time: LessonTime?,
) {
    val stack = LocalBackStack.current
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val name = courseNameText(lesson.name, customization?.name)
    val original = TimetableCourse(
        lesson.name, lesson.teacher, lesson.weeks, lesson.classroom, DayOfWeek.entries[lesson.day],
        lesson.sections.toSet(), lesson.clazz, lesson.isAudited, lesson.isFromSelection,
    )
    Surface(shape = MaterialTheme.shapes.large, color = colors.surface) {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 4.dp, end = 4.dp)) {
                FlowRow(
                    Modifier.weight(1f).heightIn(min = 48.dp).padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, style = type.titleMedium)
                    if (lesson.isAudited || lesson.isFromSelection) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (lesson.isAudited) colors.tertiaryContainer else colors.primaryContainer,
                            contentColor = if (lesson.isAudited) colors.onTertiaryContainer else colors.onPrimaryContainer,
                        ) {
                            Text(
                                stringResource(if (lesson.isAudited) Res.string.audit_course else Res.string.selection_generated),
                                Modifier.padding(horizontal = 7.dp, vertical = 2.dp), style = type.labelSmall,
                            )
                        }
                    }
                    if (!original.isInWeek(week)) Text(
                        stringResource(Res.string.course_outside_selected_week),
                        style = type.labelMedium, color = colors.onSurfaceVariant,
                    )
                }
                if (lesson.isAudited && account != null && semester != null) {
                    RemoveAuditIconButton(account, semester, original, customization, lesson.sources)
                }
                IconButton(onClick = { stack.add(TimetableEditRoute(lesson, customization)) }) {
                    Icon(Icons.Outlined.Edit, stringResource(Res.string.edit_course_information), Modifier.size(18.dp))
                }
            }
            Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (name != lesson.name) Text(
                    stringResource(Res.string.original_name, lesson.name), style = type.bodySmall, color = colors.onSurfaceVariant,
                )
                if (time != null) Text(
                    listOfNotNull(time.label(), time.clock).joinToString("  ·  "),
                    style = type.titleSmall,
                )
                LessonLocation(lesson, customization)
                if (!lesson.teacher.isNullOrBlank() || lesson.weeks.isNotBlank()) FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    lesson.teacher?.takeIf(String::isNotBlank)?.let { StudyTeacherLinks(it, style = type.bodyMedium) }
                    if (lesson.weeks.isNotBlank()) LessonInfo(Icons.Outlined.DateRange, stringResource(Res.string.week), lesson.weeks)
                }
                lesson.clazz?.takeIf(String::isNotBlank)?.let {
                    LessonInfo(Icons.Outlined.Groups, stringResource(Res.string.class_group), it)
                }
                customization?.note?.takeIf(String::isNotBlank)?.let { note ->
                    HorizontalDivider(color = colors.outlineVariant)
                    LessonInfo(Icons.AutoMirrored.Outlined.Notes, stringResource(Res.string.course_notes), note)
                }
            }
        }
    }
}

@Composable
private fun LessonLocation(lesson: TimetableLesson, customization: TimetableCourseCustomization?) {
    val unset = stringResource(Res.string.not_set)
    val original = lesson.classroom.orEmpty().ifBlank { unset }
    val display = classroomText(original, customization?.classroom).ifBlank { unset }
    SelectionContainer {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            CampusMapLocationText(display, customization?.classroom ?: original, style = MaterialTheme.typography.bodyMedium)
            if (display != original) Text(
                stringResource(Res.string.original_field_value, stringResource(Res.string.classroom), original),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LessonInfo(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, label, Modifier.size(16.dp), tint = color)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodySmall, color = color) }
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
