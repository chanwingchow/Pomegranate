package com.chow.pomegranate.service.extracurricular.internal

import com.chow.pomegranate.service.extracurricular.api.ExtracurricularActivity
import com.chow.pomegranate.service.extracurricular.model.ExtracurricularGrade
import com.chow.pomegranate.service.extracurricular.model.Transcript
import com.chow.pomegranate.service.extracurricular.model.TranscriptLog
import com.chow.pomegranate.service.extracurricular.model.TranscriptLogs
import com.chow.pomegranate.service.extracurricular.model.response.secondClassroomData
import com.chow.pomegranate.service.extracurricular.model.response.secondClassroomJson
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import kotlinx.coroutines.flow.StateFlow

internal class AchievementImpl(
    private val httpClient: HttpClient,
    private val session: StateFlow<SecondClassroomSession>,
) : ExtracurricularActivity.Achievement {
    override suspend fun getTranscript(): Transcript {
        val account = session.value.requireActive()
        val items = httpClient.get("apps/user/achievement/by-classify-list") {
            header("X-Token", account.token)
            parameter("para", secondClassroomJson.encodeToString(mapOf("userId" to account.id)))
        }.secondClassroomData<List<ExtracurricularGrade>>()

        return Transcript(userId = account.userId, items = items)
    }

    override suspend fun getTranscriptLogs(): TranscriptLogs {
        val account = session.value.requireActive()
        val items = httpClient.get("apps/user/achievement/by-classify-list-detail") {
            header("X-Token", account.token)
        }.secondClassroomData<List<TranscriptLog>>()

        return TranscriptLogs(userId = account.userId, items = items)
    }
}
