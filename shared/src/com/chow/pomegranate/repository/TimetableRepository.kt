package com.chow.pomegranate.repository

import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.Single

/** 课表数据仓库。 */
@Single
class TimetableRepository(
    private val academicAffairs: AcademicAffairs,
    private val session: SessionManager,
    private val snapshots: AcademicSnapshotRepository,
) {
    private val storagePrefix = "personal_timetable:"
    private val mutex = Mutex()
    private val synced = mutableMapOf<Pair<LocalAccount, Semester>, Timetable>()
    val current: StateFlow<Timetable?>
        field = MutableStateFlow<Timetable?>(null)

    /**
     * 读取本地课表，不等待教务会话或正在进行的网络请求。
     */
    suspend fun readSaved(account: LocalAccount, semester: Semester): Timetable? =
        snapshots.read(account, "$storagePrefix$semester", Timetable.serializer())

    internal fun observeSavedSemesters(account: LocalAccount) = snapshots.observeSemesters(account, storagePrefix)

    internal suspend fun deleteSaved(account: LocalAccount, semester: Semester) = mutex.withLock {
        check(session.localAccount.first() == account) { "账号已切换，请重试。" }
        snapshots.delete(account, "$storagePrefix$semester")
        val removed = synced.remove(account to semester)
        if (removed != null && current.value === removed) current.value = null
    }

    /** 同步 [semester] 的课表；同一进程内复用已同步的数据，除非明确刷新。 */
    suspend fun getTimetable(
        semester: Semester = Semester.now(),
        refresh: Boolean = false,
        account: LocalAccount? = null,
    ): Timetable = mutex.withLock {
        val owner = account ?: checkNotNull(session.localAccount.first()) { "请先登录。" }
        requireActive(owner)
        val key = owner to semester
        val result = synced[key]?.takeUnless { refresh } ?: run {
            val timetable = academicAffairs.enrollment.getTimetable(semester)
            check(timetable.semester == semester && (owner.isDemo || timetable.userId == owner.userId)) {
                "课表与当前账号或学期不一致。"
            }
            requireActive(owner)
            snapshots.save(owner, "$storagePrefix$semester", Timetable.serializer(), timetable)
            synced[key] = timetable
            timetable
        }
        current.value = result
        result
    }

    private suspend fun requireActive(account: LocalAccount) {
        check(session.localAccount.first() == account && session.userId.value == account.userId &&
            session.state.value == SessionState.Active) { "请登录当前账号后重试。" }
    }
}
