package com.chow.pomegranate.ui.screen.exam

import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.ExamRepository
import com.chow.pomegranate.repository.TimetableTestSession
import com.chow.pomegranate.repository.memoryAcademicSnapshots
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.ExamSchedule
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

@OptIn(ExperimentalCoroutinesApi::class)
class ExamLocalFirstTest {
    @Test
    fun currentExamsSyncOnEntryAndKeepSavedDataOnFailure() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val demo = MockAcademicAffairs(0, 0)
        val session = TimetableTestSession()
        val owner = LocalAccount("demo")
        val term = Semester.now()
        val saved = demo.enrollment.getExamSchedule(term).copy(userId = owner.userId)
        val snapshots = memoryAcademicSnapshots()
        snapshots.save(owner, "exam:$term", ExamSchedule.serializer(), saved)
        val remote = CompletableDeferred<ExamSchedule>()
        var calls = 0
        val service = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getExamSchedule(semester: Semester): ExamSchedule {
                    calls++
                    return remote.await()
                }
            }
        }
        val model = ExamViewModel(ExamRepository(service), session, snapshots)
        try {
            runCurrent()
            assertEquals(1, calls)
            val initial = assertIs<ExamUiState.Success>(model.uiState.value)
            assertEquals(saved, initial.examSchedule)
            assertEquals(true, initial.syncing)
            remote.completeExceptionally(IllegalStateException("offline"))
            runCurrent()
            assertEquals(initial.copy(syncing = false), model.uiState.value)
            assertEquals(saved, snapshots.read(owner, "exam:$term", ExamSchedule.serializer()))
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun showsOnlyTheSelectedSemesterAndKeepsCachedExamsWhileSyncingSilently() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val demo = MockAcademicAffairs(0, 0)
        val account = LocalAccount("saved-user")
        val loggedIn = TimetableTestSession().also {
            it.userId.value = null
            it.state.value = SessionState.Inactive
        }
        val session = object : SessionManager by loggedIn {
            override val localAccount = MutableStateFlow(account)
            override suspend fun awaitLogin(): Boolean {
                state.first { it == SessionState.Active }
                return true
            }
        }
        val previous = Semester.now().previous()
        val saved = demo.enrollment.getExamSchedule(previous).copy(userId = account.userId)
        val snapshots = memoryAcademicSnapshots()
        snapshots.save(account, "exam:$previous", ExamSchedule.serializer(), saved)
        val remote = CompletableDeferred<ExamSchedule>()
        val calls = mutableListOf<Semester>()
        val service = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getExamSchedule(semester: Semester): ExamSchedule {
                    calls.add(semester)
                    return remote.await()
                }
            }
        }
        val model = ExamViewModel(ExamRepository(service), session, snapshots)
        try {
            runCurrent()
            assertSame(ExamUiState.Loading, model.uiState.value)
            assertEquals(emptyList(), calls)
            model.selectSemester(previous)
            runCurrent()
            val cached = assertIs<ExamUiState.Success>(model.uiState.value)
            assertEquals(saved, cached.examSchedule)
            assertNotNull(cached.cachedAtMillis)
            assertFalse(model.isRefreshing.value)
            assertEquals(emptyList(), calls)

            loggedIn.userId.value = account.userId
            loggedIn.state.value = SessionState.Active
            runCurrent()
            assertEquals(emptyList(), calls)
            assertSame(cached, model.uiState.value)
            assertFalse(model.isRefreshing.value)
            model.refresh()
            runCurrent()
            assertEquals(listOf(previous), calls)

            val updated = saved.copy(exams = emptyList())
            remote.complete(updated)
            runCurrent()
            val synchronized = assertIs<ExamUiState.Success>(model.uiState.value)
            assertEquals(updated, synchronized.examSchedule)
            assertNull(synchronized.cachedAtMillis)
            assertEquals(updated, snapshots.read(account, "exam:$previous", ExamSchedule.serializer()))
            assertNull(snapshots.read(account, "exam:${previous.next()}", ExamSchedule.serializer()))
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }
}
