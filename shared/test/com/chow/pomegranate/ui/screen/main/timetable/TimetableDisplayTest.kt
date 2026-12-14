package com.chow.pomegranate.ui.screen.main.timetable

import com.chow.pomegranate.repository.lesson
import com.chow.pomegranate.service.academic.affairs.internal.parser.TimetableParser
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.service.foundation.Semester
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** 课表展示模型测试。 */
class TimetableDisplayTest {
    @Test
    fun parsedThreeAndFourPeriodMeetingsEachOccupyOneContinuousBlock() = runTest {
        fun cell(sections: String) =
            """<td><div class="kbcontent">实验课<br><font title="周次(节次)">1-16周</font>[$sections]节</div></td>"""
        val html = """<table id="kbtable"><tr>
            ${cell("1,2,3")}${cell("01-04")}${cell("1，2，3，4")}${cell("1,3")}${"<td></td>".repeat(3)}
            </tr></table>"""
        val table = TimetableParser.parse(html, "student", Semester(2026, Semester.Term.First))
        val display = TimetableDisplay.of(table.courses)
        fun ranges(day: DayOfWeek) = display.blocksFor(day, 1).map { it.first..it.last }
        assertEquals(listOf(1..3), ranges(DayOfWeek.MONDAY))
        assertEquals(listOf(1..4), ranges(DayOfWeek.TUESDAY))
        assertEquals(listOf(1..4), ranges(DayOfWeek.WEDNESDAY))
        assertEquals(listOf(1..1, 3..3), ranges(DayOfWeek.THURSDAY))
        assertEquals("08:00–10:45", table.courses.first().lesson("student").meetingTime(Campus.Canton).clock)
    }

    @Test
    fun changingOverlapsKeepOneForegroundCardAndAllOriginalMeetingTimes() {
        val day = DayOfWeek.THURSDAY
        val practice = course("交互设计实践", day, setOf(1, 2, 3), "1-18周")
        val media = course("数字媒体技术", day, setOf(1, 2), "2-18周(双)").copy(isAudited = true)
        val finance = course("金融学概论", day, setOf(3, 4), "1-17周(单)").copy(isAudited = true)
        val display = TimetableDisplay.of(listOf(practice, media, finance), 16, includeOtherWeeks = true)
        assertEquals(
            listOf(TimetableBlock(1, 3, listOf(practice, media, finance)), TimetableBlock(4, 4, listOf(finance))),
            display.cardsFor(day, 16),
        )
        assertEquals(listOf(1..2, 3..3, 4..4), display.blocksFor(day, 16).map { it.first..it.last })
        assertEquals(
            listOf(TimetableBlock(1, 3, listOf(practice, media))),
            TimetableDisplay.of(listOf(practice, media, finance), 16).cardsFor(day, 16),
        )
    }

    @Test
    fun otherWeekLayerExtendsBehindPracticeWithoutMovingItsVisibleLabel() {
        val day = DayOfWeek.THURSDAY
        val practice = course("交互设计实践", day, setOf(1, 2, 3), "1-18周")
        val finance = course("金融学概论", day, setOf(3, 4), "1-17周(单)").copy(isAudited = true)
        val courses = listOf(practice, finance)
        val display = TimetableDisplay.of(courses, 16, includeOtherWeeks = true)
        assertEquals(
            listOf(
                TimetableLayer(TimetableBlock(4, 4, listOf(finance)), first = 3),
                TimetableLayer(TimetableBlock(1, 3, courses)),
            ),
            display.layersFor(day, 16),
        )
        assertEquals(
            listOf(TimetableLayer(TimetableBlock(1, 3, listOf(practice)))),
            TimetableDisplay.of(courses, 16).layersFor(day, 16),
        )
        assertEquals(display.cardsFor(day, 15).map { TimetableLayer(it) }, display.layersFor(day, 15))
    }

    @Test
    fun otherWeekLayerCanEndUnderACurrentCourseButNeverBridgesAGap() {
        val day = DayOfWeek.MONDAY
        val active = course("本周", day, setOf(2, 3, 4), "1-18周")
        val other = course("单周", day, setOf(1, 2), "1-17周(单)")
        fun layers(sections: Set<Int>) = TimetableDisplay.of(
            listOf(active, other.copy(sections = sections)), 16, includeOtherWeeks = true,
        ).layersFor(day, 16)
        val back = layers(other.sections).first()
        assertEquals(1..2, back.first..back.last)
        assertEquals(1, back.visible.last)
        assertTrue(layers(setOf(1, 3)).all { it == TimetableLayer(it.visible) })
    }

