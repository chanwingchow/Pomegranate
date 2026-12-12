package com.chow.pomegranate.repository

import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_account_changed
import com.chow.pomegranate.i18n.AcademicStateException
import com.chow.pomegranate.i18n.checkAcademicState
import com.chow.pomegranate.login_required
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.academic.affairs.model.sameTeachingWeeks
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import com.chow.pomegranate.timetable_account_mismatch
import com.chow.pomegranate.timetable_account_required
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import org.koin.core.annotation.Single

/** 课表数据仓库。 */
@Single
class TimetableRepository(
    private val academicAffairs: AcademicAffairs,
    private val session: SessionManager,
    private val snapshots: AcademicSnapshotRepository,
) {
    private val storagePrefix = "personal_timetable:"
    private val auditPrefix = "audited_courses:"
    private val auditSerializer = ListSerializer(TimetableCourse.serializer())
    private val mutex = Mutex()
    private val auditMutex = Mutex()
    private val synced = mutableMapOf<Pair<LocalAccount, Semester>, Timetable>()
    val current: StateFlow<Timetable?>
        field = MutableStateFlow<Timetable?>(null)

    /**
     * 读取本地课表，不等待教务会话或正在进行的网络请求。
     */
    suspend fun readSaved(account: LocalAccount, semester: Semester): Timetable? =
        snapshots.read(account, "$storagePrefix$semester", Timetable.serializer())

    internal suspend fun cachedTimetable(account: LocalAccount, semester: Semester): SavedAcademicData<Timetable>? =
        snapshots.readSnapshot(account, "$storagePrefix$semester", Timetable.serializer())
            ?.takeIf { session.localAccount.first() == account }
            ?.also { current.value = it.value }

    internal fun observeSavedSemesters(account: LocalAccount) = snapshots.observeSemesters(account, storagePrefix)

    internal fun observeAuditedSemesters(account: LocalAccount) = snapshots.observeSemesters(account, auditPrefix)

    internal fun observeAuditedCourses(account: LocalAccount, semester: Semester) =
        snapshots.observe(account, "$auditPrefix$semester", auditSerializer).map { it.orEmpty() }

    internal fun observeEnrolledCourses(account: LocalAccount, semester: Semester) =
        snapshots.observe(account, "$storagePrefix$semester", Timetable.serializer()).map { it?.courses.orEmpty() }

    /** 仅当添加的课次已在正式课表中时返回 false。 */
    internal suspend fun setCourseAudited(
        account: LocalAccount, semester: Semester, course: TimetableCourse, added: Boolean,
    ): Boolean = auditMutex.withLock {
        checkAcademicState(session.localAccount.first() == account, Res.string.academic_account_changed)
        if (added && readSaved(account, semester)?.courses?.any(course::matchesEnrolledMeeting) == true) {
            return@withLock false
        }
        val key = "$auditPrefix$semester"
        val entry = course.copy(isAudited = true)
        val saved = snapshots.observe(account, key, auditSerializer).first().orEmpty()
        val updated = if (added) (saved + entry).distinct() else saved - entry
        if (updated != saved) {
            if (updated.isEmpty()) snapshots.delete(account, key)
            else snapshots.save(account, key, auditSerializer, updated)
        }
        true
    }

    internal suspend fun deleteSaved(account: LocalAccount, semester: Semester) = mutex.withLock {
        checkAcademicState(session.localAccount.first() == account, Res.string.academic_account_changed)
        snapshots.delete(account, "$storagePrefix$semester")
        synced.remove(account to semester)
        val visible = current.value
        if (visible?.semester == semester && (account.isDemo || visible.userId == account.userId)) current.value = null
    }

    /** 按账号、学期和本地日期复用已同步的课表。 */
    suspend fun getTimetable(
        semester: Semester = Semester.now(),
        refresh: Boolean = false,
        account: LocalAccount? = null,
    ): Timetable = mutex.withLock {
        val owner = account ?: session.localAccount.first() ?: throw AcademicStateException(Res.string.login_required)
        checkAcademicState(session.localAccount.first() == owner, Res.string.academic_account_changed)
        val key = owner to semester
        val saved = if (refresh) null else snapshots.readSnapshot(owner, "$storagePrefix$semester", Timetable.serializer())
        val result = if (saved != null && semester.syncPolicy(SyncPolicy.Daily).reuse(saved.syncedAtMillis)) {
            synced[key]?.takeIf { it == saved.value } ?: saved.value
        } else {
            requireActive(owner)
            val timetable = academicAffairs.enrollment.getTimetable(semester)
            checkAcademicState(
                timetable.semester == semester && (owner.isDemo || timetable.userId == owner.userId),
                Res.string.timetable_account_mismatch,
            )
            requireActive(owner)
            snapshots.save(owner, "$storagePrefix$semester", Timetable.serializer(), timetable)
            synced[key] = timetable
            timetable
        }
        current.value = result
        result
    }

    private suspend fun requireActive(account: LocalAccount) {
        checkAcademicState(
            session.localAccount.first() == account && session.userId.value == account.userId &&
                session.state.value == SessionState.Active,
            Res.string.timetable_account_required,
        )
    }
}

internal fun Timetable?.withAuditedCourses(
    account: LocalAccount, semester: Semester, audited: List<TimetableCourse>,
): Timetable? {
    if (audited.isEmpty()) return this
    val timetable = this ?: Timetable(account.userId, semester, emptyList(), null)
    return timetable.copy(
        courses = timetable.courses + audited.filterNot { audit -> timetable.courses.any(audit::matchesEnrolledMeeting) },
    )
}

/** 全校课表可将连堂课拆分。正式课完整覆盖当前课次才去重，班级明确不同时保留。 */
internal fun TimetableCourse.matchesEnrolledMeeting(enrolled: TimetableCourse): Boolean =
    name == enrolled.name && dayOfWeek == enrolled.dayOfWeek &&
        teacher == enrolled.teacher && classroom == enrolled.classroom &&
        (clazz.isNullOrBlank() || enrolled.clazz.isNullOrBlank() || clazz.trim() == enrolled.clazz.trim()) &&
        (sections == enrolled.sections || sections.isNotEmpty() && enrolled.sections.containsAll(sections)) &&
        sameTeachingWeeks(weeksString, enrolled.weeksString)
