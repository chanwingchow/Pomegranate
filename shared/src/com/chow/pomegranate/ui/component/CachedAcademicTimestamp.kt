package com.chow.pomegranate.ui.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_cache_timestamp
import com.chow.pomegranate.numeric_full_date
import com.chow.pomegranate.utils.timeFormat
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

@Composable
internal fun CachedAcademicTimestamp(syncedAtMillis: Long, modifier: Modifier = Modifier) {
    val zone = TimeZone.currentSystemDefault()
    val date = remember(syncedAtMillis, zone) {
        Instant.fromEpochMilliseconds(syncedAtMillis).toLocalDateTime(zone)
    }
    val day = stringResource(Res.string.numeric_full_date, date.year, date.month.number, date.day)
    Text(
        stringResource(Res.string.academic_cache_timestamp, "$day ${timeFormat.format(date.time)}"),
        modifier = modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
    )
}
