package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.campus_canton
import com.chow.pomegranate.campus_foshan
import com.chow.pomegranate.close_details
import com.chow.pomegranate.course_selected
import com.chow.pomegranate.credit_count
import com.chow.pomegranate.dropped_at
import com.chow.pomegranate.favorite_course
import com.chow.pomegranate.favorite_failed
import com.chow.pomegranate.favorites
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.academicError
import com.chow.pomegranate.original_classroom
import com.chow.pomegranate.remove_named_item
import com.chow.pomegranate.repository.CourseSelectionWorkspace
import com.chow.pomegranate.service.academic.affairs.model.CourseSelectCategory
import com.chow.pomegranate.service.academic.affairs.model.SelectableCourse
import com.chow.pomegranate.repository.credit
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.campusmap.CampusMapLocationText
import com.chow.pomegranate.ui.screen.campusmap.campusInLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Serializable
data class CourseFavoriteTarget(val ownerKey: String, val course: SelectableCourse, val category: CourseSelectCategory)

internal val StudyDetailRoute.isSelectionCourse: Boolean
    get() = when (id.substringBefore(':')) {
        "select", "selected", "selected-table", "history", "course-drop" -> ':' in id
        else -> false
    }

/** 同一格的课程共用一个导航目的地。切换时连同课程操作和可滚动内容一起切换。 */
@Composable
internal fun CourseSelectionDetail(route: AdaptiveStudyDetailRoute) {
    val stack = LocalBackStack.current
    val pane = isStudyTwoPane()
    val courses = remember(route) { listOf(route.detail) + route.alternatives }
    var index by rememberSaveable(route) { mutableIntStateOf(0) }
    val detail = courses.getOrNull(index) ?: route.detail
    BoxWithConstraints(
        if (pane) Modifier.fillMaxSize().safeDrawingPadding() else Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val inset = if (maxWidth < 360.dp) 16.dp else 24.dp
        val pinAction = maxHeight >= 420.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
            if (courses.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = inset),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(courses) { position, course ->
                        FilterChip(
                            selected = index == position,
                            onClick = { index = position },
                            label = { Text(courseNameText(course.title)) },
                        )
                    }
                }
            }
            key(detail) {
                Column(
                    Modifier.weight(1f, fill = pane).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = inset)
                        .padding(top = if (pane) 20.dp else 4.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                courseNameText(detail.title), Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineSmall,
                            )
                            CourseSummary(detail)
                        }
                        route.favoriteTarget?.let { CourseFavoriteButton(it) }
                        if (pane) IconButton(onClick = {
                            if (stack.lastOrNull() == route) stack.removeLastOrNull()
                        }) {
                            Icon(Icons.Rounded.Close, stringResource(Res.string.close_details))
                        }
                    }
                    CourseDetailBody(detail)
                    if (!pinAction && detail.action != null) StudyCourseActionButton(detail)
                }
                if (pinAction && detail.action != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    StudyCourseActionButton(detail, Modifier.padding(horizontal = inset, vertical = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun CourseFavoriteButton(target: CourseFavoriteTarget) {
    val workspace = koinInject<CourseSelectionWorkspace>()
    val work by workspace.state.collectAsState()
    val scope = LocalAppCoroutineScope.current ?: rememberCoroutineScope()
    val snackbar = LocalSnackbarHostState.current
    val language = LocalAppLanguage.current
    val checked = work.favorites.any { it.course.id == target.course.id }
    IconToggleButton(
        checked = checked,
        enabled = !work.running && !work.expired && work.key.isNotEmpty() && work.key == target.ownerKey,
        onCheckedChange = {
            scope.launch {
                try {
                    workspace.toggleFavorite(target.course, target.category.name, target.ownerKey)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    snackbar.showSnackbar(language.academicError(failure, Res.string.favorite_failed))
                }
            }
        },
        colors = IconButtonDefaults.iconToggleButtonColors(checkedContentColor = MaterialTheme.colorScheme.tertiary),
    ) {
        Icon(
            if (checked) Icons.Rounded.Star else Icons.Outlined.StarBorder,
            if (checked) stringResource(Res.string.remove_named_item, stringResource(Res.string.favorites))
            else stringResource(Res.string.favorite_course, target.course.name),
        )
    }
}

@Composable
internal fun CourseCreditBadge(credits: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Text(
            stringResource(Res.string.credit_count, credits),
            Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun CourseSummary(detail: StudyDetailRoute) {
    val fields = detail.sections.flatMap { it.fields }
    val status = fields.firstOrNull { it.label == "选课状态" }?.let { courseStatusText(it.value) }
        ?: if (detail.id.startsWith("selected:")) stringResource(Res.string.course_selected) else null
    val teacher = detail.action?.teacher ?: fields.firstOrNull { it.label == "教师" }?.value.orEmpty()
    val credits = detail.action?.let { credit(it.credits) } ?: fields.firstOrNull { it.label == "学分" }?.value
    val summary = if (credits == null) detail.summary else teacher
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (summary.isNotBlank()) Text(
            summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (credits != null) CourseCreditBadge(credits)
        if (status != null) Text(
            status, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        )
    }
    if (detail.id.startsWith("history:") && credits != null) {
        Text(detail.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CourseDetailBody(detail: StudyDetailRoute) {
    val fields = remember(detail) { detail.sections.flatMap { it.fields } }
    fun value(label: String) = fields.firstOrNull { it.label == label }?.value
    val dropped = detail.id.startsWith("course-drop:")
    val time = value(if (dropped) "退课时间" else "上课时间")
    val room = value("教室")?.takeUnless { it == "&nbsp;" }
    val campus = value("校区")
    val type = value("退课类型")
    val colors = MaterialTheme.colorScheme
    if (time != null || room != null || campus != null || type != null) {
        Surface(
            Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.secondaryContainer,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (dropped) Text(
                    listOfNotNull(stringResource(Res.string.dropped_at), type).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge,
                )
                if (time != null) Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (dropped) Icons.Rounded.History else Icons.Rounded.Schedule, null, Modifier.size(20.dp))
                    SelectionContainer {
                        Text(if (dropped) time.replace('T', ' ').replace(fractionalSeconds, "") else time, style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (room != null || campus != null) CourseLocation(room, campus)
            }
        }
    }
    value("冲突说明")?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error) }
    val metadata = fields.filterNot { it.label in courseHeaderFields }
    if (metadata.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 260.dp || LocalDensity.current.fontScale > 1.3f
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            metadata.forEach { field ->
                val label = studyLabel(field.label)
                val style = MaterialTheme.typography.bodyMedium
                if (stacked || field.value.length > 40 || field.classroomSchedule || field.value.contains('\n')) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(label, style = style, color = colors.onSurfaceVariant)
                        StudyFieldValue(field)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), style = style, color = colors.onSurfaceVariant)
                        StudyFieldValue(field, Modifier.weight(2f))
                    }
                }
            }
        }
    }
}

private val fractionalSeconds = Regex("""(?<=:\d\d)\.\d+""")
private val courseHeaderFields = setOf("教师", "学分", "上课时间", "教室", "校区", "选课状态", "冲突说明", "退课时间", "退课类型")

@Composable
private fun CourseLocation(room: String?, campusLabel: String?) {
    val campus = campusInLocation(campusLabel.orEmpty()) ?: campusInLocation(room.orEmpty())
    val campusText = when (campusLabel) {
        "广州校区" -> stringResource(Res.string.campus_canton)
        "佛山校区" -> stringResource(Res.string.campus_foshan)
        else -> campusLabel
    }
    if (room == null) {
        Text(campusText.orEmpty())
        return
    }
    val display = classroomText(room)
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CampusMapLocationText(
                text = listOfNotNull(campusText, display).joinToString(" · "),
                location = room, campus = campus, style = MaterialTheme.typography.titleMedium,
            )
            if (display != room) Text(
                stringResource(Res.string.original_classroom, room),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