    @Test
    fun halfRowsOnlyGroupMeetingsThatActuallyShareAPeriod() {
        val day = DayOfWeek.MONDAY
        val first = course("实验课", day, setOf(1, 2, 3))
        val second = course("单节课", day, setOf(4))
        val audit = course("旁听", day, setOf(3)).copy(isAudited = true)
        val display = TimetableDisplay.of(listOf(first, second, audit))
        assertEquals(
            listOf(
                TimetableBlock(1, 2, listOf(first)),
                TimetableBlock(3, 3, listOf(first, audit)),
                TimetableBlock(4, 4, listOf(second)),
            ),
            display.blocksFor(day, 1),
        )
        val contiguous = TimetableDisplay.of(listOf(first, second))
        assertEquals(
            listOf(TimetableBlock(1, 3, listOf(first)), TimetableBlock(4, 4, listOf(second))),
            contiguous.blocksFor(day, 1),
        )
    }

    @Test
    fun overlappingCoursesShareTimeOnlyWhenDayPeriodsAndCampusHoursAgree() {
        val enrolled = course("数据库原理", DayOfWeek.WEDNESDAY, setOf(1, 2), "1-18周").lesson("student")
        val audited = enrolled.copy(name = "中国传统文化", weeks = "1-16周", isAudited = true, classroom = "广州校区 206")
        val time = enrolled.meetingTime(Campus.Canton)
        assertEquals(time, audited.meetingTime(Campus.Canton))
        assertNotEquals(time, audited.copy(day = 1).meetingTime(Campus.Canton))
        assertNotEquals(time, audited.copy(sections = listOf(2)).meetingTime(Campus.Canton))
        val otherCampus = audited.copy(classroom = "佛山校区 206").meetingTime(Campus.Canton)
        assertNotEquals(time, otherCampus)
        assertEquals("08:30–10:00", otherCampus.clock)
    }

    @Test
    fun increasingTheWeekMovesDatesForwardAcrossMonthBoundaries() {
        val today = LocalDate(2026, 11, 29)
        assertEquals(LocalDate(2026, 11, 23), weekDates(0, today).first())
        assertEquals(LocalDate(2026, 11, 30), weekDates(1, today).first())
        assertEquals(LocalDate(2026, 12, 6), weekDates(1, today).last())
        assertEquals(7, weekDates(1, today).size)
    }

    @Test
    fun contiguousSectionsShowClockTimesIncludingTheLastEveningPeriod() {
        assertEquals("08:00–09:40", timetableTimeFor(listOf(1, 2)))
        assertEquals("08:00–11:40", timetableTimeFor(listOf(1, 2, 3, 4)))
        assertEquals("10:00–10:45", timetableTimeFor(listOf(3)))
        assertEquals("20:30–22:10", timetableTimeFor(listOf(11, 12)))
        assertEquals("20:20–21:50", timetableTimeFor(listOf(11, 12), Campus.Foshan))
        assertEquals("14:10–15:50", timetableTimeFor(listOf(5, 6), Campus.Canton))
        assertEquals("14:00–15:30", timetableTimeFor(listOf(5, 6), Campus.Foshan))
        assertEquals(null, timetableTimeFor(listOf(13)))
        Campus.entries.forEach { assertEquals(12, sectionTimeRanges(it).size) }
        assertEquals(null, timetableTimeFor(listOf(1, 4)))
    }

    @Test
    fun dailyPagingCrossesSundayWithoutTreatingNextSundayAsToday() {
        val today = LocalDate(2026, 11, 15)
        val index = dayIndexForDate(today, currentWeek = 8, today = today)
        assertEquals(8 * 7 + 6, index)
        assertEquals(today, timetableDateForDay(index, 8, today))
        assertEquals(LocalDate(2026, 11, 16), timetableDateForDay(index + 1, 8, today))
        assertEquals(LocalDate(2026, 11, 14), timetableDateForDay(index - 1, 8, today))
        val nextSunday = timetableDateForDay(index + 7, 8, today)
        assertEquals(LocalDate(2026, 11, 22), nextSunday)
        assertTrue(nextSunday != today)
    }

    @Test
    fun calendarMonthGridIncludesEveryDayInSevenEqualColumns() {
        val november = calendarMonthCells(LocalDate(2026, 11, 15))
        assertEquals(42, november.size)
        assertEquals(6, november.indexOf(LocalDate(2026, 11, 1)))
        assertEquals(30, november.filterNotNull().size)
        assertEquals(LocalDate(2026, 11, 30), november.filterNotNull().last())
        val leapFebruary = calendarMonthCells(LocalDate(2024, 2, 1)).filterNotNull()
        assertEquals(29, leapFebruary.size)
        assertEquals(LocalDate(2024, 2, 29), leapFebruary.last())
    }

