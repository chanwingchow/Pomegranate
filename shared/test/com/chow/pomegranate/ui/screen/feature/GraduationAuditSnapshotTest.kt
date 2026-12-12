package com.chow.pomegranate.ui.screen.feature

import com.chow.pomegranate.repository.LocalAcademicLoad
import com.chow.pomegranate.repository.TimetableTestSession
import com.chow.pomegranate.repository.loadLocalFirst
import com.chow.pomegranate.repository.memoryAcademicSnapshots
import com.chow.pomegranate.service.academic.affairs.model.GraduationAudit
import com.chow.pomegranate.service.academic.affairs.model.GraduationAuditItem
import com.chow.pomegranate.session.LocalAccount
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GraduationAuditSnapshotTest {
    @Test
    fun failedRefreshKeepsTheRightAccountAndPageSnapshot() = runTest {
        val snapshots = memoryAcademicSnapshots()
        val owner = LocalAccount("demo")
        val major = graduationAuditSnapshot(true)
        val minor = graduationAuditSnapshot(false)
        val record = GraduationAuditItem("2026", "审核", "主修", "自动", 3.7, "85%", "100%", null, "")
        val audit = GraduationAudit(owner.userId, listOf(record))
        snapshots.save(owner, major.key, major.serializer, audit)
        snapshots.save(owner, minor.key, minor.serializer, audit.copy(items = emptyList()))
        val saved = assertNotNull(snapshots.readSnapshot(owner, major.key, major.serializer))
        val results = snapshots.loadLocalFirst(
            TimetableTestSession(), owner, major.key, major.serializer, manual = true,
        ) { error("Offline") }.toList()

        assertEquals(LocalAcademicLoad.Data(audit, saved.syncedAtMillis), results.first())
        assertIs<LocalAcademicLoad.Failure>(results.last())
        assertEquals(saved, snapshots.readSnapshot(owner, major.key, major.serializer))
        assertEquals(emptyList(), snapshots.read(owner, minor.key, minor.serializer)?.items)
        assertNull(snapshots.read(LocalAccount("other"), major.key, major.serializer))
    }
}
