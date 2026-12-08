package com.chow.pomegranate.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_cache_timestamp
import com.chow.pomegranate.numeric_full_date
import com.chow.pomegranate.utils.timeFormat
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant
import kotlin.time.TimeSource

private const val MinimumTimestampVisibilityMillis = 2_000L

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CachedAcademicTimestamp(syncedAtMillis: Long?, modifier: Modifier = Modifier) {
    val accessibilityManager = LocalAccessibilityManager.current
    var displayedTimestamp by remember { mutableStateOf(syncedAtMillis) }
    var visible by remember { mutableStateOf(syncedAtMillis != null) }
    var shownAt by remember { mutableStateOf(TimeSource.Monotonic.markNow()) }

    LaunchedEffect(syncedAtMillis, accessibilityManager) {
        if (syncedAtMillis != null) {
            displayedTimestamp = syncedAtMillis
            shownAt = TimeSource.Monotonic.markNow()
            visible = true
        } else if (visible) {
            val minimumVisibilityMillis = accessibilityManager?.calculateRecommendedTimeoutMillis(
                MinimumTimestampVisibilityMillis,
                containsText = true,
            ) ?: MinimumTimestampVisibilityMillis
            delay(minimumVisibilityMillis - shownAt.elapsedNow().inWholeMilliseconds)
            visible = false
        }
    }

    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(motion.fastSpatialSpec(), expandFrom = Alignment.Top) +
            fadeIn(motion.fastEffectsSpec()),
        exit = shrinkVertically(motion.fastSpatialSpec(), shrinkTowards = Alignment.Top) +
            fadeOut(motion.fastEffectsSpec()),
    ) {
        displayedTimestamp?.let { CachedAcademicTimestampText(it, modifier) }
    }
}

@Composable
private fun CachedAcademicTimestampText(syncedAtMillis: Long, modifier: Modifier) {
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
