package com.chow.pomegranate.ui.screen.main.timetable

import androidx.lifecycle.viewModelScope
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.chow.pomegranate.data.local.AppDatabase
import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.repository.*
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.*
import com.chow.pomegranate.ui.component.CourseBadge
import com.chow.pomegranate.ui.screen.feature.CourseSelectionUiState
import com.chow.pomegranate.ui.screen.feature.CourseSelectionViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import kotlinx.datetime.*
import java.nio.file.Files
import kotlin.io.path.deleteIfExists
import kotlin.test.*
import kotlin.time.Clock

@OptIn(ExperimentalCoroutinesApi::class)
class TimetableViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun teardown() {
        Dispatchers.resetMain()
    }

    @Test
    fun aNewSessionStartsOnTodayInsteadOfThePreviouslyBrowsedWeek() = runTest(dispatcher) {
        withFixture { preferences, service, _, model ->
            preferences.set(PreferenceKeys.WEEK, "8")
            val owner = service.enrollment.getTimetable(Semester.now()).ownerKey()
            preferences.set("timetable_last_week:$owner", "9")
            val first = model()
            first.uiState.first { it is TimetableUiState.Success }
            advanceUntilIdle()
            val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
            assertEquals(8, first.week.value)
            assertEquals(today, first.focusedDate.value)
            first.setWeek(9)
            first.selectDate(today.plus(DatePeriod(days = 7)))
            val reopened = model()
            reopened.uiState.first { it is TimetableUiState.Success }
            advanceUntilIdle()
            assertEquals(8, reopened.week.value)
            assertEquals(today, reopened.focusedDate.value)
            assertEquals(today.dayOfWeek.ordinal, reopened.selectedDay.value)
            assertEquals(8, AcademicWeekRepository(preferences).get(today))
        }
    }

    @Test
    fun badgeVisibilityIsIndependentAndRestoredAlongsideOtherWeeks() = runTest(dispatcher) {
        withFixture { _, _, _, model ->
            val first = model()
            advanceUntilIdle()
            assertEquals(setOf(CourseBadge.Selection, CourseBadge.Audit), first.visibleBadges.value)
            first.setBadgeVisible(CourseBadge.Selection, false)
            first.setShowOtherWeeks(true)
            advanceUntilIdle()
            assertEquals(setOf(CourseBadge.Audit), first.visibleBadges.value)

            val reopened = model()
            advanceUntilIdle()
            assertEquals(setOf(CourseBadge.Audit), reopened.visibleBadges.value)
            assertTrue(reopened.showOtherWeeks.value)
            reopened.setBadgeVisible(CourseBadge.Audit, false)
            advanceUntilIdle()
            assertTrue(reopened.visibleBadges.value.isEmpty())
            reopened.setBadgeVisible(CourseBadge.Selection, true)
            advanceUntilIdle()
            val restored = model()
            advanceUntilIdle()
            assertEquals(setOf(CourseBadge.Selection), restored.visibleBadges.value)
            assertTrue(restored.showOtherWeeks.value)
        }
    }

    @Test
    fun chosenDayAndWeekViewsAreRestoredByNewSessions() = runTest(dispatcher) {
        withFixture { preferences, _, _, model ->
            val first = model()
            advanceUntilIdle()
            assertNull(first.dayView.value)

            first.setDayView(true)
            preferences.observe(PreferenceKeys.TIMETABLE_DAY_VIEW).first { it == "true" }
            val reopened = model()
            assertEquals(true, reopened.dayView.first { it != null })

            reopened.setDayView(false)
            preferences.observe(PreferenceKeys.TIMETABLE_DAY_VIEW).first { it == "false" }
            assertEquals(false, model().dayView.first { it != null })
        }
    }

    @Test
    fun timestampFollowsTheSavedTimetableAcrossRefreshAndReopen() = runTest(dispatcher) {
        withFixture { _, _, repository, model ->
            val screen = model()
            val semester = Semester.now()
            val account = LocalAccount(MockAcademicAffairs.USER_ID)
            screen.cachedAtMillis.first { it != null }
            screen.refresh()
            screen.isRefreshing.first { it }
            screen.isRefreshing.first { !it }
            val saved = assertNotNull(repository.cachedTimetable(account, semester))
            assertEquals(saved.syncedAtMillis, screen.cachedAtMillis.value)
            val reopened = model()
            assertEquals(saved.syncedAtMillis, reopened.cachedAtMillis.first { it != null })
            assertFalse(reopened.isUpdating.value)
            reopened.onOfflineTimetableDeleted(semester)
            advanceUntilIdle()
            assertNull(reopened.cachedAtMillis.value)
        }
    }

    @Test
    fun refreshKeepsTemporaryNavigationAndReturningToTodayResetsIt() = runTest(dispatcher) {
        withFixture { preferences, _, _, model ->
            preferences.set(PreferenceKeys.WEEK, "8")
            val viewModel = model()
            viewModel.uiState.first { it is TimetableUiState.Success }
            advanceUntilIdle()
            val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
            val nextWeek = today.plus(DatePeriod(days = 7))
            viewModel.setWeek(9)
            viewModel.selectDate(nextWeek)
            viewModel.refresh()
            advanceUntilIdle()
            assertEquals(9, viewModel.week.value)
            assertEquals(nextWeek, viewModel.focusedDate.value)
            viewModel.returnToToday()
            assertEquals(8, viewModel.week.value)
            assertEquals(today, viewModel.focusedDate.value)
            assertEquals(8, AcademicWeekRepository(preferences).get(today))
        }
    }

    @Test
    fun crossingIntoAnotherWeekUpdatesTheCalendarWithoutSavingTemporaryBrowsing() =
        runTest(dispatcher) {
            withFixture { preferences, _, _, model ->
                val today = LocalDate(2026, 11, 8)
                AcademicWeekRepository(preferences).set(8, today)
                val viewModel = model()
                viewModel.updateDate(today)
                viewModel.uiState.first { it is TimetableUiState.Success }
                advanceUntilIdle()
                viewModel.setWeek(12)
                val nextWeek = today.plus(DatePeriod(days = 7))
                viewModel.updateDate(nextWeek)
                advanceUntilIdle()
                assertEquals(9, viewModel.currentWeek.value)
                assertEquals(9, viewModel.week.value)
                assertEquals(nextWeek, viewModel.focusedDate.value)
                assertEquals(8, AcademicWeekRepository(preferences).get(today))
            }
        }

    @Test
    fun selectionGridIsViewableWithoutGeneratingUntilEnabled() = runTest(dispatcher) {
        withFixture { preferences, service, repository, model ->
            val timetable = model()
            val initial = timetable.uiState.first { it is TimetableUiState.Success } as TimetableUiState.Success
            val session = LoggedInTimetableSession()
            val selection = CourseSelectionRepository(service, session, memoryAcademicSnapshots())
            val workspace = CourseSelectionWorkspace(preferences, session, DemoModeRepository(preferences), selection)
            val screen = CourseSelectionViewModel(selection, session, repository, workspace)
            try {
                val owner = LocalAccount(MockAcademicAffairs.USER_ID)
                assertEquals(false, timetable.autoGenerateTimetable.first { it != null })
                screen.uiState.first { it is CourseSelectionUiState.Success && !it.isSearching }
                assertNull(assertIs<CourseSelectionUiState.Success>(screen.uiState.value).timetable)
                screen.loadTimetable()
                screen.uiState.first { it is CourseSelectionUiState.Success && it.timetable != null }
                advanceUntilIdle()
                assertTrue(repository.observeSelectionSemesters(owner).first().isEmpty())
                assertEquals(initial.timetable, repository.readSaved(owner, initial.timetable.semester))

                timetable.setAutoGenerateTimetable(true)
                timetable.autoGenerateTimetable.first { it == true }
                assertEquals(true, model().autoGenerateTimetable.first { it != null })
                advanceUntilIdle()
                assertTrue(repository.observeSelectionSemesters(owner).first().isEmpty())
                assertEquals(initial.timetable, assertIs<TimetableUiState.Success>(timetable.uiState.value).timetable)
                screen.refresh()
                val updated = timetable.uiState.first {
                    it is TimetableUiState.Success && it.timetable.courses.any { course -> course.isFromSelection }
                } as TimetableUiState.Success
                assertEquals(initial.timetable.courses, updated.timetable.courses.filterNot { it.isFromSelection })
                assertEquals(initial.timetable, repository.readSaved(owner, initial.timetable.semester))
                timetable.setAutoGenerateTimetable(false)
                timetable.uiState.first { it is TimetableUiState.Success && it.timetable == initial.timetable }
                val reopened = model().uiState.first { it is TimetableUiState.Success } as TimetableUiState.Success
                assertEquals(initial.timetable, reopened.timetable)
                timetable.setAutoGenerateTimetable(true)
                timetable.uiState.first { it is TimetableUiState.Success && it.timetable == updated.timetable }

                val selected = service.courseSystem.getSelectedCourses()
                for (course in selected) assertTrue(selection.drop(course.id).isSuccess)
                screen.refresh()
                timetable.uiState.first { it is TimetableUiState.Success && it.timetable == initial.timetable }
                assertTrue(repository.observeSelectionSemesters(owner).first().isEmpty())
                timetable.setAutoGenerateTimetable(false)
                timetable.autoGenerateTimetable.first { it == false }
                assertEquals(false, model().autoGenerateTimetable.first { it != null })
            } finally {
                screen.viewModelScope.cancel()
            }
        }
    }

    @Test
    fun anOpenPersonalTimetableShowsAndRemovesAnAuditedMeetingWithoutRefreshing() = runTest(dispatcher) {
        withFixture { _, service, repository, model ->
            val viewModel = model()
            val initial = viewModel.uiState.first { it is TimetableUiState.Success } as TimetableUiState.Success
            val account = LocalAccount(initial.timetable.userId)
            val semester = initial.timetable.semester
            val enrolled = initial.timetable.courses.first { it.dayOfWeek == DayOfWeek.TUESDAY }
            val schoolCourses = service.enrollment.getCourseTimetable(semester).courses
            val duplicate = schoolCourses.first { it.matchesEnrolledMeeting(enrolled) }
            assertFalse(repository.setCourseAudited(account, semester, duplicate, added = true))

            val freeCourse = schoolCourses.first { it.name == "中国书法鉴赏" }
            assertTrue(initial.timetable.courses.none { it.dayOfWeek == freeCourse.dayOfWeek && it.sections.any(freeCourse.sections::contains) })

            val course = schoolCourses.first {
                it.dayOfWeek == enrolled.dayOfWeek && it.sections == enrolled.sections && !it.matchesEnrolledMeeting(enrolled)
            }

            repository.setCourseAudited(account, semester, course, added = true)
            val withAudit = viewModel.uiState.first { state ->
                state is TimetableUiState.Success && state.timetable.courses.any { it.isAudited }
            } as TimetableUiState.Success
            assertEquals(initial.timetable.courses + course.copy(isAudited = true), withAudit.timetable.courses)

            repository.setCourseAudited(account, semester, course, added = false)
            val restored = viewModel.uiState.first { state ->
                state is TimetableUiState.Success && state.timetable == initial.timetable
            } as TimetableUiState.Success
            assertEquals(initial.week, restored.week)
        }
    }

    private suspend fun withFixture(
        block: suspend (AppPreferenceRepository, MockAcademicAffairs, TimetableRepository, () -> TimetableViewModel) -> Unit,
    ) {
        val file = Files.createTempFile("timetable-navigation-", ".db")
        val database =
            Room.databaseBuilder<AppDatabase>(file.toString()).setDriver(BundledSQLiteDriver())
                .setQueryCoroutineContext(dispatcher).build()
        val preferences = AppPreferenceRepository(database)
        val service = MockAcademicAffairs(0, 0)
        val session = LoggedInTimetableSession()
        val repository = TimetableRepository(service, session, AcademicSnapshotRepository(database.academicSnapshotDao()))
        val models = mutableListOf<TimetableViewModel>()
        try {
            block(preferences, service, repository) {
                TimetableViewModel(
                    repository,
                    preferences,
                    session,
                    TimetableCustomizationRepository(preferences),
                    AcademicWeekRepository(preferences)
                ).also(models::add)
            }
        } finally {
            models.forEach { it.viewModelScope.cancel() }
            dispatcher.scheduler.advanceUntilIdle()
            database.close()
            file.deleteIfExists()
        }
    }
}

private class LoggedInTimetableSession : SessionManager {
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
