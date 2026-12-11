package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.chow.pomegranate.Res
import com.chow.pomegranate.class_group
import com.chow.pomegranate.classroom
import com.chow.pomegranate.instructor
import com.chow.pomegranate.time
import com.chow.pomegranate.ui.component.InlineLoadingIndicatorSize
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CourseRemovalDialog(
    title: String,
    message: String,
    confirmLabel: String,
    dismissLabel: String,
    busy: Boolean,
    error: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
    courses: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !busy, dismissOnClickOutside = !busy),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                // 批量退课时保留操作提示；横屏或大字体下让正文整体滚动。
                val compact = maxHeight < 200.dp * LocalDensity.current.fontScale
                val scroll = Modifier.verticalScroll(rememberScrollState())
                Column(
                    modifier = if (compact) scroll else Modifier,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = if (compact) Modifier else Modifier.weight(1f, fill = false).then(scroll),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (error != null) Text(error, color = colors.error)
                        courses()
                    }
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = enabled && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                onClick = onConfirm,
            ) {
                if (busy) {
                    PomLoadingIndicator(size = InlineLoadingIndicatorSize)
                    Spacer(Modifier.width(8.dp))
                }
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(dismissLabel) }
        },
    )
}

@Composable
internal fun CourseRemovalCard(
    name: String,
    schedule: String?,
    teacher: String?,
    room: String?,
    group: String? = null,
    credits: String? = null,
) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                if (credits != null) CourseCreditBadge(credits)
            }
            if (!schedule.isNullOrBlank()) {
                CourseRemovalField(Icons.Outlined.Schedule, stringResource(Res.string.time), schedule)
            }
            if (!teacher.isNullOrBlank() || !room.isNullOrBlank() || !group.isNullOrBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (!teacher.isNullOrBlank()) {
                        CourseRemovalField(Icons.Outlined.PersonOutline, stringResource(Res.string.instructor), teacher)
                    }
                    if (!room.isNullOrBlank()) {
                        CourseRemovalField(Icons.Outlined.LocationOn, stringResource(Res.string.classroom), room)
                    }
                    if (!group.isNullOrBlank()) {
                        CourseRemovalField(Icons.Outlined.Groups, stringResource(Res.string.class_group), group)
                    }
                }
            }
        }
    }
}

@Composable
private fun CourseRemovalField(icon: ImageVector, label: String, value: String) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, label, Modifier.size(14.dp), tint = color)
        Text(value, style = MaterialTheme.typography.bodySmall, color = color)
    }
}
