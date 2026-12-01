package com.chow.pomegranate.service.academic.affairs.internal.parser

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AcademicAlertParserTest {
    @Test
    fun readsPageCountAndUsesTheRequestedPageWhenTheInputIsBlank() = runTest {
        val html = """
            <table class="Nsb_r_list Nsb_table"><tbody><tr><th>学业预警</th></tr></tbody></table>
            <div class="Nsb_r_list_fy"><label>当前页 <input name="pageIndex" value=""></label><span>共 3 页</span></div>
        """.trimIndent()
        val result = AcademicAlertParser.parse(html, userId = "demo", requestedPageIndex = 2)
        assertEquals(2, result.pageIndex)
        assertEquals(3, result.pageCount)
    }
}
