package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.LocalResultEventBus
import com.chow.pomegranate.Res
import com.chow.pomegranate.all_conditions
import com.chow.pomegranate.apply_filters
import com.chow.pomegranate.campus
import com.chow.pomegranate.campus_canton
import com.chow.pomegranate.campus_foshan
import com.chow.pomegranate.class_period
import com.chow.pomegranate.clear_search
import com.chow.pomegranate.course_name_or_instructor_only
import com.chow.pomegranate.days_of_week
import com.chow.pomegranate.days_of_week_abbr
import com.chow.pomegranate.filter_courses
import com.chow.pomegranate.instructor_or_course_hint
import com.chow.pomegranate.no_conflict
import com.chow.pomegranate.no_filter
import com.chow.pomegranate.only_conflict_free_courses
import com.chow.pomegranate.only_courses_with_seats
import com.chow.pomegranate.periods
import com.chow.pomegranate.repository.CourseSearchFilters
import com.chow.pomegranate.reset
import com.chow.pomegranate.search_name_or_instructor
import com.chow.pomegranate.seats_available
import com.chow.pomegranate.service.academic.affairs.model.CourseSelectCategory
import com.chow.pomegranate.service.academic.affairs.model.Section
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.ui.component.PomTextField
import com.chow.pomegranate.ui.component.sheetInset
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.weekday
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

@Serializable
data class CourseFiltersRoute(
    val category: CourseSelectCategory,
    val filters: CourseSearchFilters,
    val preferenceMode: Boolean = false,
) : NavKey

internal val CourseSelectCategory.supportsCourseFilters: Boolean
    get() = this != CourseSelectCategory.Basic && this != CourseSelectCategory.Optional

data class CourseFilterSelection(
    val category: CourseSelectCategory,
    val filters: CourseSearchFilters
)

@Composable
internal fun CourseSearchFilters.summary(category: CourseSelectCategory): String {
    val weekdayLabels = stringArrayResource(Res.array.days_of_week)
    if (!category.supportsCourseFilters) return stringResource(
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
    if (!route.category.supportsCourseFilters) {
        Text(
            stringResource(Res.string.course_name_or_instructor_only),
            Modifier.padding(24.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        return
    }
    var teacher by rememberSaveable { mutableStateOf(route.filters.teacher) }
    var weekday by rememberSaveable { mutableStateOf(route.filters.weekday) }
    var sectionName by rememberSaveable { mutableStateOf(route.filters.section?.name) }
    var campusName by rememberSaveable { mutableStateOf(route.filters.campus?.name) }
    var full by rememberSaveable { mutableStateOf(route.filters.filterFull && !route.preferenceMode) }
    var conflicts by rememberSaveable { mutableStateOf(route.filters.filterConflicts) }
    val days = stringArrayResource(Res.array.days_of_week)
    val shortDays = stringArrayResource(Res.array.days_of_week_abbr)
    val periods = Section.entries.map { stringResource(Res.string.class_period, it) }
    val any = stringResource(Res.string.no_filter)
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = 720.dp)) {
        val inset = maxWidth.sheetInset()
        val width = maxWidth - inset * 2
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        Column(Modifier.fillMaxWidth()) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(horizontal = inset).padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(Res.string.filter_courses), style = MaterialTheme.typography.titleLarge)
                PomTextField(
                    teacher, { teacher = it }, Modifier.fillMaxWidth(),
                    placeholder = stringResource(Res.string.instructor_or_course_hint),
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = if (teacher.isEmpty()) null else ({
                        IconButton(onClick = { teacher = "" }) {
                            Icon(Icons.Rounded.Clear, stringResource(Res.string.clear_search))
                        }
                    }),
                )
                if (route.category == CourseSelectCategory.General) {
                    val campuses = listOf(null, Campus.Canton, Campus.Foshan)
                    CourseFilterOptions(
                        label = stringResource(Res.string.campus),
                        options = listOf(any, stringResource(Res.string.campus_canton), stringResource(Res.string.campus_foshan)),
                        selected = campuses.indexOfFirst { it?.name == campusName },
                        columns = if (width >= 244.dp * scale) 3 else 1,
                    ) { campusName = campuses[it]?.name }
                }
                CourseFilterOptions(
                    label = stringResource(Res.string.weekday),
                    options = shortDays,
                    descriptions = days,
                    selected = weekday?.minus(1),
                    columns = if (width >= 328.dp * scale) 7 else 4,
                    round = true,
                ) { index -> weekday = (index + 1).takeUnless { it == weekday } }
                CourseFilterOptions(
                    label = stringResource(Res.string.periods),
                    options = periods,
                    selected = sectionName?.let { Section.valueOf(it).ordinal },
                    columns = if (width >= 238.dp * scale) 3 else 2,
                ) { index -> sectionName = Section.entries[index].name.takeUnless { it == sectionName } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!route.preferenceMode) CourseFilterToggle(stringResource(Res.string.only_courses_with_seats), full) {
                        full = !full
                    }
                    CourseFilterToggle(stringResource(Res.string.only_conflict_free_courses), conflicts) {
                        conflicts = !conflicts
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(onClick = {
                    val defaults = CourseSearchFilters()
                    teacher = defaults.teacher
                    weekday = null
                    sectionName = null
                    campusName = null
                    full = defaults.filterFull
                    conflicts = defaults.filterConflicts
                }) { Text(stringResource(Res.string.reset)) }
                Button(onClick = {
                    val filters = CourseSearchFilters(
                        teacher.trim(), weekday, sectionName?.let(Section::valueOf),
                        campusName?.let(Campus::valueOf), full, conflicts,
                    )
                    results.sendResult(CourseFilterSelection(route.category, filters))
                    backStack.removeLastOrNull()
                }, modifier = Modifier.weight(1f)) { Text(stringResource(Res.string.apply_filters)) }
            }
        }
    }
}

