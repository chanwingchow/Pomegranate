package com.chow.pomegranate.service.extracurricular.internal

import com.chow.pomegranate.service.extracurricular.api.EVENT_PAGE_SIZE
import com.chow.pomegranate.service.extracurricular.api.ExtracurricularActivity
import com.chow.pomegranate.service.extracurricular.model.BasicEvent
import com.chow.pomegranate.service.extracurricular.model.Event
import com.chow.pomegranate.service.extracurricular.model.EventState
import com.chow.pomegranate.service.extracurricular.model.MyEvent
import com.chow.pomegranate.service.extracurricular.model.response.secondClassroomData
import com.chow.pomegranate.service.extracurricular.model.response.secondClassroomJson
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

internal class ActivityImpl(
    private val httpClient: HttpClient,
    private val session: StateFlow<SecondClassroomSession>,
) : ExtracurricularActivity.Activity {
    override suspend fun getEvents(page: Int): List<BasicEvent> =
        getEventPage<BasicEvent>("apps/activityImpl/list/getActivityByUser", page)

    override suspend fun getMyEvents(state: EventState, page: Int): List<MyEvent> =
        getEventPage<MyEvent>("apps/activityImpl/getmyjoinactivitylist", page, state)

    private suspend inline fun <reified T> getEventPage(path: String, page: Int, state: EventState? = null): List<T> {
        require(page > 0)
        val account = session.value.requireActive()
        val params = buildMap {
            put("cur", page)
            put("size", EVENT_PAGE_SIZE)
            state?.let { put("type", it.id) }
        }
        return httpClient.get(path) {
            header("X-Token", account.token)
            parameter("para", secondClassroomJson.encodeToString(params))
        }.secondClassroomData<EventPage<T>>().records
    }

    override suspend fun getEvent(id: Int): Event {
        val account = session.value.requireActive()
        val event = httpClient.get("apps/activityImpl/detail") {
            header("X-Token", account.token)
            parameter("para", secondClassroomJson.encodeToString(mapOf("activityId" to id)))
        }.secondClassroomData<Event>()

        return if (event.id == null) event.copy(id = id) else event
    }
}

@Serializable
private data class EventPage<T>(val records: List<T>)
