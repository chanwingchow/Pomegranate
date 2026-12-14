package com.chow.pomegranate.ui.screen.feature

import com.chow.pomegranate.service.academic.affairs.model.ExemptionItem
import kotlin.test.Test
import kotlin.test.assertEquals

class ExemptionFilteringTest {
    private val course = ExemptionItem(
        "CS201", "数据结构", "计算机学院", "李老师", 32.0, 2.0, "考试",
        "课程冲突", "审核通过", null, null,
    )
    private val rejected = course.copy(status = " 审核未通过 ")
    private val pending = course.copy(courseId = "CS202", status = "待审核")
    private val records = listOf(course, rejected, pending)
    private val labels = mapOf("审核通过" to "Approved", "未通过" to "Rejected", "审核中" to "In review")

    @Test
    fun statusAndKeywordMustBothMatch() {
        assertEquals(listOf(course), records.filterExemptions(" cs201 ", "审核通过", labels))
        assertEquals(listOf(rejected), records.filterExemptions("冲突", "未通过", labels))
        assertEquals(emptyList(), records.filterExemptions("cs201", "审核中", labels))
        assertEquals(listOf(pending), records.filterExemptions("REVIEW", null, labels))
        assertEquals(records, records.filterExemptions(" ", null, labels))
    }

    @Test
    fun missingAndUnrecognizedStatusesStaySeparate() {
        val missing = course.copy(status = null)
        val other = course.copy(status = "已撤回")
        val items = listOf(missing, other)
        assertEquals(listOf(missing), items.filterExemptions("", "", labels))
        assertEquals(listOf(other), items.filterExemptions("", "已撤回", labels))
        assertEquals("未通过", course.copy(status = "審核未通過").statusKey())
    }
}
