package com.chow.pomegranate.ui.screen.main.timetable

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.audit_course_no_periods
import com.chow.pomegranate.repository.lesson
import com.chow.pomegranate.repository.ownerKey
import com.chow.pomegranate.ui.component.courseNameText
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SemesterGrid(route: TimetableImageRoute, style: TimetableCardStyle) {
    val table = route.timetable
    val display = remember(table, route.week, route.customizations) {
        TimetableDisplay.of(table.courses, route.week, includeOtherWeeks = true, customizations = route.customizations)
    }
    val unscheduled = table.courses.filter { course -> course.sections.none { it in 1..TIMETABLE_ROW_COUNT * 2 } }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            TimetableWeekPage(
                display, table, route.customizations, style.courseColors(table.courses, MaterialTheme.colorScheme),
                route.week, route.campus,
            )
        }
        if (unscheduled.isNotEmpty()) {
            val names = unscheduled.map {
                courseNameText(it.name, route.customizations[it.lesson(table.ownerKey()).key]?.name)
            }
            Text(
                stringResource(Res.string.audit_course_no_periods) + " · " + names.joinToString(" · "),
                Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
