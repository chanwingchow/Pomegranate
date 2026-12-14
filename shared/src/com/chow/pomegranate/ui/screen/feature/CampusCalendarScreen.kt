package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_calendar_unavailable
import com.chow.pomegranate.campus_calendar
import com.chow.pomegranate.close
import com.chow.pomegranate.date_range
import com.chow.pomegranate.days_of_week_abbr
import com.chow.pomegranate.holiday_data_unavailable
import com.chow.pomegranate.holiday_marker
import com.chow.pomegranate.makeup_workday
import com.chow.pomegranate.makeup_workday_legend
import com.chow.pomegranate.makeup_workday_marker
import com.chow.pomegranate.notice_filter_today
import com.chow.pomegranate.months_abbr
import com.chow.pomegranate.public_holiday
import com.chow.pomegranate.public_holiday_legend
import com.chow.pomegranate.repository.DemoModeRepository
import com.chow.pomegranate.repository.NationalHoliday
import com.chow.pomegranate.repository.NationalHolidayRepository
import com.chow.pomegranate.repository.NationalHolidayYear
import com.chow.pomegranate.repository.bundledNationalHoliday
import com.chow.pomegranate.repository.currentLocalDate
import com.chow.pomegranate.repository.holidayMarkers
import com.chow.pomegranate.repository.CampusCalendarRepository
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.ui.component.CachedAcademicTimestamp
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.NotLoggedInContent
import com.chow.pomegranate.ui.component.PomPullToRefreshBox
import com.chow.pomegranate.ui.component.PomToolbarSurface
import com.chow.pomegranate.ui.component.ToolbarContentSpacing
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.refresh_failed
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.screen.login.LoginRoute
import com.chow.pomegranate.utils.runSuspendCatching
import com.chow.pomegranate.view_date_schedule
import com.chow.pomegranate.week
import com.kizitonwose.calendar.compose.VerticalCalendar
import com.kizitonwose.calendar.compose.rememberCalendarState
import com.kizitonwose.calendar.core.daysOfWeek
import com.kizitonwose.calendar.core.plusDays
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.YearMonth
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Serializable
data object CampusCalendarRoute : NavKey

@Serializable
internal data class NationalHolidayDetailRoute(
    val date: LocalDate,
    val name: String,
    val isOffDay: Boolean
) : NavKey

@Composable
internal fun CampusCalendarScreen() {
    val session = koinInject<SessionManager>()
    val backStack = LocalBackStack.current
    val snackbar = LocalSnackbarHostState.current
    val refreshFailed = stringResource(Res.string.refresh_failed)
    val calendars = koinInject<CampusCalendarRepository>()
    var accountResolved by remember { mutableStateOf(false) }
    val account by produceState<LocalAccount?>(null, session) {
        session.localAccount.collect {
            value = it
            accountResolved = true
        }
    }
    var selectedSemester by rememberSaveable { mutableStateOf(Semester.now().toString()) }
    var refresh by remember { mutableIntStateOf(0) }
    val semester = Semester.parse(selectedSemester)
    var updatingCachedAt by remember(semester, account) { mutableStateOf<Long?>(null) }
    var schoolRefreshing by remember(semester, account) { mutableStateOf(false) }
    var readLocal by remember(semester, account) { mutableStateOf(false) }
    var handledRefresh by remember(semester, account) { mutableIntStateOf(refresh) }
    val calendar by key(semester, account) {
        produceState<Result<ClosedRange<LocalDate>>?>(null, refresh) {
            val owner = account ?: return@produceState
            val manual = handledRefresh != refresh
            handledRefresh = refresh
            if (value?.isSuccess != true) {
                calendars.readSaved(owner, semester)?.let { value = Result.success(it) }
            }
            schoolRefreshing = manual
            val result = try {
                runSuspendCatching {
                    calendars.get(semester, owner, refresh = manual) { updatingCachedAt = it }
                }
            } finally {
                updatingCachedAt = null
                readLocal = true
                schoolRefreshing = false
            }
            if (result.isSuccess || value?.isSuccess != true) value = result
            if (manual && result.isFailure) snackbar.showSnackbar(refreshFailed)
        }
    }
    val dates = calendar?.getOrNull()
    var jumpToToday by remember { mutableStateOf(false) }
    AcademicQueryScaffold(title = stringResource(Res.string.campus_calendar), filters = {
        key(semester, account) { CachedAcademicTimestamp(updatingCachedAt, updating = updatingCachedAt != null) }
    }, actions = {
        TextButton(onClick = {
            selectedSemester = Semester.now().toString()
            jumpToToday = true
        }) { Text(stringResource(Res.string.notice_filter_today)) }
        AcademicRefreshAction { refresh++ }
    }) {
        Column(Modifier.fillMaxSize()) {
            CampusCalendarHeader(semester, dates) { selectedSemester = it.toString() }
            Box(
                Modifier.align(Alignment.CenterHorizontally).widthIn(max = CalendarMaxWidth)
                    .fillMaxWidth().weight(1f),
            ) {
                when {
                    dates != null -> CampusCalendarGrid(
                        dates, refresh, schoolRefreshing, jumpToToday,
                        onJumped = { jumpToToday = false }, onRefresh = { refresh++ })

                    !accountResolved || account != null && !readLocal -> LoadingContent()
                    account == null || calendar?.exceptionOrNull() is SessionExpiredException ->
                        NotLoggedInContent(onLogin = { backStack.add(LoginRoute) })
                    calendar == null -> LoadingContent()
                    else -> EmptyContent(message = stringResource(Res.string.academic_calendar_unavailable))
                }
            }
        }
    }
}