    @Test
    fun optionalOtherWeeksKeepsInactiveCoursesWithoutChangingTheDefault() {
        val active = course("当前周课程", DayOfWeek.MONDAY, setOf(1, 2), "1-2周")
        val inactive = course("其他周课程", DayOfWeek.MONDAY, setOf(1, 2), "5-8周")
        assertEquals(
            listOf(active),
            TimetableDisplay.of(listOf(active, inactive), week = 1).coursesAt(0, DayOfWeek.MONDAY)
        )
        assertEquals(
            listOf(active, inactive),
            TimetableDisplay.of(listOf(active, inactive), week = 1, includeOtherWeeks = true)
                .coursesAt(0, DayOfWeek.MONDAY)
        )
        assertTrue(!inactive.isInWeek(1))
    }

    @Test
    fun calendarUsesConfiguredCurrentWeekAndUtcDatesRoundTrip() {
        val today = LocalDate(2026, 11, 15)
        assertEquals(LocalDate(2026, 11, 9), weekDates(8, today, currentWeek = 8).first())
        assertEquals(LocalDate(2026, 11, 16), weekDates(9, today, currentWeek = 8).first())
        assertEquals(9, weekForDate(LocalDate(2026, 11, 20), currentWeek = 8, today = today))
        val date = LocalDate(2026, 11, 20)
        assertEquals(date, utcDate(date.utcMillis()))
    }

    /** 两节连续的课程按行归位。 */
    @Test
    fun placeCourseIntoRow() {
        val display = TimetableDisplay.of(
            listOf(
                course(name = "高等数学", dayOfWeek = DayOfWeek.MONDAY, sections = setOf(1, 2)),
                course(name = "大学英语", dayOfWeek = DayOfWeek.TUESDAY, sections = setOf(3, 4)),
                course(name = "程序设计", dayOfWeek = DayOfWeek.FRIDAY, sections = setOf(9, 10)),
            ),
        )

        assertEquals("高等数学", display.coursesAt(0, DayOfWeek.MONDAY).single().name)
        assertEquals("大学英语", display.coursesAt(1, DayOfWeek.TUESDAY).single().name)
        assertEquals("程序设计", display.coursesAt(4, DayOfWeek.FRIDAY).single().name)
        assertTrue(display.coursesAt(0, DayOfWeek.TUESDAY).isEmpty())
    }

    /** 同一时间格内的多门课程都会被保留。 */
    @Test
    fun keepMultipleCoursesInSameSlot() {
        val display = TimetableDisplay.of(
            listOf(
                course(name = "课程甲", dayOfWeek = DayOfWeek.WEDNESDAY, sections = setOf(5, 6)),
                course(name = "课程乙", dayOfWeek = DayOfWeek.WEDNESDAY, sections = setOf(5, 6)),
            ),
        )

        assertEquals(2, display.coursesAt(2, DayOfWeek.WEDNESDAY).size)
    }

    /** 超出支持范围的节次会被跳过。 */
    @Test
    fun skipCoursesWithUnsupportedSections() {
        val display = TimetableDisplay.of(
            listOf(
                course(name = "越界", dayOfWeek = DayOfWeek.MONDAY, sections = setOf(13, 14)),
            ),
        )

        assertTrue(display.courses.isEmpty())
    }

    @Test
    fun keepsSingleSectionsAndCoursesSpanningMultipleRowsIncludingTheEvening() {
        val display = TimetableDisplay.of(
            listOf(
                course("单节课", DayOfWeek.MONDAY, setOf(3)),
                course("跨四节", DayOfWeek.TUESDAY, setOf(1, 2, 3, 4)),
                course("晚课", DayOfWeek.FRIDAY, setOf(11, 12)),
            )
        )
        assertEquals("单节课", display.coursesAt(1, DayOfWeek.MONDAY).single().name)
        assertEquals("跨四节", display.coursesAt(0, DayOfWeek.TUESDAY).single().name)
        assertEquals("跨四节", display.coursesAt(1, DayOfWeek.TUESDAY).single().name)
        assertEquals("晚课", display.coursesAt(5, DayOfWeek.FRIDAY).single().name)
        assertEquals(6, TIMETABLE_ROW_COUNT)
    }

    /** 构造课程。 */
    private fun course(
        name: String,
        dayOfWeek: DayOfWeek,
        sections: Set<Int>,
        weeksString: String = "1-16周",
    ) = TimetableCourse(
        name = name,
        teacher = null,
        weeksString = weeksString,
        classroom = null,
        dayOfWeek = dayOfWeek,
        sections = sections,
    )

