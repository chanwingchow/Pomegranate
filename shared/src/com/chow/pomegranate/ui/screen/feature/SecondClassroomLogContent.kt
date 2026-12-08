package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.note
import com.chow.pomegranate.point_score
import com.chow.pomegranate.points
import com.chow.pomegranate.points_awarded_at
import com.chow.pomegranate.repository.formatPointChange
import com.chow.pomegranate.semester
import com.chow.pomegranate.ui.component.SecondClassroomLogDetails
import com.chow.pomegranate.ui.component.StudyDetailRoute
import org.jetbrains.compose.resources.stringResource

internal fun StudyDetailRoute.secondClassroomLogDetails(): SecondClassroomLogDetails? {
    secondClassroomLog?.let { return it }
    if (!id.startsWith("extracurricular:log:")) return null

    val fields = sections.firstOrNull { it.title == "获取记录" }?.fields?.associate { it.label to it.value }
        ?: return null
    val score = fields["分数"]?.toDoubleOrNull() ?: return null
    return SecondClassroomLogDetails(fields["分类"].orEmpty(), score, fields["获得时间"].orEmpty(), fields["备注"])
}

@Composable
internal fun SecondClassroomLogContent(title: String, semesterName: String, log: SecondClassroomLogDetails) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val displayTitle = title.ifBlank { log.category }
        if (displayTitle.isNotBlank()) Text(
            displayTitle,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
        )

        Surface(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ) {
            FlowRow(
                Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(Res.string.point_score), style = MaterialTheme.typography.labelLarge)
                    if (log.category.isNotBlank() && log.category != displayTitle) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            secondClassroomCategoryIcon(log.category)?.let { icon ->
                                Icon(icon, contentDescription = null, Modifier.size(18.dp))
                            }
                            Text(log.category, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
                val unit = stringResource(Res.string.points)
                val unitStyle = MaterialTheme.typography.bodyMedium.toSpanStyle()
                Text(
                    buildAnnotatedString {
                        append(formatPointChange(log.score))
                        withStyle(unitStyle) { append(" $unit") }
                    },
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
        }

        if (log.awardedAt.isNotBlank() || semesterName.isNotBlank()) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (log.awardedAt.isNotBlank()) {
                    SecondClassroomLogField(stringResource(Res.string.points_awarded_at), log.awardedAt)
                }
                if (semesterName.isNotBlank()) {
                    SecondClassroomLogField(stringResource(Res.string.semester), semesterName)
                }
            }
        }

        log.note?.takeIf { it.isNotBlank() }?.let { note ->
            HorizontalDivider()
            SelectionContainer {
                SecondClassroomLogField(stringResource(Res.string.note), note, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun SecondClassroomLogField(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.widthIn(min = 112.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
