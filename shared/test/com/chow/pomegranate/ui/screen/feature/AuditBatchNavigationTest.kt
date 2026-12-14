package com.chow.pomegranate.ui.screen.feature

import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.savedStateConfiguration
import com.chow.pomegranate.service.academic.affairs.model.CourseTimetable
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import kotlinx.datetime.DayOfWeek
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AuditBatchNavigationTest {
    private val account = LocalAccount("student", true)
    private val semester = Semester(2026, Semester.Term.First)
    private val first = TimetableCourse("高数", "李老师", "1-16周", "101", DayOfWeek.MONDAY, setOf(1, 2))
    private val second = first.copy(name = "英语")

    @Test
    fun allDialogsRoundTripThroughNavigationAndOpenOnlyOnce() {
        val json = Json { serializersModule = savedStateConfiguration.serializersModule }
        val serializer = PolymorphicSerializer(NavKey::class)
        val stack = mutableListOf<NavKey>(CourseTimetableRoute)
        for (mode in AuditBatchMode.entries) {
            val checked = if (mode == AuditBatchMode.Edit) setOf(second) else emptySet()
            repeat(2) { stack.openAuditBatch(account, semester, mode, listOf(first, second), checked) }
            assertEquals(2, stack.size)
            val key = stack.removeLast() as AuditBatchRoute
            assertEquals(key, json.decodeFromString(serializer, json.encodeToString(serializer, key)))
            assertEquals(account, key.account)
            assertEquals(semester, key.semester)
            val expected = when (mode) {
                AuditBatchMode.Edit -> listOf(1)
                AuditBatchMode.Review, AuditBatchMode.ReviewRemoval -> listOf(0, 1)
                else -> emptyList()
            }
            assertEquals(expected, key.initialSelection())
        }
        stack.openAuditBatch(account, semester, AuditBatchMode.Review, emptyList())
        assertEquals(1, stack.size)
    }

    @Test
    fun longPressSelectsTheSavedAuditButNeverTheOfficialClass() {
        val selection = SchoolAuditSelection(account, CourseTimetable(semester, listOf(first, second)))
        val saved = first.copy(isAudited = true)
        selection.begin(listOf(first))
        selection.update(emptySet(), setOf(saved))
        assertEquals(setOf(saved), selection.selected)
        assertTrue(selection.selected.all { it.isAudited })
        selection.toggleAll(listOf(first))
        assertTrue(selection.selected.isEmpty())
        selection.toggleAll(listOf(second))
        assertTrue(selection.selected.isEmpty())
    }

    @Test
    fun auditedOnlyCombinesWithSearchAndFiltersAndPreservesHiddenChecks() {
        val other = first.copy(dayOfWeek = DayOfWeek.FRIDAY)
        val selection = SchoolAuditSelection(account, CourseTimetable(semester, listOf(first, other)))
        val saved = first.copy(isAudited = true)
        val missing = second.copy(isAudited = true)
        selection.begin(listOf(other))
        selection.update(setOf(other), setOf(saved, missing))
        val shown = selection.savedAudits.filterSchoolTimetable("高数", SchoolTimetableFilters(weekday = 1))
        assertEquals(listOf(saved), shown)
        assertTrue(selection.savedAudits.filterSchoolTimetable("高数", SchoolTimetableFilters(weekday = 5)).isEmpty())
        selection.toggleAll(shown)
        assertEquals(setOf(saved, other), selection.selected)
        selection.toggleAll(shown)
        assertEquals(setOf(other), selection.selected)
        selection.finish()
        selection.updateSaved(setOf(missing))
        assertEquals(listOf(missing), selection.savedAudits)
    }

    @Test
    fun sharedSelectionSplitsMixedSessionsAndKeepsTheUnsubmittedAction() {
        val other = first.copy(dayOfWeek = DayOfWeek.FRIDAY)
        val selection = SchoolAuditSelection(account, CourseTimetable(semester, listOf(first, other)))
        val saved = first.copy(isAudited = true)
        val missing = second.copy(isAudited = true)
        selection.begin(listOf(first, other))
        selection.update(setOf(other), setOf(saved, missing))
        assertEquals(listOf(missing), selection.extraAudits)
        assertEquals(setOf(saved, other), selection.selected)
        val (remove, add) = selection.selected.partition { it.isAudited }
        assertEquals(listOf(saved), remove)
        assertEquals(listOf(other), add)
        selection.replace(remove, emptyList())
        selection.update(setOf(first, other), setOf(missing))
        assertEquals(setOf(other), selection.selected)
        selection.toggleAll(listOf(first, other, missing))
        assertEquals(setOf(first, other, missing), selection.selected)
        selection.toggleAll(listOf(first, other, missing))
        assertTrue(selection.selected.isEmpty())
        selection.finish()
        assertFalse(selection.active)
    }
}
