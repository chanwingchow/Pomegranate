package com.chow.pomegranate.service.extracurricular.model.response

import com.chow.pomegranate.Res
import com.chow.pomegranate.second_classroom_missing_response_data
import com.chow.pomegranate.session.SessionExpiredException
import io.ktor.client.call.body
import io.ktor.client.statement.request
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.decodeFromJsonElement
import org.jetbrains.compose.resources.StringResource

internal val secondClassroomJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

@Serializable
internal data class ExtracurricularResponse(
    val code: Int,
    val msg: String,
    val data: JsonElement? = null,
)

internal class SecondClassroomResponseException(val messageResource: StringResource) : IllegalStateException()

/** 先读取学校返回的状态和消息。失败响应里的 data 可以为空，也可以有不同的结构。 */
internal suspend inline fun <reified T> HttpResponse.secondClassroomData(
    missingData: StringResource = Res.string.second_classroom_missing_response_data,
): T {
    val authenticated = request.headers["X-Token"] != null
    if (authenticated && status.value == 401) throw SessionExpiredException()
    val envelope = body<ExtracurricularResponse>()
    if (authenticated && envelope.code == 401) throw SessionExpiredException()
    check(envelope.code == 200 && status.isSuccess()) { envelope.msg }

    val payload = envelope.data?.takeUnless { it == JsonNull }
        ?: throw SecondClassroomResponseException(missingData)
    return secondClassroomJson.decodeFromJsonElement(payload)
}
