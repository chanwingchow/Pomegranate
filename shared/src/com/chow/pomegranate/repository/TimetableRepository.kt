package com.chow.pomegranate.repository

import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_account_changed
import com.chow.pomegranate.i18n.AcademicStateException
import com.chow.pomegranate.i18n.checkAcademicState
import com.chow.pomegranate.login_required
import com.chow.pomegranate.selection_timetable_account_mismatch
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.SelectedCourseTimetable
import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.academic.affairs.model.parseWeekRanges
import com.chow.pomegranate.service.academic.affairs.model.sameTeachingWeeks
import com.chow.pomegranate.service.academic.affairs.model.toTimetable
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import com.chow.pomegranate.timetable_account_mismatch
import com.chow.pomegranate.timetable_account_required
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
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
    private val selectionPrefix = "selection_courses:"
    private val autoGenerateKey = "auto_generate_selection_timetable"
    private val courseSerializer = ListSerializer(TimetableCourse.serializer())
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

    internal fun observeSaved(account: LocalAccount, semester: Semester) =
        snapshots.observe(account, "$storagePrefix$semester", Timetable.serializer())

    internal suspend fun cachedTimetable(account: LocalAccount, semester: Semester): SavedAcademicData<Timetable>? =
        snapshots.readSnapshot(account, "$storagePrefix$semester", Timetable.serializer())
            ?.takeIf { session.localAccount.first() == account }
            ?.also { current.value = it.value }

    internal fun observeSavedSemesters(account: LocalAccount) = snapshots.observeSemesters(account, storagePrefix)

    internal fun observeAuditedSemesters(account: LocalAccount) = snapshots.observeSemesters(account, auditPrefix)

    internal fun observeSelectionSemesters(account: LocalAccount) =
        visibleSelection(account, snapshots.observeSemesters(account, selectionPrefix))

    internal fun observeSelectionCourses(account: LocalAccount, semester: Semester) =
        visibleSelection(
            account,
            snapshots.observe(account, "$selectionPrefix$semester", courseSerializer).map { it.orEmpty() },
        )

    /** 关闭后不读取选课缓存，重新开启时恢复尚未正式排课的课次。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> visibleSelection(account: LocalAccount, cached: Flow<List<T>>) =
        observeAutoGeneration(account).flatMapLatest { enabled ->
            if (enabled) cached else flowOf(emptyList())
        }

    internal fun observeAutoGeneration(account: LocalAccount) =
        snapshots.observe(account, autoGenerateKey, Boolean.serializer()).map { it == true }

    internal suspend fun isAutoGenerationEnabled(account: LocalAccount) =
        snapshots.read(account, autoGenerateKey, Boolean.serializer()) == true

    internal suspend fun setAutoGeneration(account: LocalAccount, enabled: Boolean) = mutex.withLock {
        if (session.localAccount.first() != account) return@withLock
        snapshots.save(account, autoGenerateKey, Boolean.serializer(), enabled)
    }

    /** 学期取自选课批次。每次用整张选课表替换上一次的结果，退课不会留下旧课次。 */
    internal suspend fun saveSelection(
        account: LocalAccount,
        overview: CourseSelectionOverview,
        grid: SelectedCourseTimetable,
    ) = mutex.withLock {
        requireActive(account)
        checkAcademicState(
            account.isDemo || overview.entrance.userId == account.userId,
            Res.string.selection_timetable_account_mismatch,
        )
        // 手动查看网格或请求期间关闭自动生成，都不能改动已保存的课次。
        if (!isAutoGenerationEnabled(account)) return@withLock
        val timetable = grid.toTimetable(overview.entrance, overview.selectedCourses)
        // 仅在已选列表与有效的七列课表都为空时，才视为已退掉全部课程。
        if (timetable.courses.isEmpty() && (overview.selectedCourses.isNotEmpty() || grid.rows.isEmpty() ||
                grid.rows.any { it.days.size != 7 || it.days.any(String::isNotBlank) })
        ) return@withLock
        val official = readSaved(account, timetable.semester)
        val pending = timetable.courses.filterNot { it.coveredBy(official) }
        storeSelection(account, timetable.semester, pending)
    }

    private suspend fun storeSelection(account: LocalAccount, semester: Semester, pending: List<TimetableCourse>) {
        val key = "$selectionPrefix$semester"
        if (pending.isEmpty()) snapshots.delete(account, key)
        else snapshots.save(account, key, courseSerializer, pending)
    }

    internal fun observeAuditedCourses(account: LocalAccount, semester: Semester) =
        snapshots.observe(account, "$auditPrefix$semester", courseSerializer).map { it.orEmpty() }

    internal fun observeEnrolledCourses(account: LocalAccount, semester: Semester) = combine(
        observeSaved(account, semester),
        observeSelectionCourses(account, semester),
    ) { official, selected -> official.withSelectionCourses(account, semester, selected)?.courses.orEmpty() }

    /** 已正式排课或由选课生成的同一课次不能重复添加为蹭课。 */
    internal suspend fun setCourseAudited(
        account: LocalAccount, semester: Semester, course: TimetableCourse, added: Boolean,
    ): Boolean = setCoursesAudited(account, semester, listOf(course), added)

    internal suspend fun setCoursesAudited(
        account: LocalAccount, semester: Semester, courses: List<TimetableCourse>, added: Boolean,
    ): Boolean = auditMutex.withLock {
        checkAcademicState(session.localAccount.first() == account, Res.string.academic_account_changed)
        val enrolled = if (added) observeEnrolledCourses(account, semester).first() else emptyList()
        val entries = courses.asSequence()
            .filterNot { course -> enrolled.any(course::matchesEnrolledMeeting) }
            .map { it.copy(isAudited = true, isFromSelection = false) }
            .toSet()
        if (entries.isEmpty()) return@withLock false

        val key = "$auditPrefix$semester"
        val saved = observeAuditedCourses(account, semester).first()
        val updated = if (added) (saved + entries).distinct() else saved - entries
        if (updated != saved) {
            if (updated.isEmpty()) snapshots.delete(account, key)
            else snapshots.save(account, key, courseSerializer, updated)
        }
        true
    }

    internal suspend fun deleteSaved(account: LocalAccount, semester: Semester) = mutex.withLock {
        checkAcademicState(session.localAccount.first() == account, Res.string.academic_account_changed)
        snapshots.delete(account, "$storagePrefix$semester")
        snapshots.delete(account, "$selectionPrefix$semester")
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
            val selected = snapshots.read(owner, "$selectionPrefix$semester", courseSerializer).orEmpty()
            val pending = selected.filterNot { it.coveredBy(timetable) }
            if (pending.size != selected.size) storeSelection(owner, semester, pending)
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

/** 同一课次以正式排课为准。教室、老师可在发布时调整，互不相交的单双周仍分别保留。 */
private fun TimetableCourse.coveredBy(official: Timetable?): Boolean {
    val weeks = parseWeekRanges(weeksString)
    val covered = official?.courses.orEmpty().filter { course ->
        if (course.name.trim() != name.trim() || course.dayOfWeek != dayOfWeek) return@filter false
        val published = parseWeekRanges(course.weeksString)
        weeks.isEmpty() || published.isEmpty() || (1..MAX_ACADEMIC_WEEK).any { week ->
            weeks.any { week in it } && published.any { week in it }
        }
    }
    return sections.all { section -> covered.any { section in it.sections } }
}

internal fun Timetable?.withSelectionCourses(
    account: LocalAccount, semester: Semester, selected: List<TimetableCourse>,
): Timetable? {
    val pending = selected.filterNot { it.coveredBy(this) }
    if (pending.isEmpty()) return this
    val timetable = this ?: Timetable(account.userId, semester, emptyList(), null)
    return timetable.copy(courses = timetable.courses + pending)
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
