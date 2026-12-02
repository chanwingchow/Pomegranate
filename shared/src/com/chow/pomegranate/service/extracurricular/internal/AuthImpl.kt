package com.chow.pomegranate.service.extracurricular.internal

import com.chow.pomegranate.Res
import com.chow.pomegranate.second_classroom_login_missing_session
import com.chow.pomegranate.second_classroom_login_missing_token
import com.chow.pomegranate.service.extracurricular.api.ExtracurricularActivity
import com.chow.pomegranate.service.extracurricular.model.response.SecondClassroomResponseException
import com.chow.pomegranate.service.extracurricular.model.response.secondClassroomData
import com.chow.pomegranate.service.extracurricular.model.response.secondClassroomJson
import com.chow.pomegranate.session.SessionExpiredException
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.http.parameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable

internal class AuthImpl(
    private val httpClient: HttpClient,
    private val session: MutableStateFlow<SecondClassroomSession>,
) : ExtracurricularActivity.Auth {
    override suspend fun login(userId: String, password: String): String {
        val previous = session.value
        val response = httpClient.submitForm(
            "/apps/common/login",
            parameters {
                append(
                    "para",
                    secondClassroomJson.encodeToString(
                        mapOf("account" to userId, "password" to password, "school" to "10018")
                    ),
                )
            },
        )
        val data = response.secondClassroomData<LoginData>(Res.string.second_classroom_login_missing_session)
        val id = data.id?.takeIf { it.isNotBlank() }
            ?: throw SecondClassroomResponseException(Res.string.second_classroom_login_missing_session)
        val token = response.headers["X-Token"]?.takeIf { it.isNotBlank() }
            ?: throw SecondClassroomResponseException(Res.string.second_classroom_login_missing_token)

        if (!session.compareAndSet(previous, SecondClassroomSession(userId, id, token))) {
            throw SessionExpiredException()
        }
        return id
    }

    override fun restore(userId: String, sessionId: String) {
        session.update { current ->
            if (userId.isNotBlank() && current.userId == userId && current.id == sessionId) current
            else SecondClassroomSession()
        }
    }
}

@Serializable
private data class LoginData(val id: String? = null)
