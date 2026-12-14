package com.chow.pomegranate.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.cancel
import com.chow.pomegranate.delete
import com.chow.pomegranate.delete_named_offline_timetable
import com.chow.pomegranate.delete_offline_timetable_message
import com.chow.pomegranate.delete_offline_timetable_title
import com.chow.pomegranate.offline_timetable_saved
import com.chow.pomegranate.selected_semester
import com.chow.pomegranate.selection_generated
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.this_semester
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TimetableSemesterRow(
    semester: Semester,
    selected: Boolean,
    current: Boolean,
    saved: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)? = null,
    hasSelection: Boolean = false,
    deleteDescription: String? = null,
) {
    Surface(
        onClick = onSelect,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(semester.toString(), style = MaterialTheme.typography.bodyLarge)
                if (current) Text(
                    stringResource(Res.string.this_semester),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (saved) Text(
                    stringResource(if (hasSelection) Res.string.selection_generated else Res.string.offline_timetable_saved),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) Icon(Icons.Rounded.Check, stringResource(Res.string.selected_semester))
            if (onDelete != null) IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    deleteDescription ?: stringResource(Res.string.delete_named_offline_timetable, semester.toString()),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
internal fun OfflineTimetableDeleteConfirmation(
    semester: String,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(Res.string.delete_offline_timetable_title),
    message: String = stringResource(Res.string.delete_offline_timetable_message, semester),
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Text(
                message,
                Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(Res.string.delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(Res.string.cancel)) }
        },
    )
}
