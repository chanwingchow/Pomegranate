package com.chow.pomegranate.ui.component

import com.chow.pomegranate.repository.ClassroomReplacementRule
import com.chow.pomegranate.repository.ClassroomReplacements
import kotlin.test.Test
import kotlin.test.assertEquals

class TimetableCourseCardTest {
    @Test
    fun compactClassroomsGiveRoomNumbersTheirOwnLine() {
        assertEquals("一教\n409", compactTimetableClassroom("一教(SJ1)409"))
        assertEquals("二教\n217", compactTimetableClassroom("二教(SJ)217"))
        assertEquals("实验楼\n135", compactTimetableClassroom("实验楼（SS）135"))
        assertEquals("厚德楼\n104", compactTimetableClassroom("厚德楼(SJ3)104"))
        assertEquals("同心楼\n402-1", compactTimetableClassroom("同心楼402-1"))
        assertEquals("北三\n503", compactTimetableClassroom("北三503"))
        assertEquals("教学楼\nA105", compactTimetableClassroom("教学楼 A105"))
    }

    @Test
    fun compactClassroomsPreserveOtherLocationFormats() {
        assertEquals("篮球场", compactTimetableClassroom("篮球场"))
        assertEquals("实验楼（A301）", compactTimetableClassroom("实验楼（A301）"))
        assertEquals("实验楼（机房）111", compactTimetableClassroom("实验楼（机房）111"))
        assertEquals("实验楼201\n实验楼302", compactTimetableClassroom("实验楼201\n实验楼302"))
    }

    @Test
    fun customReplacementCanReadAndWriteParenthesesBeforeCompaction() {
        val rules = ClassroomReplacements(
            listOf(
                ClassroomReplacementRule("full-code", "励学楼(SJ1)", "一教 (AB)"),
                ClassroomReplacementRule("new-code", "实验楼", "实验楼（CD）"),
                ClassroomReplacementRule("name-only", "笃行楼", "二教"),
            )
        )
        assertEquals("一教 (AB)409", rules.formatForTimetable("励学楼(SJ1)409", ::compactTimetableClassroom))
        assertEquals("实验楼（CD）135", rules.formatForTimetable("实验楼135", ::compactTimetableClassroom))
        assertEquals("二教\n217", rules.formatForTimetable("笃行楼(SJ2)217", ::compactTimetableClassroom))
        assertEquals("厚德楼\n104", rules.formatForTimetable("厚德楼(SJ3)104", ::compactTimetableClassroom))
    }
}
