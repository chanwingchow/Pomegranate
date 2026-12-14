package com.chow.pomegranate.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_cache_timestamp
import com.chow.pomegranate.numeric_full_date
import com.chow.pomegranate.updating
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
internal fun CachedAcademicTimestamp(
    syncedAtMillis: Long?,
    updating: Boolean = false,
    manualRefresh: Boolean = false,
) {
    // 手动刷新已有下拉指示器，避免同时显示两种进度提示。
    if (manualRefresh) return
    val showUpdating = updating && syncedAtMillis != null
    val accessibilityManager = LocalAccessibilityManager.current
    var displayedTimestamp by remember { mutableStateOf(syncedAtMillis) }
    var visible by remember { mutableStateOf(false) }
    var shownAt by remember { mutableStateOf(TimeSource.Monotonic.markNow()) }

    LaunchedEffect(syncedAtMillis, showUpdating, accessibilityManager) {
        if (syncedAtMillis != null && (displayedTimestamp != syncedAtMillis || !visible)) {
            displayedTimestamp = syncedAtMillis
            shownAt = TimeSource.Monotonic.markNow()
            visible = true
        }
        if (visible && !showUpdating) {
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
        displayedTimestamp?.let { CachedAcademicTimestampText(it, showUpdating) }
    }
}

@Composable
private fun CachedAcademicTimestampText(syncedAtMillis: Long, updating: Boolean) {
    val zone = TimeZone.currentSystemDefault()
    val date = remember(syncedAtMillis, zone) {
        Instant.fromEpochMilliseconds(syncedAtMillis).toLocalDateTime(zone)
    }
    val day = stringResource(Res.string.numeric_full_date, date.year, date.month.number, date.day)
    val timestamp = stringResource(Res.string.academic_cache_timestamp, "$day ${timeFormat.format(date.time)}")
    Text(
        if (updating) "$timestamp · ${stringResource(Res.string.updating)}" else timestamp,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
    )
}
