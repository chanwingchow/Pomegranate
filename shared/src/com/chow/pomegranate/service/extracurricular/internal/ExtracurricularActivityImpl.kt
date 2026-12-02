package com.chow.pomegranate.service.extracurricular.internal

import com.chow.pomegranate.service.extracurricular.api.ExtracurricularActivity
import com.chow.pomegranate.session.SessionExpiredException
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.MutableStateFlow

/** 第二课堂需要在同一次登录中取得账号、会话 ID 和令牌。 */
internal class SecondClassroomSession(
    val userId: String = "",
    val id: String = "",
    val token: String = "",
) {
    fun requireActive(): SecondClassroomSession {
        if (token.isEmpty()) throw SessionExpiredException()
        return this
    }
}

internal class ExtracurricularActivityImpl(httpClient: HttpClient) : ExtracurricularActivity {
    private val session = MutableStateFlow(SecondClassroomSession())

    override val auth: ExtracurricularActivity.Auth = AuthImpl(httpClient, session)
    override val achievement: ExtracurricularActivity.Achievement = AchievementImpl(httpClient, session)
    override val activity: ExtracurricularActivity.Activity = ActivityImpl(httpClient, session)
}
