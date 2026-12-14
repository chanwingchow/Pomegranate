package com.chow.pomegranate.ui.screen.feature

import com.chow.pomegranate.repository.TimetableTestSession
import com.chow.pomegranate.repository.memoryAcademicSnapshots
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ExemptionCacheTest {
    @Test
    fun deletionOnlyAffectsTheConfirmedOwnerSemesterAndFeature() = runTest {
        val snapshots = memoryAcademicSnapshots()
        val session = TimetableTestSession()
        val owner = LocalAccount("demo")
        val other = LocalAccount("other")
        val demo = owner.copy(isDemo = true)
        val semester = Semester.now()
        val route = ExemptionDeleteRoute(owner.userId, owner.isDemo, semester.toString())
        val key = exemptionKey(semester)
        val serializer = String.serializer()
        for (account in listOf(owner, other, demo)) snapshots.save(account, key, serializer, "saved")
        snapshots.save(owner, exemptionKey(semester.previous()), serializer, "previous")
        snapshots.save(owner, "exam:$semester", serializer, "exam")

        session.userId.value = other.userId
        assertFailsWith<IllegalStateException> { snapshots.deleteExemption(session, route) }
        assertEquals("saved", snapshots.read(owner, key, serializer))
        session.userId.value = owner.userId
        snapshots.deleteExemption(session, route)
        assertNull(snapshots.read(owner, key, serializer))
        assertEquals(listOf(semester.previous()), snapshots.observeSemesters(owner, "exemption:").first())
        assertEquals("exam", snapshots.read(owner, "exam:$semester", serializer))
        assertEquals("saved", snapshots.read(other, key, serializer))
        assertEquals("saved", snapshots.read(demo, key, serializer))
    }
}
