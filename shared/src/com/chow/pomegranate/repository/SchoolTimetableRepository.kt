package com.chow.pomegranate.repository

import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.CourseTimetable
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.SessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Single
import kotlin.time.Clock

@Serializable
data class SavedSchoolTimetable(val timetable: CourseTimetable, val savedAt: Long, val imported: Boolean = false)

interface SchoolTimetableStorage {
    suspend fun read(owner: String): Map<String, SavedSchoolTimetable>
    suspend fun write(owner: String, values: Map<String, SavedSchoolTimetable>)
}

@Single(binds = [SchoolTimetableStorage::class])
class PreferenceSchoolTimetableStorage(private val preferences: AppPreferenceRepository) :
    SchoolTimetableStorage {
    private val json = Json { ignoreUnknownKeys = true }
    override suspend fun read(owner: String): Map<String, SavedSchoolTimetable> {
        val saved = preferences.get("school_timetables:$owner") ?: return emptyMap()
        return withContext(Dispatchers.Default) {
            runCatching {
                json.decodeFromString<Map<String, SavedSchoolTimetable>>(
                    saved
                )
            }.getOrDefault(emptyMap())
        }
    }

    override suspend fun write(owner: String, values: Map<String, SavedSchoolTimetable>) {
        val text = withContext(Dispatchers.Default) { json.encodeToString(values) }
        preferences.set("school_timetables:$owner", text)
    }
}

/** 游客、正式账号与演示账号分别保存原始课表。导入的学期仅在手动刷新时同步。 */
@Single
class SchoolTimetableRepository(
    private val academic: AcademicAffairs, private val storage: SchoolTimetableStorage,
    private val session: SessionManager,
) {
    private val requests = Mutex()
    private val mutex = Mutex()
    private val fresh = mutableMapOf<Pair<String, Semester>, SavedSchoolTimetable>()
    private val saved = MutableStateFlow<Map<String, List<SavedSchoolTimetable>>>(emptyMap())
    val savedByOwner: StateFlow<Map<String, List<SavedSchoolTimetable>>> = saved
    internal val owners = session.localAccount.map { it.storageKey() }.distinctUntilChanged()

    private fun LocalAccount?.storageKey() = if (this == null) "guest"
        else Json.encodeToString(listOf(userId, if (isDemo) "demo" else "academic"))

    suspend fun owner(): String = owners.first()

    private fun publish(owner: String, values: Map<String, SavedSchoolTimetable>) {
        saved.update { it + (owner to values.values.sortedByDescending { entry -> entry.timetable.semester }) }
    }

    suspend fun readSaved(): List<SavedSchoolTimetable> = mutex.withLock {
        val owner = owner()
        val values = storage.read(owner)
        publish(owner, values)
        values.values.sortedByDescending { it.timetable.semester }
    }

    internal suspend fun readSaved(account: LocalAccount, semester: Semester): CourseTimetable? =
        readSavedEntry(account, semester)?.timetable

    internal suspend fun readSavedEntry(account: LocalAccount?, semester: Semester): SavedSchoolTimetable? =
        storage.read(account.storageKey())[semester.toString()]

    suspend fun get(semester: Semester, refresh: Boolean = false): CourseTimetable {
        val account = session.localAccount.first()
            ?: return readSavedEntry(null, semester)?.timetable ?: throw SessionExpiredException()
        return getForAccount(semester, refresh, account)
    }

    internal suspend fun getForAccount(
        semester: Semester,
        refresh: Boolean,
        account: LocalAccount,
        fallbackToSaved: Boolean = true,
    ): CourseTimetable =
        requests.withLock {
            if (session.localAccount.first() != account) throw SessionExpiredException()
            val owner = account.storageKey()
            val key = owner to semester
            if (!refresh) fresh[key]?.let { return@withLock it.timetable }
            val savedValues = mutex.withLock { storage.read(owner).also { publish(owner, it) } }
            if (!refresh) savedValues[semester.toString()]?.takeIf { it.imported }?.let {
                fresh[key] = it
                return@withLock it.timetable
            }
            val data = try {
                if (!session.canSync(account)) throw SessionExpiredException()
                academic.enrollment.getCourseTimetable(semester)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                return@withLock savedValues[semester.toString()]?.timetable?.takeIf { fallbackToSaved } ?: throw error
            }
            check(session.canSync(account)) { "账号已切换，请重试。" }
            mutex.withLock { save(owner, savedValues, data, imported = false) }
            data
        }

    internal suspend fun importTimetable(owner: String, timetable: CourseTimetable) = requests.withLock {
        mutex.withLock {
            val values = storage.read(owner)
            check(owner == owner())
            save(owner, values, timetable, imported = true)
        }
    }

    private suspend fun save(
        owner: String,
        values: Map<String, SavedSchoolTimetable>,
        timetable: CourseTimetable,
        imported: Boolean,
    ) {
        val entry = SavedSchoolTimetable(timetable, Clock.System.now().toEpochMilliseconds(), imported)
        val updated = values + (timetable.semester.toString() to entry)
        storage.write(owner, updated)
        fresh[owner to timetable.semester] = entry
        publish(owner, updated)
    }

    suspend fun delete(owner: String, semester: Semester) = requests.withLock {
        mutex.withLock {
            check(owner == owner()) { "账号已切换，请重新打开本地数据。" }
            val values = storage.read(owner) - semester.toString()
            storage.write(owner, values)
            fresh.remove(owner to semester)
            publish(owner, values)
        }
    }

    suspend fun semesters(selected: Semester): List<Semester> {
        val stored = readSaved().map { it.timetable.semester }
        val account = session.localAccount.first()
        val remote = if (account != null && session.awaitSync(account)) {
            academic.enrollment.getCourseTimetableSemesters()
        } else emptyList()
        return (remote + stored + selected + Semester.now()).distinct().sortedDescending()
    }
}
