package com.chow.pomegranate.service.academic.affairs.internal.parser

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AcademicProgressParserTest {
    @Test
    fun keepsModuleAndCoursesWhenEarnedCreditsTotalIsBlank() = runTest {
        val module = AcademicProgressParser.parse(progressHtml("&nbsp;"), "student", true)
            .modules.single()

        assertEquals("通识教育", module.name)
        assertEquals(6.0, module.requiredCredits)
        assertNull(module.earnedCredits)
        assertEquals("C001", module.courses.single().courseId)
        assertEquals(2.5, module.courses.single().credits)
    }

    @Test
    fun preservesNumericEarnedCreditsTotalIncludingZero() = runTest {
        for ((text, expected) in listOf("0" to 0.0, "2.5" to 2.5)) {
            val module = AcademicProgressParser.parse(progressHtml(text), "student", true)
                .modules.single()

            assertEquals(expected, module.earnedCredits)
        }
    }

    private fun progressHtml(earnedCredits: String) = """
        <table class="Nsb_r_list Nsb_table">
            <tr><th colspan="9">通识教育</th></tr>
            <tr>
                <th>课程模块</th><th>性质</th><th>课程编号</th><th>课程名称</th><th>学分</th>
                <th>建议修读学期</th><th>免修</th><th>应修学分</th><th>已获学分</th>
            </tr>
            <tr>
                <td>通识教育</td><td>选修</td><td>C001</td><td>音乐鉴赏</td><td>2.5</td>
                <td>1,2</td><td></td><td>6</td><td></td>
            </tr>
            <tr><td colspan="7">合计</td><td>6</td><td>$earnedCredits</td></tr>
        </table>
    """.trimIndent()
}