@Composable
internal fun CourseFilterOptions(
    label: String,
    options: List<String>,
    selected: Int?,
    columns: Int,
    descriptions: List<String> = options,
    round: Boolean = false,
    compact: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val height = if (compact) 32.dp else 40.dp
    val optionStyle = if (compact) type.labelMedium else type.labelLarge
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = if (compact) type.labelLarge else type.titleSmall)
            if (selected == null) Text(
                stringResource(Res.string.no_filter),
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
            )
        }
        options.indices.chunked(columns).forEach { indices ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                indices.forEach { index ->
                    val active = selected == index
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Surface(
                            selected = active, onClick = { onSelect(index) },
                            shape = if (round) CircleShape else MaterialTheme.shapes.medium,
                            color = if (active) colors.primary else colors.surfaceContainerHigh,
                            contentColor = if (active) colors.onPrimary else colors.onSurface,
                            modifier = (if (round) Modifier.widthIn(max = if (compact) height else 48.dp) else Modifier.fillMaxWidth())
                                .semantics { contentDescription = descriptions[index] },
                        ) {
                            Box(Modifier.fillMaxWidth().heightIn(min = height), contentAlignment = Alignment.Center) {
                                Text(options[index], style = optionStyle, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
                if (indices.size < columns) Spacer(Modifier.weight((columns - indices.size).toFloat()))
            }
        }
    }
}

@Composable
private fun CourseFilterToggle(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (selected) ({
            Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize))
        }) else null,
    )
}

@Composable
internal fun FilterChoice(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Box {
            AssistChip(
                onClick = { expanded = true },
                label = { Text(value, style = MaterialTheme.typography.labelMedium) },
                trailingIcon = { Icon(Icons.Rounded.ExpandMore, null, Modifier.size(16.dp)) },
            )
            DropdownMenu(expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 280.dp)) {
                options.forEachIndexed { index, option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = { expanded = false; onSelect(index) })
                }
            }
        }
    }
}
