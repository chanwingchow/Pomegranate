package com.chow.pomegranate.service.academic.affairs.internal.parser

import com.chow.pomegranate.service.foundation.Semester
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class CourseTimetableSemestersTest {
    @Test
    fun schoolHeadersAcceptRangesSingleSectionsAndPackedNumbers() = runTest {
        val cell = """<td><div class="kbcontent1">一班<br>张老师(1-8周)<br>101</div></td>"""
        val html = """<table id='kbtable'><tbody>
            <tr><th></th><th colspan="4">星期一</th></tr>
            <tr><td>课程</td><td>1-3</td><td>4</td><td>0506</td><td>09-11</td></tr>
            <tr><td>高数</td>${cell.repeat(4)}</tr>
            </tbody></table>"""
        val courses = CourseTimetableParser.parse(html, Semester.now()).courses
        assertEquals(listOf(setOf(1, 2, 3), setOf(4), setOf(5, 6), setOf(9, 10, 11)), courses.map { it.sections })
    }

    @Test
    fun preservesWeekLimitsWhenTeacherNameIsMissing() = runTest {
        val html = """<table id='kbtable'><tbody>
            <tr><th></th><th colspan="1">星期一</th></tr><tr><td>课程</td><td>0102</td></tr>
            <tr><td>高数</td><td><div class="kbcontent1">一班<br>(1-8周)<br>101</div></td></tr>
            </tbody></table>"""
        val course = CourseTimetableParser.parse(html, Semester.now()).courses.single()
        assertNull(course.teacher)
        assertEquals("1-8周", course.weeksString)
        assertEquals("101", course.classroom)
    }

    @Test
    fun readsOnlySemesterOptionsAndIgnoresPlaceholdersAndDuplicates() {
        val html = """<select name="other"><option value="2024-2025-1"></option></select>
            <select id="xnxqh" name="xnxqh"><option value="">请选择</option>
            <option value="2025-2026-2">上学期</option><option value="2026-2027-1">本学期</option>
            <option value="2026-2027-1">重复</option><option value="2026-2028-1">无效</option></select>"""
        assertEquals(
            listOf(Semester.parse("2026-2027-1"), Semester.parse("2025-2026-2")),
            CourseTimetableParser.parseSemesters(html)
        )
    }
}
