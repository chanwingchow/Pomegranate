package com.chow.pomegranate.ui.screen.main.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.LocalResultEventBus
import com.chow.pomegranate.Res
import com.chow.pomegranate.apply
import com.chow.pomegranate.cancel
import com.chow.pomegranate.days_of_week_abbr
import com.chow.pomegranate.display_week_hint
import com.chow.pomegranate.next_month
import com.chow.pomegranate.next_week
import com.chow.pomegranate.numeric_full_date
import com.chow.pomegranate.numeric_year_month
import com.chow.pomegranate.previous_month
import com.chow.pomegranate.previous_week
import com.chow.pomegranate.select_date
import com.chow.pomegranate.select_display_week
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.view
import com.chow.pomegranate.week_label
import com.chow.pomegranate.week_number
import com.chow.pomegranate.week_to_view
import com.chow.pomegranate.week_zero
import kotlin.math.roundToInt
import kotlin.time.Instant
import kotlinx.datetime.*
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

@Serializable
data class TimetableWeekRoute(val week: Int) : NavKey
internal data class TimetableWeekSelection(val week: Int)

@Serializable
data class TimetableDateRoute(val initialDate: Long, val firstDate: Long, val lastDate: Long) :
    NavKey

internal data class TimetableDateSelection(val date: LocalDate)

