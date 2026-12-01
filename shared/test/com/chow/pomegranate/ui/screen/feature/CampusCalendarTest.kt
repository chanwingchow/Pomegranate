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

        assertTrue(range.ownsCalendarWeek(YearMonth(2026, 9), LocalDate(2026, 8, 31)))
        assertFalse(range.ownsCalendarWeek(YearMonth(2026, 9), LocalDate(2026, 8, 24)))
        assertTrue(range.ownsCalendarWeek(YearMonth(2026, 9), LocalDate(2026, 9, 28)))
        assertFalse(range.ownsCalendarWeek(YearMonth(2026, 10), LocalDate(2026, 9, 28)))
        assertTrue(range.ownsCalendarWeek(YearMonth(2026, 12), LocalDate(2026, 12, 28)))
        assertFalse(range.ownsCalendarWeek(YearMonth(2027, 1), LocalDate(2026, 12, 28)))
        assertTrue(range.ownsCalendarWeek(YearMonth(2027, 1), LocalDate(2027, 1, 4)))
        assertFalse(range.ownsCalendarWeek(YearMonth(2027, 1), LocalDate(2027, 1, 11)))
    }
}
