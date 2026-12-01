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
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.LocalResultEventBus
import com.chow.pomegranate.Res
import com.chow.pomegranate.all_conditions
import com.chow.pomegranate.any_period
import com.chow.pomegranate.any_weekday
import com.chow.pomegranate.apply_filters
import com.chow.pomegranate.campus
import com.chow.pomegranate.campus_canton
import com.chow.pomegranate.campus_foshan
import com.chow.pomegranate.class_day
import com.chow.pomegranate.class_period
import com.chow.pomegranate.class_period_filter
import com.chow.pomegranate.course_kind
import com.chow.pomegranate.course_name_or_instructor_only
import com.chow.pomegranate.days_of_week
import com.chow.pomegranate.filter_courses
import com.chow.pomegranate.instructor_or_course
import com.chow.pomegranate.instructor_or_course_hint
import com.chow.pomegranate.no_conflict
import com.chow.pomegranate.no_filter
import com.chow.pomegranate.only_conflict_free_courses
import com.chow.pomegranate.only_courses_with_seats
import com.chow.pomegranate.repository.CourseSearchFilters
import com.chow.pomegranate.reset
import com.chow.pomegranate.search_name_or_instructor
import com.chow.pomegranate.seats_available
import com.chow.pomegranate.service.academic.affairs.model.CourseSelectCategory
import com.chow.pomegranate.service.academic.affairs.model.Section
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.ui.component.PomTextField
import com.chow.pomegranate.ui.navigation.LocalBackStack
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

@Serializable
data class CourseFiltersRoute(
    val category: CourseSelectCategory,
    val filters: CourseSearchFilters
) : NavKey

data class CourseFilterSelection(
    val category: CourseSelectCategory,
    val filters: CourseSearchFilters
)

@Composable
internal fun CourseSearchFilters.summary(category: CourseSelectCategory): String {
    val weekdayLabels = stringArrayResource(Res.array.days_of_week)
    if (category == CourseSelectCategory.Basic || category == CourseSelectCategory.Optional) return stringResource(
        Res.string.search_name_or_instructor
    )
    return buildList {
        if (teacher.isNotBlank()) add(teacher)
        weekday?.let { add(weekdayLabels[it - 1]) }
        section?.let { add(stringResource(Res.string.class_period, it)) }
        if (category == CourseSelectCategory.General) campus?.let { add(stringResource(if (it == Campus.Canton) Res.string.campus_canton else Res.string.campus_foshan)) }
        if (filterFull) add(stringResource(Res.string.seats_available))
        if (filterConflicts) add(stringResource(Res.string.no_conflict))
    }.joinToString(" · ").ifBlank { stringResource(Res.string.all_conditions) }
}

@Composable
internal fun CourseFiltersSheet(route: CourseFiltersRoute) {
    val backStack = LocalBackStack.current
    val results = LocalResultEventBus.current
    var categoryName by rememberSaveable { mutableStateOf(route.category.name) }
    var teacher by rememberSaveable { mutableStateOf(route.filters.teacher) }
    var weekday by rememberSaveable { mutableStateOf(route.filters.weekday) }
    var sectionName by rememberSaveable { mutableStateOf(route.filters.section?.name) }
    var campusName by rememberSaveable { mutableStateOf(route.filters.campus?.name) }
    var full by rememberSaveable { mutableStateOf(route.filters.filterFull) }
    var conflicts by rememberSaveable { mutableStateOf(route.filters.filterConflicts) }
    val category = CourseSelectCategory.valueOf(categoryName)
    val weekdayLabels = stringArrayResource(Res.array.days_of_week)
    val extended =
        category != CourseSelectCategory.Basic && category != CourseSelectCategory.Optional
    Column(Modifier.fillMaxWidth().heightIn(max = 720.dp)) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                stringResource(Res.string.filter_courses),
                style = MaterialTheme.typography.titleLarge
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(Res.string.course_kind),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CourseSelectCategory.entries.forEach { item ->
                        FilterChip(
                            category == item,
                            onClick = { categoryName = item.name },
                            label = { Text(stringResource(item.label)) })
                    }
                }
            }
            if (extended) {
                PomTextField(
                    teacher,
                    { teacher = it },
                    Modifier.fillMaxWidth(),
                    label = stringResource(Res.string.instructor_or_course),
                    placeholder = stringResource(Res.string.instructor_or_course_hint)
                )
                // FlowRow 会在大字体和窄屏自动换行，选择器没有固定高度。
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FilterChoice(
                        stringResource(Res.string.class_day),
                        weekday?.let { weekdayLabels[it - 1] }
                            ?: stringResource(Res.string.any_weekday),
                        listOf(stringResource(Res.string.any_weekday)) + weekdayLabels,
                        onSelect = { weekday = it.takeIf { it > 0 } })
                    FilterChoice(
                        stringResource(Res.string.class_period_filter),
                        sectionName?.let {
                            stringResource(
                                Res.string.class_period,
                                Section.valueOf(it)
                            )
                        } ?: stringResource(Res.string.any_period),
                        listOf(stringResource(Res.string.any_period)) + Section.entries.map {
                            stringResource(
                                Res.string.class_period,
                                it
                            )
                        },
                        onSelect = { sectionName = Section.entries.getOrNull(it - 1)?.name })
                }
                if (category == CourseSelectCategory.General) Column(
                    verticalArrangement = Arrangement.spacedBy(
                        8.dp
                    )
                ) {
                    Text(
                        stringResource(Res.string.campus),
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(null, Campus.Canton, Campus.Foshan).forEach { campus ->
                            FilterChip(
                                campusName == campus?.name, onClick = { campusName = campus?.name },
                                label = {
                                    Text(
                                        when (campus) {
                                            Campus.Canton -> stringResource(Res.string.campus_canton); Campus.Foshan -> stringResource(
                                            Res.string.campus_foshan
                                        ); null -> stringResource(Res.string.no_filter)
                                        }
                                    )
                                })
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterSwitch(stringResource(Res.string.only_courses_with_seats), full) {
                        full = !full
                    }
                    FilterSwitch(
                        stringResource(Res.string.only_conflict_free_courses),
                        conflicts
                    ) { conflicts = !conflicts }
                }
            } else Text(
                stringResource(Res.string.course_name_or_instructor_only),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = {
                categoryName = CourseSelectCategory.General.name
                teacher = ""; weekday = null; sectionName = null; campusName = null; full =
                true; conflicts = true
            }) { Text(stringResource(Res.string.reset)) }
            Button(onClick = {
                val filters = CourseSearchFilters(
                    teacher,
                    weekday,
                    sectionName?.let(Section::valueOf),
                    campusName?.let(Campus::valueOf),
                    full,
                    conflicts
                )
                    .forCategory(category)
                results.sendResult(CourseFilterSelection(category, filters))
                backStack.removeLastOrNull()
            }, modifier = Modifier.weight(1f)) { Text(stringResource(Res.string.apply_filters)) }
        }
    }
}

@Composable
internal fun FilterChoice(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Box {
            FilledTonalButton(onClick = { expanded = true }) {
                Text(value); Spacer(Modifier.width(8.dp)); Icon(Icons.Rounded.ExpandMore, null)
            }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                options.forEachIndexed { index, option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = { expanded = false; onSelect(index) })
                }
            }
        }
    }
}

@Composable
private fun FilterSwitch(label: String, checked: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.semantics {
            role = Role.Switch; toggleableState = ToggleableState(checked)
        },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked, onCheckedChange = null)
        }
    }
}