@Composable
internal fun TimetableWeekSheet(route: TimetableWeekRoute) {
    val backStack = LocalBackStack.current
    val results = LocalResultEventBus.current
    var draft by rememberSaveable {
        mutableIntStateOf(
            route.week.coerceIn(
                0,
                TIMETABLE_MAX_WEEK - 1
            )
        )
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text(
            stringResource(Res.string.select_display_week),
            style = MaterialTheme.typography.titleLarge
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(
                onClick = { draft-- },
                enabled = draft > 0
            ) { Icon(Icons.Rounded.Remove, stringResource(Res.string.previous_week)) }
            Text(
                stringResource(Res.string.week_number, draft),
                Modifier.weight(1f),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            FilledTonalIconButton(
                onClick = { draft++ },
                enabled = draft < TIMETABLE_MAX_WEEK - 1
            ) { Icon(Icons.Rounded.Add, stringResource(Res.string.next_week)) }
        }
        val displayWeek = stringResource(Res.string.week_to_view)
        Column {
            Slider(
                draft.toFloat(),
                onValueChange = { draft = it.roundToInt() },
                valueRange = 0f..(TIMETABLE_MAX_WEEK - 1).toFloat(),
                steps = TIMETABLE_MAX_WEEK - 2,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = displayWeek })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    stringResource(Res.string.week_zero),
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    stringResource(Res.string.week_label, TIMETABLE_MAX_WEEK - 1),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        Text(
            stringResource(Res.string.display_week_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(
            onClick = { results.sendResult(TimetableWeekSelection(draft)); backStack.removeLastOrNull() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(Res.string.apply))
        }
    }
}

/** 参考 AdMobPulse 的紧凑月历，七列按可用宽度等分，避免原生固定日格在窄屏被裁切。 */
@Composable
internal fun TimetableDateDialog(route: TimetableDateRoute) {
    val backStack = LocalBackStack.current
    val results = LocalResultEventBus.current
    var selectedMillis by rememberSaveable { mutableLongStateOf(route.initialDate) }
    val initial = utcDate(route.initialDate)
    var monthMillis by rememberSaveable {
        mutableLongStateOf(
            LocalDate(
                initial.year,
                initial.month.number,
                1
            ).utcMillis()
        )
    }
    val month = utcDate(monthMillis)
    val first = utcDate(route.firstDate)
    val last = utcDate(route.lastDate)
    val window = LocalWindowInfo.current.containerSize
    val width = with(LocalDensity.current) { minOf(window.width.toDp() * .86f, 336.dp) }
    val maximumHeight = with(LocalDensity.current) { window.height.toDp() * .9f }
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.width(width),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainerHigh
    ) {
        Column(
            Modifier.heightIn(max = maximumHeight).verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(Res.string.select_date),
                style = MaterialTheme.typography.titleMedium
            )
            val chosen = utcDate(selectedMillis)
            Text(
                stringResource(
                    Res.string.numeric_full_date,
                    chosen.year,
                    chosen.month.number,
                    chosen.day
                ), style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { monthMillis = month.minus(DatePeriod(months = 1)).utcMillis() },
                    enabled = month > LocalDate(first.year, first.month.number, 1),
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        stringResource(Res.string.previous_month),
                        Modifier.size(22.dp)
                    )
                }
                Text(
                    stringResource(Res.string.numeric_year_month, month.year, month.month.number),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center
                )
                IconButton(
                    onClick = { monthMillis = month.plus(DatePeriod(months = 1)).utcMillis() },
                    enabled = month < LocalDate(last.year, last.month.number, 1),
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        stringResource(Res.string.next_month),
                        Modifier.size(22.dp)
                    )
                }
            }
            Column {
                Row(Modifier.fillMaxWidth()) {
                    stringArrayResource(Res.array.days_of_week_abbr).forEach { label ->
                        Text(
                            label,
                            Modifier.weight(1f).padding(bottom = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                val cells = remember(month) { calendarMonthCells(month) }
                cells.chunked(7).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { date ->
                            if (date == null) Spacer(Modifier.weight(1f).height(40.dp))
                            else {
                                val allowed = date in first..last
                                val chosenDay = date == chosen
                                val fullDate = stringResource(
                                    Res.string.numeric_full_date,
                                    date.year,
                                    date.month.number,
                                    date.day
                                )
                                BoxWithConstraints(
                                    Modifier.weight(1f).height(40.dp)
                                        .clip(CircleShape)
                                        .clickable(
                                            enabled = allowed,
                                            role = Role.Button
                                        ) { selectedMillis = date.utcMillis() }
                                        .semantics {
                                            contentDescription = fullDate; selected = chosenDay
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val diameter = minOf(32.dp, maxWidth - 2.dp)
                                    if (chosenDay) Box(
                                        Modifier.size(diameter)
                                            .background(colors.primary, CircleShape)
                                    )
                                    Text(
                                        date.day.toString(), maxLines = 1,
                                        style = if (LocalDensity.current.fontScale > 1.3f) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                                        color = when {
                                            chosenDay -> colors.onPrimary; !allowed -> colors.onSurface.copy(
                                                alpha = .38f
                                            ); else -> colors.onSurface
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = { backStack.removeLastOrNull() }) { Text(stringResource(Res.string.cancel)) }
                Button(onClick = { results.sendResult(TimetableDateSelection(chosen)); backStack.removeLastOrNull() }) {
                    Text(
                        stringResource(Res.string.view)
                    )
                }
            }
        }
    }
}

internal fun calendarMonthCells(month: LocalDate): List<LocalDate?> {
    val first = LocalDate(month.year, month.month.number, 1)
    val days = first.daysUntil(first.plus(DatePeriod(months = 1)))
    val offset = first.dayOfWeek.ordinal
    return List(42) { index ->
        (index - offset + 1).takeIf { it in 1..days }
            ?.let { LocalDate(first.year, first.month.number, it) }
    }
}

internal fun LocalDate.utcMillis(): Long = atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
internal fun utcDate(millis: Long): LocalDate =
    Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.UTC).date

internal fun weekForDate(date: LocalDate, currentWeek: Int, today: LocalDate): Int =
    weekDates(0, today, currentWeek).first().daysUntil(date) / 7

/** 日分页使用同一周历锚点，跨周时按连续日期推进。 */
internal fun timetableDateForDay(index: Int, currentWeek: Int, today: LocalDate): LocalDate =
    weekDates(0, today, currentWeek).first().plus(DatePeriod(days = index))

internal fun dayIndexForDate(date: LocalDate, currentWeek: Int, today: LocalDate): Int =
    weekDates(0, today, currentWeek).first().daysUntil(date)