    /** 按周次过滤：不在该周的课程不显示。 */
    @Test
    fun filterByWeek() {
        // 只在第 3-4 周上课
        val course = course(
            name = "短期课程",
            dayOfWeek = DayOfWeek.MONDAY,
            sections = setOf(1, 2),
            weeksString = "3-4周",
        )

        assertTrue(TimetableDisplay.of(listOf(course), week = 3).courses.isNotEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 4).courses.isNotEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 2).courses.isEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 0).courses.isEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 5).courses.isEmpty())
    }

    @Test
    fun thursdayEveningShowsTheCourseScheduledForTheSelectedWeek() = runTest {
        val html = """
            <table id="kbtable"><tbody><tr><th>9–10</th>
                ${"<td></td>".repeat(3)}
                <td><div class="kbcontent">
                    前端开发技术<br><font title="周次(节次)">1-8(周)</font>[09-10]节<br>
                    <font title="教室">同心楼402</font><br>---------------------<br>
                    生态旅游<br><font title="周次(节次)">2,9-15(单)</font>[09-10]节<br>
                    <font title="教室">笃行楼402</font>
                </div></td>
                ${"<td></td>".repeat(3)}
            </tr></tbody></table>
        """.trimIndent()
        val timetable = TimetableParser.parse(html, "student", Semester.parse("2026-2027-1"))

        fun thursdayEvening(week: Int, includeOtherWeeks: Boolean = false) =
            TimetableDisplay.of(timetable.courses, week, includeOtherWeeks)
                .coursesAt(4, DayOfWeek.THURSDAY).map { it.name }

        assertEquals(listOf("生态旅游"), thursdayEvening(13))
        assertEquals(listOf("前端开发技术"), thursdayEvening(8))
        assertEquals(emptyList(), thursdayEvening(14))
        assertEquals(listOf("前端开发技术", "生态旅游"), thursdayEvening(2))
        assertEquals(listOf("前端开发技术", "生态旅游"), thursdayEvening(13, includeOtherWeeks = true))
    }

    @Test
    fun acceptsTheWeekNotationsUsedByTheTimetable() {
        val examples = mapOf(
            "1，2-3" to listOf(1, 2, 3),
            "1, 2-3" to listOf(1, 2, 3),
            "1，2-3周" to listOf(1, 2, 3),
            "1，2-3(周)" to listOf(1, 2, 3),
            "1,3,5周" to listOf(1, 3, 5),
            "5周" to listOf(5),
            "5(周)" to listOf(5),
            "5" to listOf(5),
            "01-08（周）" to (1..8).toList(),
            "1-8(单)" to listOf(1, 3, 5, 7),
            "1 - 8 周 (单)" to listOf(1, 3, 5, 7),
            "1-8（双周）" to listOf(2, 4, 6, 8),
            "1-8周双" to listOf(2, 4, 6, 8),
            "1-3，5，7-9(单)" to listOf(1, 2, 3, 5, 7, 9),
            "1-3周；5周、8-12周(双)" to listOf(1, 2, 3, 5, 8, 10, 12),
            "第１至第８周" to (1..8).toList(),
            "第1周、第3周" to listOf(1, 3),
            "（1-8周）" to (1..8).toList(),
            "1-8周[09-10]节" to (1..8).toList(),
            "1-8周(单)(9-10节)" to listOf(1, 3, 5, 7),
        )

        for ((notation, expected) in examples) {
            val lesson = course("测试课程", DayOfWeek.MONDAY, setOf(1, 2), notation)
            assertEquals(expected, (0..20).filter(lesson::isInWeek), notation)
        }
    }

    /** 单周课程只在单周出现。 */
    @Test
    fun filterOddWeeks() {
        val course = course(
            name = "单周课",
            dayOfWeek = DayOfWeek.TUESDAY,
            sections = setOf(1, 2),
            weeksString = "1-16周(单)",
        )

        assertTrue(TimetableDisplay.of(listOf(course), week = 1).courses.isNotEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 3).courses.isNotEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 0).courses.isEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 2).courses.isEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 8).courses.isEmpty())
    }

    /** 双周课程只在双周出现。 */
    @Test
    fun filterEvenWeeks() {
        val course = course(
            name = "双周课",
            dayOfWeek = DayOfWeek.WEDNESDAY,
            sections = setOf(3, 4),
            weeksString = "2-16周(双)",
        )

        assertTrue(TimetableDisplay.of(listOf(course), week = 2).courses.isNotEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 4).courses.isNotEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 8).courses.isNotEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 0).courses.isEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 1).courses.isEmpty())
    }

    /** 周次无法识别时按每周都上处理，避免漏课。 */
    @Test
    fun keepCourseWhenWeeksUnparsable() {
        val course = course(
            name = "未知周次",
            dayOfWeek = DayOfWeek.FRIDAY,
            sections = setOf(1, 2),
            weeksString = "",
        )

        assertTrue(TimetableDisplay.of(listOf(course), week = 0).courses.isNotEmpty())
        assertTrue(TimetableDisplay.of(listOf(course), week = 9).courses.isNotEmpty())
    }
}
