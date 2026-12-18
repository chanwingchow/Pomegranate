package com.chow.pomegranate.repository

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.chow.pomegranate.data.local.AppDatabase
import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.session.Account
import com.chow.pomegranate.session.LoginRequest
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SignInResult
import com.chow.pomegranate.session.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import java.nio.file.Files
import kotlin.io.path.deleteIfExists
import kotlin.test.*

class AcademicWeekRepositoryTest {
    @Test
    fun offlineRestartRecalculatesTheWeekFromTheCachedSunday() = runBlocking {
        withWeekDatabase { preferences ->
            val session = CalendarWeekSession()
            val snapshots = memoryAcademicSnapshots()
            fun reopen() = AcademicWeekRepository(
                preferences, CampusCalendarRepository(MockAcademicAffairs(0, 0), session, snapshots)
            )
            val date = LocalDate(2026, 12, 18)
            val dates = MutableStateFlow(date)
            assertEquals(15, reopen().observeSelection(dates).first { it.week != null }.week)
            session.state.value = SessionState.Inactive
            val offline = reopen()
            assertEquals(AcademicWeekSelection(15), offline.observeSelection(dates).first())
            offline.set(16, date)
            assertEquals(AcademicWeekSelection(16, true), reopen().observeSelection(dates).first())
            offline.reset(date)
            assertEquals(AcademicWeekSelection(15), reopen().observeSelection(dates).first())
        }
    }

    @Test
    fun persistsTheMondayAnchorAndResetsItOnlyWhenTheUserRecalibrates() = runBlocking {
        withWeekDatabase { preferences ->
            val repository = AcademicWeekRepository(preferences)
            repository.set(8, LocalDate(2026, 11, 15))
            val reopened = AcademicWeekRepository(preferences)
            assertEquals(8, reopened.get(LocalDate(2026, 11, 15)))
            assertEquals(9, reopened.get(LocalDate(2026, 11, 16)))
            assertEquals(11, reopened.get(LocalDate(2026, 12, 6)))
            assertNull(preferences.get(PreferenceKeys.WEEK))
            assertEquals(9, reopened.observe(MutableStateFlow(LocalDate(2026, 11, 16))).first())
            reopened.set(3, LocalDate(2026, 11, 18))
            assertEquals(3, reopened.get(LocalDate(2026, 11, 22)))
            assertEquals(4, reopened.get(LocalDate(2026, 11, 23)))
        }
    }

    @Test
    fun legacyNumericWeekMigratesOnceWithoutChangingItsCurrentMeaning() = runBlocking {
        withWeekDatabase { preferences ->
            preferences.set(PreferenceKeys.WEEK, "6")
            val repository = AcademicWeekRepository(preferences)
            assertEquals(6, repository.get(LocalDate(2026, 11, 15)))
            assertEquals(7, AcademicWeekRepository(preferences).get(LocalDate(2026, 11, 16)))
        }
    }

    @Test
    fun automaticallyCalculatesEachSemesterAndOnlyAppliesItsOwnManualOverride() = runBlocking {
        withWeekDatabase { preferences ->
            val session = CalendarWeekSession()
            val calendars = CampusCalendarRepository(MockAcademicAffairs(0, 0), session, memoryAcademicSnapshots())
            val repository = AcademicWeekRepository(preferences, calendars)
            val first = LocalDate(2026, 9, 7)
            val later = LocalDate(2026, 9, 21)
            val nextTerm = LocalDate(2027, 3, 2)
            // Older automatic initialization wrote this anchor without a numeric override.
            preferences.set(PreferenceKeys.WEEK_ANCHOR, """{"week":0,"monday":"2026-08-31"}""")

            assertEquals(
                AcademicWeekSelection(0),
                repository.observeSelection(MutableStateFlow(LocalDate(2026, 9, 6))).first { it.week != null }
            )
            assertEquals(
                AcademicWeekSelection(1),
                repository.observeSelection(MutableStateFlow(first)).first()
            )
            assertEquals(3, repository.get(later))
            assertEquals(15, repository.get(LocalDate(2026, 12, 18)))
            assertEquals(15, repository.get(LocalDate(2026, 12, 20)))
            assertEquals(16, repository.get(LocalDate(2026, 12, 21)))
            assertEquals(
                AcademicWeekSelection(1),
                repository.observeSelection(MutableStateFlow(LocalDate(2027, 2, 23))).first { it.week != null }
            )

            repository.set(8, first)
            assertEquals(
                AcademicWeekSelection(10, true),
                repository.observeSelection(MutableStateFlow(later)).first()
            )
            assertEquals(
                AcademicWeekSelection(2),
                repository.observeSelection(MutableStateFlow(nextTerm)).first { it.week != null }
            )

            repository.set(5, nextTerm)
            assertEquals(5, repository.get(nextTerm))
            assertEquals(10, repository.get(later))
            repository.reset(nextTerm)
            assertEquals(2, repository.get(nextTerm))
            assertEquals(10, repository.get(later))
            session.state.value = SessionState.Inactive
            assertEquals(2, repository.observeSelection(MutableStateFlow(nextTerm)).first().week)
        }
    }

    @Test
    fun anOpenScreenReceivesTheNewWeekAndManualRecalibration() = runBlocking {
        withWeekDatabase { preferences ->
            val repository = AcademicWeekRepository(preferences)
            repository.set(8, LocalDate(2026, 11, 15))
            val dates = MutableStateFlow(LocalDate(2026, 11, 15))
            val updates = Channel<Int>(Channel.UNLIMITED)
            val job = launch { repository.observe(dates).collect { updates.send(it) } }
            try {
                withTimeout(5_000) {
                    assertEquals(8, updates.receive())
                    dates.value = LocalDate(2026, 11, 16)
                    assertEquals(9, updates.receive())
                    repository.set(3, dates.value)
                    assertEquals(3, updates.receive())
                }
            } finally {
                job.cancelAndJoin(); updates.close()
            }
        }
    }
}

private suspend fun withWeekDatabase(block: suspend (AppPreferenceRepository) -> Unit) {
    val file = Files.createTempFile("academic-week-", ".db")
    val db = Room.databaseBuilder<AppDatabase>(file.toString()).setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO).build()
    try {
        block(AppPreferenceRepository(db))
    } finally {
        db.close(); file.deleteIfExists()
    }
}

private class CalendarWeekSession : SessionManager {
    override val userId = MutableStateFlow<String?>("calendar-test")
    override val state = MutableStateFlow<SessionState>(SessionState.Active)
    override val accounts = MutableStateFlow(emptyList<Account>())
    override suspend fun getCaptcha(): ByteArray = error("Unused in this test")
    override suspend fun login(
        userId: String,
        password: String,
        secondClassroomPassword: String,
        captcha: String
    ) = Unit

    override suspend fun signIn(request: LoginRequest) = SignInResult.Complete
    override suspend fun autoLogin() = Unit
    override suspend fun switchAccount(userId: String) = Unit
    override suspend fun deleteAccount(userId: String) = Unit
    override suspend fun refresh() = Unit
    override suspend fun logout() = Unit
    override suspend fun awaitLogin() = false
}
