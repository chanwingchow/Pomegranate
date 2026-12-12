package com.chow.pomegranate.repository

import com.chow.pomegranate.Res
import com.chow.pomegranate.course_round_changed
import com.chow.pomegranate.course_round_unavailable
import com.chow.pomegranate.course_system_reopen
import com.chow.pomegranate.i18n.AcademicStateException
import com.chow.pomegranate.i18n.checkAcademicState
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.CourseDropLog
import com.chow.pomegranate.service.academic.affairs.model.CourseOperateResult
import com.chow.pomegranate.service.academic.affairs.model.CourseRoundUnavailable
import com.chow.pomegranate.service.academic.affairs.model.CourseSearchParam
import com.chow.pomegranate.service.academic.affairs.model.CourseSearchResponse
import com.chow.pomegranate.service.academic.affairs.model.CourseSelectCategory
import com.chow.pomegranate.service.academic.affairs.model.CourseSelectPriority
import com.chow.pomegranate.service.academic.affairs.model.CourseSystemEntrance
import com.chow.pomegranate.service.academic.affairs.model.CreditSummary
import com.chow.pomegranate.service.academic.affairs.model.Section
import com.chow.pomegranate.service.academic.affairs.model.SelectableCourse
import com.chow.pomegranate.service.academic.affairs.model.SelectedCourse
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.koin.core.annotation.Single
import kotlin.time.Clock

