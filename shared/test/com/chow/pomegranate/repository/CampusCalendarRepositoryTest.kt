package com.chow.pomegranate.repository

import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CampusCalendarRepositoryTest {
    @Test
    fun currentCalendarIsProtectedAndDeletionClearsOnlyTheConfirmedCache() = runTest {
        val session = TimetableTestSession()
        val snapshots = memoryAcademicSnapshots()
        val calendars = CampusCalendarRepository(MockAcademicAffairs(0, 0), session, snapshots)
        val owner = LocalAccount("demo")
        val current = Semester.now()
        val previous = current.previous()
        val dates = calendars.get(current, owner)
        val oldDates = calendars.get(previous, owner)
        val saved = snapshots.observeSemesters(owner, CampusCalendarPrefix)
        assertEquals(listOf(current, previous), saved.first())
        assertFailsWith<IllegalStateException> { calendars.deleteSaved(owner, current) }
        session.userId.value = "other"
        assertFailsWith<IllegalStateException> { calendars.deleteSaved(owner, previous) }
        assertEquals(oldDates, calendars.readSaved(owner, previous))

        session.userId.value = owner.userId
        snapshots.save(owner, "exam:$previous", String.serializer(), "exam")
        calendars.deleteSaved(owner, previous)
        assertNull(calendars.readSaved(owner, previous))
        assertEquals(listOf(current), saved.first())
        assertEquals(dates, calendars.readSaved(owner, current))
        assertEquals("exam", snapshots.read(owner, "exam:$previous", String.serializer()))
        assertEquals(oldDates, calendars.get(previous, owner))
    }
}
