package com.chow.pomegranate.ui.component

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.classroom
import com.chow.pomegranate.original_field_value
import com.chow.pomegranate.repository.ClassroomReplacements
import com.chow.pomegranate.repository.NameReplacementTarget
import com.chow.pomegranate.ui.screen.campusmap.CampusMapLocationText
import com.chow.pomegranate.ui.screen.campusmap.campusInLocation
import com.chow.pomegranate.ui.screen.campusmap.loadCampusMaps
import com.chow.pomegranate.ui.screen.campusmap.searchPlaces
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

internal val LocalClassroomReplacements = staticCompositionLocalOf { ClassroomReplacements() }
internal val LocalCourseNameReplacements =
    staticCompositionLocalOf { ClassroomReplacements(target = NameReplacementTarget.Course) }

@Composable
internal fun classroomText(value: String, custom: String? = null): String =
    LocalClassroomReplacements.current.format(value, custom)

@Composable
internal fun courseNameText(value: String, custom: String? = null): String =
    LocalCourseNameReplacements.current.format(value, custom)

@Composable
internal fun studyTitleText(detail: StudyDetailRoute): String =
    if (listOf(
            "plan:",
            "timetable:",
            "select:",
            "selected:",
            "selected-table:"
        ).any { detail.id.startsWith(it) }
    ) courseNameText(detail.title)
    else detail.title

internal val classroomFieldLabels =
    setOf("教室", "原教室", "考场", "考试地点", "上课地点", "地点", "办公室", "办公地点", "科室")

internal val StudyField.isClassroomLocation: Boolean
    get() = classroomLocation || label in classroomFieldLabels

/** 详情保留替换前的原文，复制任一段文字时也能区分显示值与原始值。 */
@Composable
internal fun ClassroomDetailValue(
    value: String,
    modifier: Modifier = Modifier,
    original: String = value,
    label: String = stringResource(Res.string.classroom),
    schedule: Boolean = false,
    applyReplacements: Boolean = true
) {
    val rules = LocalClassroomReplacements.current
    val display =
        if (!applyReplacements) value else if (schedule) rules.formatSchedule(value) else rules.format(
            value
        )
    val location = if (applyReplacements) original else value
    SelectionContainer(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (schedule) ClassroomScheduleValue(display, location)
            else CampusMapLocationText(display, location)
            if (display != original) Text(
                stringResource(Res.string.original_field_value, label, original),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ClassroomScheduleValue(display: String, location: String) {
    val originalLines = remember(location) { location.lines() }
    val linkedLines by produceState(emptySet<Int>(), originalLines) {
        value = emptySet()
        if (originalLines.size > 1) value = try {
            withContext(Dispatchers.Default) {
                val maps = loadCampusMaps()
                originalLines.indices.drop(1).filterTo(mutableSetOf()) { index ->
                    val line = originalLines[index]
                    maps.searchPlaces(line, campusInLocation(line), matchLocation = true).isNotEmpty()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptySet()
        }
    }
    if (linkedLines.isEmpty()) Text(display, style = MaterialTheme.typography.bodyLarge)
    else Column {
        display.lineSequence().forEachIndexed { index, line ->
            if (index in linkedLines) CampusMapLocationText(line, originalLines[index])
            else Text(line, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