/** 选课系统仓库。 */
@Single
class CourseSelectionRepository(
    private val academicAffairs: AcademicAffairs,
    private val session: SessionManager,
    private val snapshots: AcademicSnapshotRepository,
) {
    private data class Entered(val account: LocalAccount, val revision: Long, val round: CourseSystemEntrance)

    private val entranceLock = Mutex()
    private val recoveryLock = Mutex()
    private val entered = MutableStateFlow<Entered?>(null)
    private val rounds = ListSerializer(CourseSystemEntrance.serializer())
    private val storageKey = "course_rounds"

    suspend fun getOverview(): CourseSelectionOverview = entranceLock.withLock {
        val owner = session.localAccount.first() ?: throw SessionExpiredException()
        val cached = snapshots.read(owner, storageKey, rounds).orEmpty()
        val candidate = cached.latestCourseSystemEntrance()
        val active = entered.value
        val round = if (active != null && active.account == owner && active.revision == session.academicRevision &&
            active.round == candidate
        ) active.round else enter(owner, candidate)
        entered.value = Entered(owner, session.academicRevision, round)
        try {
            val overview = readInRound {
                CourseSelectionOverview(round, getCreditSummary(), getSelectedCourses())
            }
            checkAcademicState(session.localAccount.first() == owner, Res.string.course_system_reopen)
            overview
        } catch (error: Exception) {
            entered.value = null
            throw error
        }
    }

    private suspend fun enter(owner: LocalAccount, cached: CourseSystemEntrance?): CourseSystemEntrance {
        val courses = academicAffairs.courseSystem
        val rejected = if (cached != null) {
            try {
                courses.enterCourseSystem(cached.id)
                return cached
            } catch (failure: CourseRoundUnavailable) {
                failure
            }
        } else null

        val available = courses.getEntrances()
        checkAcademicState(session.localAccount.first() == owner, Res.string.course_system_reopen)
        val now = schoolTime()
        val candidates = available.filter { it.endTime > now && it.id.isNotBlank() }
        val round = candidates.latestCourseSystemEntrance(now)
        // 提前公布的下一轮也要保存。未开放或旧 ID 被拒绝都不缓存为失败状态。
        val future = candidates.filter { it.startTime > now }
        if (future.isNotEmpty() || rejected != null) snapshots.save(owner, storageKey, rounds, future)
        if (rejected != null && (round == null || round.id == cached?.id)) throw rejected
        if (round == null) throw CourseRoundUnavailable(Res.string.course_round_unavailable)
        courses.enterCourseSystem(round.id)
        checkAcademicState(session.localAccount.first() == owner, Res.string.course_system_reopen)
        snapshots.save(owner, storageKey, rounds, future + round)
        return round
    }

    /** 登录过期后，新的教务会话也需要重新进入原轮次。只对查询恢复一次。 */
    private suspend fun <T> readInRound(block: suspend AcademicAffairs.CourseSystem.() -> T): T {
        val courses = academicAffairs.courseSystem
        val active = entered.value ?: return courses.block()
        checkAcademicState(
            session.localAccount.first() == active.account && active.round.endTime > schoolTime(),
            Res.string.course_round_changed,
        )
        if (active.revision == session.academicRevision) {
            try {
                return courses.block()
            } catch (expired: SessionExpiredException) {
                if (active.revision == session.academicRevision) throw expired
            }
        }
        recoveryLock.withLock {
            val current = entered.value ?: throw AcademicStateException(Res.string.course_round_changed)
            checkAcademicState(
                session.localAccount.first() == active.account && current.round == active.round &&
                    current.account == active.account && active.round.endTime > schoolTime(),
                Res.string.course_round_changed,
            )
            if (current.revision != session.academicRevision) {
                courses.enterCourseSystem(active.round.id)
                entered.value = current.copy(revision = session.academicRevision)
            }
        }
        return courses.block()
    }

    val operationNotice: StateFlow<Boolean?>
        field = MutableStateFlow<Boolean?>(null)

    fun notifyOperation(drop: Boolean) {
        operationNotice.value = drop
    }

    fun consumeOperationNotice() {
        operationNotice.value = null
    }

    suspend fun getDropLogs(): List<CourseDropLog> =
        readInRound { getCourseDropLogs() }

    internal suspend fun getTimetable(account: LocalAccount, entrance: CourseSystemEntrance) = entranceLock.withLock {
        val active = entered.value
        checkAcademicState(
            active?.account == account && active.round == entrance,
            Res.string.course_round_changed,
        )
        readInRound { getSelectedCourseTimetable() }
    }

    suspend fun search(query: String): List<SelectableCourse> = searchPage(query).items

    suspend fun searchPage(
        query: String, category: CourseSelectCategory = CourseSelectCategory.General,
        page: Int = 0, filterFull: Boolean = false, filterConflicts: Boolean = false,
        filters: CourseSearchFilters = CourseSearchFilters(
            filterFull = filterFull,
            filterConflicts = filterConflicts
        )
    ): CourseSearchResponse {
        val params = when (category) {
            CourseSelectCategory.Basic -> CourseSearchParam.Basic(pageIndex = page, pageSize = 20)
            CourseSelectCategory.Optional -> CourseSearchParam.Optional(
                pageIndex = page,
                pageSize = 20
            )

            CourseSelectCategory.General -> CourseSearchParam.General(
                campus = filters.campus,
                query = query.trim(),
                teacher = filters.teacher.trim(),
                dayOfWeek = filters.weekday?.let { DayOfWeek.entries.getOrNull(it - 1) },
                section = filters.section,
                filterFull = filters.filterFull,
                filterConflicts = filters.filterConflicts,
                pageIndex = page,
                pageSize = 20
            )

            CourseSelectCategory.Professional -> CourseSearchParam.Professional(
                query = query.trim(),
                teacher = filters.teacher.trim(),
                dayOfWeek = filters.weekday?.let { DayOfWeek.entries.getOrNull(it - 1) },
                section = filters.section,
                filterFull = filters.filterFull,
                filterConflicts = filters.filterConflicts,
                pageIndex = page,
                pageSize = 20
            )

            CourseSelectCategory.CrossGrade -> CourseSearchParam.CrossGrade(
                query = query.trim(),
                teacher = filters.teacher.trim(),
                dayOfWeek = filters.weekday?.let { DayOfWeek.entries.getOrNull(it - 1) },
                section = filters.section,
                filterFull = filters.filterFull,
                filterConflicts = filters.filterConflicts,
                pageIndex = page,
                pageSize = 20
            )

            CourseSelectCategory.Interprofessional -> CourseSearchParam.Interprofessional(
                query = query.trim(),
                teacher = filters.teacher.trim(),
                dayOfWeek = filters.weekday?.let { DayOfWeek.entries.getOrNull(it - 1) },
                section = filters.section,
                filterFull = filters.filterFull,
                filterConflicts = filters.filterConflicts,
                pageIndex = page,
                pageSize = 20
            )
        }
        return readInRound { searchCourses(params) }
    }

    suspend fun select(
        id: String,
        category: CourseSelectCategory = CourseSelectCategory.General,
        priority: CourseSelectPriority? = null
    ): CourseOperateResult =
        academicAffairs.courseSystem.selectCourse(id, category, priority)

    /** 退课。 */
    suspend fun drop(id: String): CourseOperateResult = academicAffairs.courseSystem.dropCourse(id)
}

/** 选课页概览数据。 */
data class CourseSelectionOverview(
    val entrance: CourseSystemEntrance,
    val credits: CreditSummary,
    val selectedCourses: List<SelectedCourse>,
)

private fun schoolTime() = Clock.System.now().toLocalDateTime(TimeZone.of("Asia/Shanghai"))

/** 同时开放时优先选择结束时间最晚的一轮。 */
internal fun List<CourseSystemEntrance>.latestCourseSystemEntrance(
    now: LocalDateTime = schoolTime(),
): CourseSystemEntrance? = filter { it.startTime <= now && now < it.endTime }.maxByOrNull(CourseSystemEntrance::endTime)

/** 筛选草稿在弹层内编辑，应用后才交给页面 ViewModel 发起请求。 */
@Serializable
data class CourseSearchFilters(
    val teacher: String = "",
    val weekday: Int? = null,
    val section: Section? = null,
    val campus: Campus? = null,
    val filterFull: Boolean = false,
    val filterConflicts: Boolean = false,
) {
    fun forCategory(category: CourseSelectCategory): CourseSearchFilters = when (category) {
        CourseSelectCategory.Basic, CourseSelectCategory.Optional -> CourseSearchFilters()
        CourseSelectCategory.General -> copy(teacher = teacher.trim())
        else -> copy(teacher = teacher.trim(), campus = null)
    }
}
