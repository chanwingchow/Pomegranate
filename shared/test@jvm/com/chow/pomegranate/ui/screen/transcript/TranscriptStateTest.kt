package com.chow.pomegranate.ui.screen.transcript

import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.TranscriptRepository
import com.chow.pomegranate.repository.memoryAcademicSnapshots
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.LevelTranscript
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class TranscriptStateTest {
    @Test
    fun refreshKeepsExplicitAllSemestersQueriesAndFailedFilter() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val model = TranscriptViewModel(
            TranscriptRepository(MockAcademicAffairs(0, 0)),
            TranscriptSession(), memoryAcademicSnapshots(),
        )
        try {
            advanceUntilIdle()
            val state = assertIs<TranscriptUiState.Content>(model.uiState.value)
            assertNotNull(state.course?.getOrNull())
            assertNotNull(state.level?.getOrNull())
            assertEquals(Semester.now().toString(), model.filters.value.semester)
            model.selectSemester(null)
            model.submitCourseKeyword("程序")
            model.submitLevelKeyword("英语")
            model.showFailedOnly(true)
            val chosen = model.filters.value
            model.refresh()
            advanceUntilIdle()
            assertEquals(chosen, model.filters.value)
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun courseGradesDisplayBeforeLevelGradesAndStayVisibleWhenOnlyLevelGradesAreRetried() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val demo = MockAcademicAffairs(0, 0)
        val firstLevelRequest = CompletableDeferred<LevelTranscript>()
        var courseRequests = 0
        var levelRequests = 0
        val api = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getCourseTranscript() = demo.enrollment.getCourseTranscript()
                    .also { courseRequests++ }

                override suspend fun getLevelTranscript() = if (++levelRequests == 1) {
                    firstLevelRequest.await()
                } else demo.enrollment.getLevelTranscript()
            }
        }
        val model = TranscriptViewModel(TranscriptRepository(api), TranscriptSession(), memoryAcademicSnapshots())
        try {
            runCurrent()
            val loading = assertIs<TranscriptUiState.Content>(model.uiState.value)
            val course = assertNotNull(loading.course?.getOrNull())
            assertNull(loading.level)

            firstLevelRequest.completeExceptionally(IllegalStateException("等级成绩加载失败"))
            advanceUntilIdle()
            val failed = assertIs<TranscriptUiState.Content>(model.uiState.value)
            assertSame(course, failed.course?.getOrNull())
            assertEquals("等级成绩加载失败", failed.level?.exceptionOrNull()?.message)

            model.retry(TranscriptTab.Level)
            advanceUntilIdle()
            val retried = assertIs<TranscriptUiState.Content>(model.uiState.value)
            assertSame(course, retried.course?.getOrNull())
            assertNotNull(retried.level?.getOrNull())
            assertEquals(1, courseRequests)
            assertEquals(2, levelRequests)
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun courseGradeRetryPreservesTheLoadedLevelGradesAndTheirSearch() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val demo = MockAcademicAffairs(0, 0)
        var courseRequests = 0
        val api = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getCourseTranscript() = if (++courseRequests == 1) {
                    error("课程成绩加载失败")
                } else demo.enrollment.getCourseTranscript()
            }
        }
        val model = TranscriptViewModel(TranscriptRepository(api), TranscriptSession(), memoryAcademicSnapshots())
        try {
            advanceUntilIdle()
            val failed = assertIs<TranscriptUiState.Content>(model.uiState.value)
            val level = assertNotNull(failed.level?.getOrNull())
            assertEquals("课程成绩加载失败", failed.course?.exceptionOrNull()?.message)
            model.submitLevelKeyword("英语")

            model.retry(TranscriptTab.Course)
            advanceUntilIdle()
            val retried = assertIs<TranscriptUiState.Content>(model.uiState.value)
            assertSame(level, retried.level?.getOrNull())
            assertNotNull(retried.course?.getOrNull())
            assertEquals("英语", model.filters.value.levelKeyword)
            assertEquals(Semester.now().toString(), model.filters.value.semester)
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }
}

private class TranscriptSession : SessionManager {
    override val userId = MutableStateFlow<String?>(MockAcademicAffairs.USER_ID)
    override val state = MutableStateFlow<SessionState>(SessionState.Active)
    override val accounts = MutableStateFlow(emptyList<Account>())
    override suspend fun awaitLogin(): Boolean = false
    override suspend fun getCaptcha(): ByteArray = error("Unused")
    override suspend fun signIn(request: LoginRequest) = SignInResult.Complete
    override suspend fun login(
        userId: String,
        password: String,
        secondClassroomPassword: String,
        captcha: String
    ) = Unit

    override suspend fun autoLogin() = Unit
    override suspend fun switchAccount(userId: String) = Unit
    override suspend fun deleteAccount(userId: String) = Unit
    override suspend fun refresh() = Unit
    override suspend fun logout() = Unit
}
