package com.chow.pomegranate.data.local

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.chow.pomegranate.repository.AcademicSnapshotRepository
import com.chow.pomegranate.repository.TimetableRepository
import com.chow.pomegranate.repository.TimetableTestSession
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.io.path.deleteIfExists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AcademicSnapshotMigrationTest {
    @Test
    fun upgradesExistingDataAndKeepsSavedSemestersIsolatedAfterReopening() = runBlocking {
        val file = Files.createTempFile("academic-snapshots-", ".db")
        val driver = BundledSQLiteDriver()
        try {
            driver.open(file.toString()).use { db ->
                db.execSQL("CREATE TABLE app_preferences (`key` TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)")
                db.execSQL("CREATE TABLE otp_accounts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, issuer TEXT NOT NULL, accountName TEXT NOT NULL, secret TEXT NOT NULL, digits INTEGER NOT NULL, periodSeconds INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE users (userId TEXT NOT NULL PRIMARY KEY, secondClassroomPassword TEXT NOT NULL, cookies TEXT NOT NULL, isActive INTEGER NOT NULL, savedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE extracurricular_sessions (userId TEXT NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL, password TEXT NOT NULL)")
                db.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
                db.execSQL("INSERT INTO room_master_table VALUES (42, 'dfa70ad137fd05bce68c7054198a638f')")
                db.execSQL("INSERT INTO app_preferences VALUES ('existing-preference', 'kept')")
                db.execSQL("INSERT INTO users VALUES ('saved-user', '', '', 1, 1)")
                db.execSQL("PRAGMA user_version = 1")
            }
            suspend fun withDatabase(block: suspend (AppDatabase) -> Unit) {
                val db = Room.databaseBuilder<AppDatabase>(file.toString())
                    .setDriver(driver).setQueryCoroutineContext(Dispatchers.IO).build()
                try {
                    block(db)
                } finally {
                    db.close()
                }
            }

            val owner = LocalAccount("saved-user")
            val previous = Semester.now().previous()
            val timetable = MockAcademicAffairs(0, 0).enrollment.getTimetable(previous).copy(userId = owner.userId)
            val demo = owner.copy(isDemo = true)
            val session = TimetableTestSession().apply {
                userId.value = owner.userId
                state.value = SessionState.Inactive
            }
            withDatabase { db ->
                assertEquals("kept", db.preferenceDao().value("existing-preference"))
                assertEquals(owner.userId, db.userDao().activeUser()?.userId)
                val snapshots = AcademicSnapshotRepository(db.academicSnapshotDao())
                snapshots.save(owner, "personal_timetable:$previous", Timetable.serializer(), timetable)
                snapshots.save(demo, "personal_timetable:$previous", Timetable.serializer(), timetable)
            }
            withDatabase { db ->
                val repository = TimetableRepository(MockAcademicAffairs(0, 0), session, AcademicSnapshotRepository(db.academicSnapshotDao()))
                assertEquals(listOf(previous), repository.observeSavedSemesters(owner).first())
                assertEquals(timetable, repository.readSaved(owner, previous))
                assertNull(repository.readSaved(owner, previous.next()))
                assertNull(repository.readSaved(LocalAccount("another-user"), previous))
                repository.deleteSaved(owner, previous)
                assertEquals(emptyList(), repository.observeSavedSemesters(owner).first())
                assertEquals(timetable, repository.readSaved(demo, previous))
                db.userDao().removeAccount(owner.userId)
                assertNull(db.userDao().activeUser())
            }
        } finally {
            file.deleteIfExists()
        }
    }
}
