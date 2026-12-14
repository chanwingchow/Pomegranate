package com.chow.pomegranate.ui.screen.feature

import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.LocalAcademicLoad
import com.chow.pomegranate.repository.TimetableTestSession
import com.chow.pomegranate.repository.memoryAcademicSnapshots
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.Exemption
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ExemptionViewModelTest {
    @Test
    fun reattachingToTheSameSemesterDoesNotReloadOrRestoreDeletedData() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val requests = mutableListOf<Semester>()
        val snapshots = memoryAcademicSnapshots()
        val mock = MockAcademicAffairs(0, 0)
        val service = object : AcademicAffairs by mock {
            override val enrollment = object : AcademicAffairs.Enrollment by mock.enrollment {
                override suspend fun getExemption(semester: Semester): Exemption {
                    requests += semester
                    return Exemption("demo", semester, emptyList())
                }
            }
        }
        val model = ExemptionViewModel(service, TimetableTestSession(), snapshots)
        try {
            val term = Semester.now()
            model.selectSemester(term)
            testScheduler.runCurrent()
            val loaded = model.uiState.first()
            assertTrue(loaded.result is LocalAcademicLoad.Data)
            model.selectSemester(Semester.parse(term.toString()))
            testScheduler.runCurrent()
            assertEquals(loaded, model.uiState.first())
            assertEquals(listOf(term), requests)

            snapshots.delete(LocalAccount("demo"), exemptionKey(term))
            testScheduler.runCurrent()
            model.selectSemester(term)
            testScheduler.runCurrent()
            assertTrue(model.uiState.value.deleted)
            assertEquals(listOf(term), requests)

            model.refresh()
            testScheduler.runCurrent()
            model.selectSemester(term.previous())
            testScheduler.runCurrent()
            assertEquals(listOf(term, term, term.previous()), requests)
        } finally {
            model.viewModelScope.cancel()
            testScheduler.runCurrent()
            Dispatchers.resetMain()
        }
    }
}
