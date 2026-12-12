package com.chow.pomegranate.service.academic.affairs.internal

import com.chow.pomegranate.Res
import com.chow.pomegranate.course_round_invalid
import com.chow.pomegranate.service.academic.affairs.internal.parser.TimetableFormatException
import com.chow.pomegranate.service.academic.affairs.internal.parser.TimetableParser
import com.chow.pomegranate.service.academic.affairs.model.CourseRoundUnavailable
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.SessionExpiredException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.defaultRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AcademicSessionApiTest {
    @Test
    fun enteringCourseSelectionRejectsKnownMessagesInSuccessfulHttpResponses() = runTest {
        val responses = mapOf(
            "closed" to "当前未开放选课，具体请查看学校选课通知！",
            "invalid" to "选课操作失败！错误内容:ORA-01403: no data found",
            "open" to "选课系统",
        )
        val client = HttpClient(MockEngine { request ->
            assertEquals("/jsxsd/xsxk/xsxk_index", request.url.encodedPath)
            val id = requireNotNull(request.url.parameters["jx0502zbid"])
            respond("<html><body><div>${responses.getValue(id)}</div></body></html>")
        }) {
            defaultRequest { url("https://academic.example.test") }
        }
        try {
            val courses = CourseSystemImpl(client, MutableStateFlow("student"))
            val closed = assertFailsWith<IllegalStateException> { courses.enterCourseSystem("closed") }
            assertEquals(responses.getValue("closed"), closed.message)
            val invalid = assertFailsWith<CourseRoundUnavailable> { courses.enterCourseSystem("invalid") }
            assertEquals(Res.string.course_round_invalid, invalid.resource)
            courses.enterCourseSystem("open")
        } finally {
            client.close()
        }
    }

    @Test
    fun businessApisReadTheSameAccountAfterSignInOrSessionRestore() = runTest {
        val userId = MutableStateFlow<String?>("first-student")
        val client = HttpClient(MockEngine { request ->
            val html = when (request.url.encodedPath) {
                "/jsxsd/xskb/xskb_list.do" -> {
                    assertEquals(semester.toString(), request.url.parameters["xnxq01id"])
                    legacyTimetable
                }

                "/jsxsd/xsks/xsksap_list" -> emptyTable("dataList")
                "/jsxsd/kscj/cjcx_list" ->
                    "<div></div>".repeat(4) + "<div><div>查询条件：全部</div><div>标题</div>${emptyTable("dataList")}</div>"

                "/jsxsd/xsxj/xsyjxx.do" ->
                    "<table class=\"Nsb_r_list Nsb_table\"><tbody><tr><th>预警</th></tr></tbody></table>"

                "/jsxsd/bygl/bybm" -> "<select id=\"bybm\"></select>"
                "/jsxsd/xsxk/xklc_list" -> emptyTable("tbKxkc")
                else -> error("Unexpected request: ${request.url.encodedPath}")
            }
            respond(html)
        }) {
            defaultRequest { url("https://academic.example.test") }
        }
        try {
            val academic = AcademicAffairsImpl(client, userId, AuthImpl(client))
            val timetable = academic.enrollment.getTimetable(semester)
            assertEquals("first-student", timetable.userId)
            assertEquals("测试课程", timetable.courses.single().name)
            assertEquals("未安排时间课程：课程设计", timetable.note)
            assertEquals("first-student", academic.enrollment.getExamSchedule(semester).userId)
            assertEquals("first-student", academic.enrollment.getCourseTranscript().userId)
            assertEquals("first-student", academic.academic.getAcademicAlert(1).userId)
            assertEquals("first-student", academic.academic.getGraduationAudit(true).userId)
            assertEquals(emptyList(), academic.courseSystem.getEntrances())

            // The business client never logs in independently. Its owner follows the session.
            userId.value = "second-student"
            assertEquals("second-student", academic.enrollment.getTimetable(semester).userId)
            assertEquals("second-student", academic.enrollment.getCourseTranscript().userId)
            assertEquals("second-student", academic.academic.getGraduationAudit(true).userId)

            userId.value = null
            assertFailsWith<SessionExpiredException> { academic.enrollment.getTimetable(semester) }
            assertFailsWith<SessionExpiredException> { academic.academic.getGraduationAudit(true) }
            assertFailsWith<SessionExpiredException> { academic.courseSystem.getEntrances() }
        } finally {
            client.close()
        }
    }

    @Test
    fun timetableUsesCourseCellClassesAndKeepsItsWeekdayWithMissingWrappers() = runTest {
        val html = """
            <table id='kbtable'>
              <thead><tr><th>节次</th><th colspan="7">星期</th></tr></thead>
              <tbody><tr><th>上午</th><th>第一节</th>
                <td></td><td><div class="kbcontent">
                  测试课程<br><font title="老师">测试教师</font>
                  <font title="周次(节次)">1-16周</font>[01-02]节<br>
                  <font title="教室">测试教室</font>
                </div></td>${"<td></td>".repeat(5)}
              </tr></tbody>
            </table>
        """.trimIndent()

        val result = TimetableParser.parse(html, "student", semester)
        val course = result.courses.single()
        assertEquals(DayOfWeek.TUESDAY, course.dayOfWeek)
        assertEquals(setOf(1, 2), course.sections)
        assertEquals("测试教师", course.teacher)
        assertEquals("测试教室", course.classroom)
        assertEquals("1-16周", course.weeksString)
        assertNull(result.note)
    }

    @Test
    fun timetableReadsWrappedMetadataAndKeepsOneCopyOfEachMultiperiodCourse() = runTest {
        val lesson = """
            <div class="kbcontent">
                实验课<br><span><font title="周次(节次)">1-8(周)</font></span>[01-02-03-04]节<br>
                <span><font title="教室">实验室</font></span>
            </div>
        """.trimIndent()
        fun row(section: String, lessonHtml: String) =
            "<tr><th>$section</th><td>$lessonHtml</td>${"<td></td>".repeat(6)}</tr>"

        val html = """
            <table id="kbtable"><tbody>
                ${row("1–2", lesson)}
                ${row("3–4", lesson)}
                ${row("5–6", lesson.replace("01-02-03-04", "05-06"))}
            </tbody></table>
        """.trimIndent()

        val result = TimetableParser.parse(html, "student", semester)
        assertEquals(listOf(setOf(1, 2, 3, 4), setOf(5, 6)), result.courses.map { it.sections })
        assertEquals(listOf("1-8(周)", "1-8(周)"), result.courses.map { it.weeksString })
        assertEquals(listOf("实验室", "实验室"), result.courses.map { it.classroom })
    }

    @Test
    fun aMissingTimetableIsAnUnreadableResponseWhileAnEmptyGridIsValid() = runTest {
        assertFailsWith<TimetableFormatException> {
            TimetableParser.parse("<html><body>系统提示</body></html>", "student", semester)
        }
        assertFailsWith<TimetableFormatException> {
            TimetableParser.parse(emptyTable("kbtable"), "student", semester)
        }
        val result = TimetableParser.parse(
            """<table id="kbtable"><tbody><tr><th>第一节</th>${"<td></td>".repeat(7)}</tr>
              <tr><th></th><td colspan="7">未安排时间课程：</td></tr></tbody></table>""",
            "student",
            semester,
        )
        assertEquals(emptyList(), result.courses)
        assertNull(result.note)
    }

    private fun emptyTable(id: String) = """<table id="$id"><tbody><tr><th>标题</th></tr></tbody></table>"""

    private val semester = Semester.parse("2026-2027-1")
    private val legacyTimetable = """
        <table id="kbtable">
          <tbody><tr><th>节次</th><th colspan="7">星期</th></tr>
            <tr><th>第一节</th><td><div></div><div></div><div></div><div class="kbcontent">
              测试课程<br><font title="老师">测试教师</font><font title="周次(节次)">1-16周</font>
              [01-02]节<br><font title="教室">测试教室</font>
            </div></td>${"<td></td>".repeat(6)}</tr>
            ${("<tr><th>节次</th>" + "<td></td>".repeat(7) + "</tr>").repeat(5)}
            <tr><th></th><td colspan="7">未安排时间课程：课程设计</td></tr>
          </tbody>
        </table>
    """.trimIndent()
}
