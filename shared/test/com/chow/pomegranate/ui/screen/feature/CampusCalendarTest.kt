package com.chow.pomegranate.ui.screen.feature

import com.chow.pomegranate.repository.NationalHoliday
import com.chow.pomegranate.repository.NationalHolidayYear
import com.chow.pomegranate.repository.bundledNationalHoliday
import com.chow.pomegranate.repository.holidayMarkers
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CampusCalendarTest {
    @Test
    fun openingSundayIsVisibleWithoutAdvancingTeachingWeeks() {
        val range = LocalDate(2026, 9, 6)..LocalDate(2027, 1, 30)
        val weeks = calendarWeeks(range, emptyMap())
        assertEquals(listOf(range.start), weeks.first().dates.filterNotNull())
        assertEquals(0, weeks.first().number)
        assertEquals(1, weeks[1].number)
        assertEquals(15, weeks.single { LocalDate(2026, 12, 18) in it.dates }.number)
        assertEquals(21, weeks.last().number)
        assertEquals(range.endInclusive, weeks.last().dates.filterNotNull().last())
    }

    @Test
    fun officialDaysOffAndMakeupWorkdaysStayDistinct() {
        val marks = holidayMarkers(
            listOfNotNull(
                bundledNationalHoliday(2026),
                bundledNationalHoliday(2027)
            )
        )

        assertTrue(marks.getValue(LocalDate(2026, 10, 1)).isOffDay)
        assertFalse(marks.getValue(LocalDate(2026, 9, 20)).isOffDay)
        assertFalse(marks.getValue(LocalDate(2027, 1, 31)).isOffDay)
        assertNull(marks[LocalDate(2026, 9, 28)])
        assertNull(marks[LocalDate(2026, 12, 28)])
    }

    @Test
    fun followingYearsNoticeCanMarkDatesInDecember() {
        val date = LocalDate(2026, 12, 31)
        val earlier =
            NationalHolidayYear(2026, emptyList(), listOf(NationalHoliday("元旦", date, false)))
        val later =
            NationalHolidayYear(2027, emptyList(), listOf(NationalHoliday("元旦", date, true)))

        assertEquals(2026..2027, holidayScheduleYears(YearMonth(2026, 9), YearMonth(2026, 12)))
        assertEquals(2027..2027, holidayScheduleYears(YearMonth(2027, 2), YearMonth(2027, 7)))
        assertTrue(holidayMarkers(listOf(later, earlier)).getValue(date).isOffDay)
    }

    @Test
    fun officialTeachingWeeksSpanTheYearBoundary() {
        val officialRange = LocalDate(2026, 9, 9)..LocalDate(2027, 1, 17)

        assertEquals(1, officialRange.teachingWeek(LocalDate(2026, 9, 7)))
        assertEquals(18, officialRange.teachingWeek(LocalDate(2027, 1, 4)))
        assertNull(officialRange.teachingWeek(LocalDate(2027, 1, 18)))
    }

    @Test
    fun crossMonthWeeksAppearOnlyOnceAndIncludePartialSemesterWeeks() {
        val range = LocalDate(2026, 9, 2)..LocalDate(2027, 1, 4)

        val weeks = calendarWeeks(range, emptyMap())
        assertEquals(19, weeks.size)
        assertEquals(19, weeks.last().number)
        val days = weeks.flatMap { it.dates }.filterNotNull()
        assertEquals(range.start, days.first())
        assertEquals(range.endInclusive, days.last())
        assertEquals(125, days.distinct().size)
        assertEquals(days.size, days.distinct().size)
        assertEquals(YearMonth(2026, 10), weeks.single { it.monday == LocalDate(2026, 9, 28) }.month)
        assertEquals(YearMonth(2027, 1), weeks.single { it.monday == LocalDate(2026, 12, 28) }.month)
    }

    @Test
    fun holidayBandsSplitAtWeekBoundariesAndKeepMakeupDaysSeparate() {
        val range = LocalDate(2026, 9, 28)..LocalDate(2026, 10, 11)
        val weeks = calendarWeeks(range, holidayMarkers(listOfNotNull(bundledNationalHoliday(2026))))
        assertEquals(listOf(0..2, 3..6), weeks.first().spans)
        assertEquals("国庆节", weeks.first().holidays[3]?.name)
        assertEquals(listOf(0..2, 3..4, 5..5, 6..6), weeks.last().spans)
        assertEquals(false, weeks.last().holidays[5]?.isOffDay)
    }
}
