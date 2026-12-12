package com.chow.pomegranate.service.extracurricular.internal

import com.chow.pomegranate.repository.DemoModeRepository
import com.chow.pomegranate.session.SessionManagerImpl
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.service.extracurricular.api.ExtracurricularActivity
import com.chow.pomegranate.service.extracurricular.model.EventState

/** 每次请求选择服务，仓库缓存模块引用后切换模式也仍然生效。 */
class SwitchingExtracurricularActivity(
    private val real: ExtracurricularActivity,
    private val demo: ExtracurricularActivity,
    private val mode: DemoModeRepository,
    private val session: Lazy<SessionManagerImpl>? = null,
) : ExtracurricularActivity {
    private suspend fun backend() = if (mode.isEnabled()) demo else real

    override val auth = object : ExtracurricularActivity.Auth {
        override suspend fun login(userId: String, password: String) =
            backend().auth.login(userId, password)

        override fun restore(userId: String, sessionId: String) {
            (if (mode.enabled.value == true) demo else real).auth.restore(userId, sessionId)
        }
    }
    private suspend fun <T> query(fetch: suspend ExtracurricularActivity.() -> T): T {
        if (mode.isEnabled()) return demo.fetch()
        val manager = session?.value ?: return real.fetch()
        if (manager.awaitSecondClassroomLogin() == null) throw SessionExpiredException()
        val owner = manager.userId.value ?: throw SessionExpiredException()
        val revision = manager.secondClassroomRevision
        return try {
            real.fetch()
        } catch (expired: SessionExpiredException) {
            if (mode.isEnabled()) throw expired
            manager.refreshSecondClassroom(owner, revision)
            if (manager.userId.value != owner || mode.isEnabled()) throw expired
            real.fetch()
        }
    }

    override val achievement = object : ExtracurricularActivity.Achievement {
        override suspend fun getTranscript() = query { achievement.getTranscript() }
        override suspend fun getTranscriptLogs() = query { achievement.getTranscriptLogs() }
    }
    override val activity = object : ExtracurricularActivity.Activity {
        override suspend fun getEvents(page: Int) = query { activity.getEvents(page) }
        override suspend fun getMyEvents(state: EventState, page: Int) = query { activity.getMyEvents(state, page) }
        override suspend fun getEvent(id: Int) = query { activity.getEvent(id) }
    }
}
