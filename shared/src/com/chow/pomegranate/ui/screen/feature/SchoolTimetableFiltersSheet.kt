package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.LocalResultEventBus
import com.chow.pomegranate.Res
import com.chow.pomegranate.any_week
import com.chow.pomegranate.apply_filters
import com.chow.pomegranate.choose_named_item
import com.chow.pomegranate.class_group
import com.chow.pomegranate.class_period
import com.chow.pomegranate.classroom
import com.chow.pomegranate.days_of_week
import com.chow.pomegranate.days_of_week_abbr
import com.chow.pomegranate.displayed_as
import com.chow.pomegranate.enter_or_choose
import com.chow.pomegranate.filter_timetable
import com.chow.pomegranate.instructor
import com.chow.pomegranate.no_filter_for
import com.chow.pomegranate.periods
import com.chow.pomegranate.reset
import com.chow.pomegranate.service.academic.affairs.model.Section
import com.chow.pomegranate.ui.component.LocalClassroomReplacements
import com.chow.pomegranate.ui.component.PomTextField
import com.chow.pomegranate.ui.component.StudyDetailRoute
import com.chow.pomegranate.ui.component.sheetInset
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.week
import com.chow.pomegranate.week_number
import com.chow.pomegranate.weekday
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

@Serializable
data class SchoolTimetableFiltersRoute(
    val filters: SchoolTimetableFilters,
    val options: SchoolTimetableFilterOptions
) : NavKey

data class SchoolTimetableFilterResult(val filters: SchoolTimetableFilters)

@Composable
internal fun SchoolTimetableFiltersSheet(route: SchoolTimetableFiltersRoute) {
    val backStack = LocalBackStack.current
    val results = LocalResultEventBus.current
    var teacher by rememberSaveable { mutableStateOf(route.filters.teacher) }
    var classroom by rememberSaveable { mutableStateOf(route.filters.classroom) }
    var clazz by rememberSaveable { mutableStateOf(route.filters.clazz) }
    var weekday by rememberSaveable { mutableStateOf(route.filters.weekday) }
    var sectionName by rememberSaveable { mutableStateOf(route.filters.section?.name) }
    var week by rememberSaveable { mutableStateOf(route.filters.week) }
    val weekdays = stringArrayResource(Res.array.days_of_week)
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = 720.dp)) {
        val inset = maxWidth.sheetInset()
        val available = (maxWidth - inset * 2) / LocalDensity.current.fontScale.coerceAtLeast(1f)
        Column(Modifier.fillMaxWidth()) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(horizontal = inset).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(Res.string.filter_timetable), style = MaterialTheme.typography.titleLarge)
                SchoolFilterText(Res.string.instructor, teacher, route.options.teachers) { teacher = it }
                SchoolFilterText(Res.string.classroom, classroom, route.options.classrooms) { classroom = it }
                SchoolFilterText(Res.string.class_group, clazz, route.options.classes) { clazz = it }
                CourseFilterOptions(
                    label = stringResource(Res.string.weekday),
                    options = stringArrayResource(Res.array.days_of_week_abbr),
                    descriptions = weekdays,
                    selected = weekday?.minus(1),
                    columns = if (available >= 304.dp) 7 else 4,
                    round = true,
                    compact = true,
                ) { index -> weekday = (index + 1).takeUnless { it == weekday } }
                CourseFilterOptions(
                    label = stringResource(Res.string.periods),
                    options = Section.entries.map { it.toString() },
                    descriptions = Section.entries.map { stringResource(Res.string.class_period, it) },
                    selected = sectionName?.let { Section.valueOf(it).ordinal },
                    columns = when {
                        available >= 288.dp -> 6
                        available >= 160.dp -> 3
                        else -> 2
                    },
                    compact = true,
                ) { index -> sectionName = Section.entries[index].name.takeUnless { it == sectionName } }
                FilterChoice(
                    stringResource(Res.string.week),
                    week?.let { stringResource(Res.string.week_number, it) } ?: stringResource(Res.string.any_week),
                    listOf(stringResource(Res.string.any_week)) + (1..route.options.maxWeek).map {
                        stringResource(Res.string.week_number, it)
                    },
                    onSelect = { week = it.takeIf { it > 0 } },
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(onClick = {
                    teacher = ""
                    classroom = ""
                    clazz = ""
                    weekday = null
                    sectionName = null
                    week = null
                }) { Text(stringResource(Res.string.reset)) }
                Button(onClick = {
                    val filters = SchoolTimetableFilters(
                        teacher, classroom, clazz, weekday, sectionName?.let(Section::valueOf), week
                    ).normalized()
                    results.sendResult(SchoolTimetableFilterResult(filters))
                    backStack.removeLastOrNull()
                    // 旧详情包含筛选前的课次。
                    if ((backStack.lastOrNull() as? StudyDetailRoute)?.schoolTimetable != null) {
                        backStack.removeLastOrNull()
                    }
                }, Modifier.weight(1f)) { Text(stringResource(Res.string.apply_filters)) }
            }
        }
    }
}

@Composable
private fun SchoolFilterText(
    field: StringResource,
    value: String,
    options: List<String>,
    onChange: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val rules = LocalClassroomReplacements.current
    val label = stringResource(field)
    val isClassroom = field == Res.string.classroom
    fun display(option: String) = if (isClassroom) rules.format(option) else option
    Box(Modifier.fillMaxWidth()) {
        PomTextField(
            value,
            onChange,
            Modifier.fillMaxWidth(),
            label = label,
            placeholder = stringResource(Res.string.enter_or_choose, label),
            supportingText = if (display(value) != value) stringResource(
                Res.string.displayed_as,
                display(value)
            ) else null,
            trailingIcon = if (options.isNotEmpty()) ({
                IconButton(onClick = { expanded = true }) {
                    Icon(
                        Icons.Rounded.ExpandMore,
                        stringResource(Res.string.choose_named_item, label)
                    )
                }
            }) else null
        )
        DropdownMenu(
            expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 280.dp).widthIn(min = 200.dp, max = 360.dp)
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.no_filter_for, label)) },
                onClick = { onChange(""); expanded = false })
            options.filter {
                value.isBlank() || value.trim() in options || it.contains(
                    value.trim(),
                    ignoreCase = true
                ) || display(it).contains(value.trim(), ignoreCase = true) ||
                        isClassroom && rules.matches(it, value.trim())
            }.forEach { option ->
                DropdownMenuItem(
                    text = { Text(display(option)) },
                    onClick = { onChange(option); expanded = false })
            }
        }
    }
}
