package com.chow.pomegranate.ui.screen.exam

import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.match
import com.chow.pomegranate.repository.ExamDisplayPreferences
import com.chow.pomegranate.repository.ExamRepository
import com.chow.pomegranate.repository.ExamTable
import com.chow.pomegranate.repository.ExamRecord
import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.repository.TimetableRepository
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
import kotlin.test.assertTrue
import kotlin.test.assertSame

@OptIn(ExperimentalCoroutinesApi::class)
class ExamLocalFirstTest {
    private val preferences = object : ExamDisplayPreferences {
        override val showImportsWithOfficial = MutableStateFlow(false)
        override suspend fun setShowImportsWithOfficial(enabled: Boolean) {
            showImportsWithOfficial.value = enabled
        }
    }

    @Test
    fun guestCanBrowseChooseAndDeleteByTermWithoutSharingWithAccounts() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val service = MockAcademicAffairs(0, 0)
        val session = TimetableTestSession().apply {
            userId.value = null
            state.value = SessionState.Inactive
        }
        val snapshots = memoryAcademicSnapshots()
        val current = Semester.now()
        val other = current.previous()
        val exam = service.enrollment.getExamSchedule(current).exams.first()
        val record = ExamRecord("001", "微积分", "", "教师", "一班", "", exam.startTime, exam.endTime)
        val table = ExamTable(listOf(record))
        val model = ExamViewModel(
            ExamRepository(service), session, snapshots, TimetableRepository(service, session, snapshots), preferences,
        )
        try {
            runCurrent()
            val guest = assertNotNull(model.imports.value)
            assertNull(guest.owner)
            model.saveImports(guest, table, other)
            model.saveImports(guest, table)
            val active = assertNotNull(model.imports.value)
            assertEquals(emptyList(), active.exams)
            val browsing = assertIs<ExamUiState.Success>(model.uiState.value)
            assertEquals(true, browsing.browsingTable)
            assertEquals("微积分", browsing.examSchedule.exams.single().courseName)
            model.saveImports(active, table.choose(active.options.single()))
            val personal = assertIs<ExamUiState.Success>(model.uiState.value)
            assertFalse(personal.browsingTable)
            assertEquals("微积分", personal.examSchedule.exams.single().courseName)
            assertEquals(listOf(current, other), model.importedSemesters(null).first())
            assertEquals(
                listOf(ExamViewModel.SavedExams(current, null, 1), ExamViewModel.SavedExams(other, null, 1)),
                model.savedExams(null).first(),
            )
            assertEquals(emptyList(), model.importedSemesters(LocalAccount("demo")).first())
            model.saveImports(assertNotNull(model.imports.value), null, other)
            assertEquals(listOf(current), model.importedSemesters(null).first())
            model.selectSemester(other)
            runCurrent()
            assertNull(model.imports.value?.table)
            assertSame(ExamUiState.NotLoggedIn, model.uiState.value)
            model.selectSemester(current)
            runCurrent()
            assertEquals(1, model.imports.value?.exams?.size)
            session.userId.value = "demo"
            runCurrent()
            assertNull(model.imports.value?.table)
            session.userId.value = null
            runCurrent()
            assertEquals(1, model.imports.value?.exams?.size)
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun timetableFilterOnlyChangesVisibleCoursesAndPreservesSelections() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val service = MockAcademicAffairs(0, 0)
        val session = TimetableTestSession()
        val snapshots = memoryAcademicSnapshots()
        val term = Semester.now().previous()
        val owner = LocalAccount("demo")
        val exam = service.enrollment.getExamSchedule(term).exams.first()
        val lesson = service.enrollment.getTimetable(term).courses.first().copy(name = "数学", teacher = "张老师")
        val record = ExamRecord("001", "数学", "", "张老师", "一班", "", exam.startTime, exam.endTime)
        val table = ExamTable(listOf(record, record.copy(id = "002", name = "英语")))
        snapshots.save(owner, "personal_timetable:$term", Timetable.serializer(), Timetable(owner.userId, term, listOf(lesson), null))
        snapshots.save(owner, "exam_import:$term", ExamTable.serializer(), table)
        val model = ExamViewModel(
            ExamRepository(service), session, snapshots, TimetableRepository(service, session, snapshots), preferences,
        )
        try {
            model.selectSemester(term)
            runCurrent()
            assertEquals("数学", model.imports.value?.exams?.single()?.courseName)
            val local = assertNotNull(model.imports.value)
            val before = model.uiState.value
            val all = local.visibleOptions(table, timetableOnly = false)
            assertEquals(2, all.size)
            val math = local.visibleOptions(table, timetableOnly = true).single()
            assertTrue(math.selected && math.recommended)
            assertEquals(math, all.single { it.selected })
            val draft = table.choose(all.single { it.exam.courseName == "英语" })
            assertEquals(listOf(math), local.visibleOptions(draft, timetableOnly = true))
            assertTrue(local.visibleOptions(draft, timetableOnly = false).all { it.selected })
            assertSame(before, model.uiState.value)
            model.saveImports(local, draft)
            val saved = assertNotNull(model.imports.value)
            assertEquals(setOf("英语", "数学"), saved.exams.map { it.courseName }.toSet())
            val deselected = draft.choose(math)
            assertFalse(saved.visibleOptions(deselected, timetableOnly = true).single().selected)
            assertEquals("英语", saved.visibleOptions(deselected, timetableOnly = false).single { it.selected }.exam.courseName)
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun importsStaySeparateAcrossSemesterSwitchAndClear() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val service = MockAcademicAffairs(0, 0)
        val session = TimetableTestSession()
        val snapshots = memoryAcademicSnapshots()
        val term = Semester.now().previous()
        val owner = LocalAccount("demo")
        val official = service.enrollment.getExamSchedule(term).copy(userId = owner.userId)
        val extra = official.exams.first().copy(
            courseName = "额外课程", courseId = "extra", campus = null, classroom = "", imported = true,
        )
        val record = ExamRecord(extra.courseId, extra.courseName, "", "教师", "一班", "", extra.startTime, extra.endTime)
        val table = ExamTable(listOf(record, record.copy(name = "未选课程", id = "other")))
        val lesson = service.enrollment.getTimetable(term).courses.first().copy(name = extra.courseName, teacher = record.teacher)
        val timetable = Timetable(owner.userId, term, listOf(lesson), null)
        snapshots.save(owner, "exam:$term", ExamSchedule.serializer(), official)
        val model = ExamViewModel(
            ExamRepository(service), session, snapshots, TimetableRepository(service, session, snapshots), preferences,
        )
        try {
            model.selectSemester(term)
            runCurrent()
            model.saveImports(assertNotNull(model.imports.value), table)
            assertEquals(official, assertIs<ExamUiState.Success>(model.uiState.value).examSchedule)
            snapshots.save(owner, "personal_timetable:$term", Timetable.serializer(), timetable)
            runCurrent()
            assertEquals(listOf(extra), model.imports.value?.exams)
            assertEquals(official, assertIs<ExamUiState.Success>(model.uiState.value).examSchedule)
            model.setShowImportsWithOfficial(true)
            runCurrent()
            assertEquals(true, preferences.showImportsWithOfficial.value)
            assertEquals(official.exams + extra, assertIs<ExamUiState.Success>(model.uiState.value).examSchedule.exams)
            assertEquals(
                listOf(ExamViewModel.SavedExams(term, official.exams.size, 2)),
                model.savedExams(owner).first(),
            )
            assertEquals(official, snapshots.read(owner, "exam:$term", ExamSchedule.serializer()))
            model.selectSemester(term.previous())
            runCurrent()
            assertEquals(emptyList(), model.imports.value?.exams)
            model.selectSemester(term)
            runCurrent()
            assertEquals(official.exams + extra, assertIs<ExamUiState.Success>(model.uiState.value).examSchedule.exams)
            model.setShowImportsWithOfficial(false)
            runCurrent()
            assertEquals(official, assertIs<ExamUiState.Success>(model.uiState.value).examSchedule)
            assertEquals(table, model.imports.value?.table)
            assertEquals(listOf(extra), model.imports.value?.exams)
            snapshots.save(owner, "personal_timetable:$term", Timetable.serializer(),
                timetable.copy(courses = listOf(lesson.copy(name = "未选课程"))))
            runCurrent()
            assertEquals("未选课程", model.imports.value?.exams?.single()?.courseName)
            assertEquals(table, snapshots.read(owner, "exam_import:$term", ExamTable.serializer()))
            model.saveImports(assertNotNull(model.imports.value), null)
            assertNull(snapshots.read(owner, "exam_import:$term", ExamTable.serializer()))
            assertEquals(official, assertIs<ExamUiState.Success>(model.uiState.value).examSchedule)
            assertEquals(official, snapshots.read(owner, "exam:$term", ExamSchedule.serializer()))
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun clearingOfficialCacheKeepsImportsAndRefreshCanRestoreOfficialExams() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val demo = MockAcademicAffairs(0, 0)
        val term = Semester.now()
        val owner = LocalAccount("demo")
        val session = TimetableTestSession()
        val official = demo.enrollment.getExamSchedule(term).copy(userId = owner.userId)
        val exam = official.exams.first()
        val record = ExamRecord(exam.courseId, exam.courseName, "", "教师", "一班", "", exam.startTime, exam.endTime)
        val table = ExamTable(listOf(record))
        val selected = table.choose(table.match(emptyList(), true).single())
        val snapshots = memoryAcademicSnapshots()
        snapshots.save(owner, "exam:$term", ExamSchedule.serializer(), official)
        snapshots.save(owner, "exam_import:$term", ExamTable.serializer(), selected)
        val remote = CompletableDeferred<ExamSchedule>()
        val service = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getExamSchedule(semester: Semester) = remote.await()
            }
        }
        val model = ExamViewModel(
            ExamRepository(service), session, snapshots, TimetableRepository(service, session, snapshots), preferences,
        )
        try {
            runCurrent()
            assertEquals(official, assertIs<ExamUiState.Success>(model.uiState.value).examSchedule)
            model.deleteOfficialCache(assertNotNull(model.imports.value), term)
            remote.complete(official)
            runCurrent()
            assertNull(snapshots.read(owner, "exam:$term", ExamSchedule.serializer()))
            assertEquals(selected, snapshots.read(owner, "exam_import:$term", ExamTable.serializer()))
            assertEquals(listOf(ExamViewModel.SavedExams(term, null, 1)), model.savedExams(owner).first())
            assertEquals(true, assertIs<ExamUiState.Success>(model.uiState.value).examSchedule.exams.single().imported)
            model.refresh()
            runCurrent()
            assertEquals(official, assertIs<ExamUiState.Success>(model.uiState.value).examSchedule)
            assertEquals(official, snapshots.read(owner, "exam:$term", ExamSchedule.serializer()))
        } finally {
            model.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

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
        val model = ExamViewModel(ExamRepository(service), session, snapshots, TimetableRepository(service, session, snapshots), preferences)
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
        val model = ExamViewModel(ExamRepository(service), session, snapshots, TimetableRepository(service, session, snapshots), preferences)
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