private val CalendarMaxWidth = 860.dp

@Composable
private fun CampusCalendarHeader(
    semester: Semester,
    dates: ClosedRange<LocalDate>?,
    onSemesterSelected: (Semester) -> Unit,
) {
    PomToolbarSurface(Modifier.zIndex(1f)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = CalendarMaxWidth).fillMaxWidth()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    AcademicSemesterChip(semester, onSelect = onSemesterSelected)
                    dates?.let {
                        Text(
                            stringResource(Res.string.date_range, it.start, it.endInclusive),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
                if (dates != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            stringResource(Res.string.public_holiday_legend),
                            color = MaterialTheme.colorScheme.tertiary,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            stringResource(Res.string.makeup_workday_legend),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    CalendarWeekHeader()
                }
            }
        }
    }
}

@Composable
private fun CampusCalendarGrid(
    dates: ClosedRange<LocalDate>,
    refresh: Int,
    schoolRefreshing: Boolean,
    jumpToToday: Boolean,
    onJumped: () -> Unit,
    onRefresh: () -> Unit,
) {
    val today = currentLocalDate()
    val startMonth = dates.start.toCalendarMonth()
    val endMonth = dates.endInclusive.toCalendarMonth()
    val calendarState = rememberCalendarState(
        startMonth = startMonth,
        endMonth = endMonth,
        firstVisibleMonth = calendarWeekMonth(
            today.coerceIn(dates.start, dates.endInclusive).monday(), dates.start
        ),
        firstDayOfWeek = DayOfWeek.MONDAY,
    )
    val holidays = rememberNationalHolidays(startMonth, endMonth, refresh)
    val marks = remember(holidays.years) { holidayMarkers(holidays.years.values) }
    val missingYears = (startMonth.year..endMonth.year).filterNot(holidays.years::containsKey)
    val backStack = LocalBackStack.current
    val density = LocalDensity.current
    val rowHeight = 60.dp * density.fontScale.coerceAtLeast(1f)
    LaunchedEffect(jumpToToday, dates) {
        if (jumpToToday) {
            val week = today.coerceIn(dates.start, dates.endInclusive).monday()
            val month = calendarWeekMonth(week, dates.start)
            val offset = calendarFirstWeek(month, dates.start).daysUntil(week) / 7
            calendarState.animateScrollToMonth(month)
            if (offset > 0) calendarState.animateScrollBy(with(density) { rowHeight.toPx() } * offset)
            onJumped()
        }
    }

    PomPullToRefreshBox(schoolRefreshing || holidays.refreshing, onRefresh) {
        VerticalCalendar(
            modifier = Modifier.fillMaxSize(),
            state = calendarState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = ToolbarContentSpacing, bottom = 16.dp),
            // 库负责月份虚拟化和周数据，月初延续在上个月最后一行的日期只渲染一次。
            monthBody = { month, _ ->
                month.weekDays.forEach { week ->
                    val monday = week.first().date
                    if (dates.ownsCalendarWeek(month.yearMonth, monday)) {
                        Row(Modifier.fillMaxWidth()) {
                            Box(
                                Modifier.width(CalendarWeekWidth).height(rowHeight),
                                contentAlignment = Alignment.Center
                            ) {
                                dates.teachingWeek(monday)?.let {
                                    Text(
                                        "$it",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                            for (day in week) {
                                val date = day.date.takeIf { it in dates }
                                Box(Modifier.weight(1f)) {
                                    CalendarDateCell(
                                        date,
                                        rowHeight,
                                        today,
                                        date?.let(marks::get),
                                        date == dates.start
                                    ) { holiday ->
                                        backStack.add(
                                            NationalHolidayDetailRoute(
                                                holiday.date,
                                                holiday.name,
                                                holiday.isOffDay
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            dayContent = {},
            monthFooter = { month ->
                if (month.yearMonth == endMonth && missingYears.isNotEmpty()) {
                    Text(
                        stringResource(
                            Res.string.holiday_data_unavailable,
                            missingYears.joinToString("、")
                        ),
                        Modifier.padding(top = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
        )
    }
}

@Composable
internal fun NationalHolidayDetailDialog(route: NationalHolidayDetailRoute) {
    val backStack = LocalBackStack.current
    val close: () -> Unit = { backStack.removeLastOrNull() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("${route.date}") },
        text = {
            Text(
                "${route.name} · ${
                    if (route.isOffDay) stringResource(Res.string.public_holiday) else stringResource(
                        Res.string.makeup_workday
                    )
                }"
            )
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(Res.string.close)) } },
    )
}

private data class HolidayCalendarState(
    val years: Map<Int, NationalHolidayYear>,
    val refreshing: Boolean
)

@Composable
private fun rememberNationalHolidays(
    start: YearMonth,
    end: YearMonth,
    refresh: Int
): HolidayCalendarState {
    val repository = koinInject<NationalHolidayRepository>()
    val demoMode = koinInject<DemoModeRepository>()
    val demoEnabled by demoMode.enabled.collectAsState()
    val years = holidayScheduleYears(start, end)
    val bundled = remember(years) {
        years.mapNotNull { year -> bundledNationalHoliday(year)?.let { year to it } }.toMap()
    }
    var handledRefresh by remember(years, demoEnabled) { mutableIntStateOf(refresh) }
    val state by produceState(HolidayCalendarState(bundled, false), years, refresh, demoEnabled) {
        val manual = handledRefresh != refresh
        handledRefresh = refresh
        try {
            value = HolidayCalendarState(bundled + value.years.filterKeys { it in years }, manual)
            val cached =
                years.mapNotNull { year -> repository.cached(year)?.let { year to it } }.toMap()
            value = value.copy(years = value.years + cached)
            if (demoEnabled == false) {
                val updated =
                    years.map { year -> async { repository.refresh(year)?.let { year to it } } }
                        .awaitAll()
                value = value.copy(years = value.years + updated.filterNotNull().toMap())
            }
        } finally {
            value = value.copy(refreshing = false)
        }
    }
    return state
}

private val CalendarWeekWidth = 32.dp

@Composable
private fun CalendarWeekHeader() {
    val weekdays = stringArrayResource(Res.array.days_of_week_abbr)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Box(Modifier.width(CalendarWeekWidth), contentAlignment = Alignment.Center) {
            Text(stringResource(Res.string.week), style = MaterialTheme.typography.labelSmall)
        }
        for (day in daysOfWeek(DayOfWeek.MONDAY)) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(weekdays[day.ordinal], style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun CalendarDateCell(
    date: LocalDate?,
    rowHeight: Dp,
    today: LocalDate,
    holiday: NationalHoliday?,
    firstDate: Boolean,
    onHolidayClick: (NationalHoliday) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val background = when {
        holiday?.isOffDay == true -> colors.tertiaryContainer
        holiday != null -> colors.secondaryContainer
        date == today -> colors.primaryContainer
        else -> colors.surface
    }
    val foreground = when {
        holiday?.isOffDay == true -> colors.onTertiaryContainer
        holiday != null -> colors.onSecondaryContainer
        date == today -> colors.onPrimaryContainer
        else -> colors.onSurface
    }
    val click = if (date != null && holiday != null) {
        Modifier.clickable(
            role = Role.Button,
            onClickLabel = stringResource(Res.string.view_date_schedule, holiday.name)
        ) { onHolidayClick(holiday) }
    } else Modifier
    Box(
        Modifier.fillMaxWidth().height(rowHeight)
            .background(background)
            .border(
                if (date == today) 1.dp else 0.5.dp,
                if (date == today) colors.primary else colors.outlineVariant
            )
            .then(click),
        contentAlignment = Alignment.Center,
    ) {
        if (date != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (date.day == 1 || firstDate) {
                    Text(
                        stringArrayResource(Res.array.months_abbr)[date.month.ordinal],
                        color = foreground,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Text("${date.day}", color = foreground, style = MaterialTheme.typography.bodyMedium)
                if (holiday != null) {
                    Text(
                        if (holiday.isOffDay) stringResource(Res.string.holiday_marker) else stringResource(
                            Res.string.makeup_workday_marker
                        ), color = foreground, style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

private fun LocalDate.toCalendarMonth() = YearMonth(year, month)

private fun LocalDate.monday() = minus(DatePeriod(days = dayOfWeek.ordinal))

private fun calendarWeekMonth(monday: LocalDate, start: LocalDate): YearMonth =
    maxOf(monday.toCalendarMonth(), start.toCalendarMonth())

private fun calendarFirstWeek(month: YearMonth, start: LocalDate): LocalDate {
    if (month == start.toCalendarMonth()) return start.monday()
    val first = LocalDate(month.year, month.month, 1)
    return first.plusDays((7 - first.dayOfWeek.ordinal) % 7)
}

internal fun ClosedRange<LocalDate>.ownsCalendarWeek(month: YearMonth, monday: LocalDate): Boolean =
    monday <= endInclusive && monday.plusDays(6) >= start && calendarWeekMonth(
        monday,
        start
    ) == month

internal fun holidayScheduleYears(start: YearMonth, end: YearMonth): IntRange =
    start.year..(end.year + if (end.month == Month.DECEMBER) 1 else 0)

internal fun ClosedRange<LocalDate>.teachingWeek(monday: LocalDate): Int? {
    val firstMonday = start.monday()
    if (monday < firstMonday || monday > endInclusive) return null
    return firstMonday.daysUntil(monday) / 7 + 1
}
