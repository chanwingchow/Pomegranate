package com.chow.pomegranate.service.extracurricular.internal

import com.chow.pomegranate.Res
import com.chow.pomegranate.second_classroom_login_missing_session
import com.chow.pomegranate.second_classroom_login_missing_token
import com.chow.pomegranate.service.extracurricular.api.ExtracurricularActivity
import com.chow.pomegranate.service.extracurricular.model.EventState
import com.chow.pomegranate.service.extracurricular.model.response.SecondClassroomResponseException
import com.chow.pomegranate.service.extracurricular.model.response.secondClassroomJson
import com.chow.pomegranate.session.SessionExpiredException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SecondClassroomApiTest {
    @Test
    fun requestsAndResponsesMatchTheReleasedPunicaContract() = runTest {
        withApi({ request ->
            when (request.url.encodedPath) {
                "/apps/common/login" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertNull(request.headers["X-Token"])
                    val form = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                    assertEquals(
                        mapOf("school" to "10018", "account" to "student", "password" to "test-password"),
                        params(parseQueryString(form)["para"]),
                    )
                    reply("""{"id":"session-id"}""", token = "test-token")
                }
                "/apps/user/achievement/by-classify-list" -> {
                    assertEquals("test-token", request.headers["X-Token"])
                    assertEquals(mapOf("userId" to "session-id"), params(request.url.parameters["para"]))
                    reply("""[{"classifyName":"Service","classifyHours":2.0,"classifySchoolMinHours":4.0}]""")
                }
                "/apps/user/achievement/by-classify-list-detail" -> {
                    assertEquals("test-token", request.headers["X-Token"])
                    reply("""[{"actName":"Test event","proName":null,"optName":null,"className":"Service",
                        "score":2.0,"sendTime":1700000000000,"xueqiName":"Test term"}]""")
                }
                "/apps/activityImpl/list/getActivityByUser" -> {
                    assertEquals("test-token", request.headers["X-Token"])
                    assertEquals(mapOf("cur" to "1", "size" to "20"), params(request.url.parameters["para"]))
                    reply("""{"records":[$event]}""")
                }
                "/apps/activityImpl/getmyjoinactivitylist" -> {
                    assertEquals("test-token", request.headers["X-Token"])
                    assertEquals(
                        mapOf("cur" to "1", "size" to "20", "type" to "2"),
                        params(request.url.parameters["para"]),
                    )
                    reply("""{"records":[$event]}""")
                }
                "/apps/activityImpl/detail" -> {
                    assertEquals("test-token", request.headers["X-Token"])
                    val activityId = params(request.url.parameters["para"])["activityId"]
                    when (activityId) {
                        "7" -> reply(detail)
                        "8" -> reply(detail.replace(
                            """"senrollEndTime":"2025-12-31"""",
                            """"actId":8,"enrollEndTime":"2025-12-30","finish":1""",
                        ))
                        else -> error("Unexpected activity ID $activityId")
                    }
                }
                else -> error("Unexpected request ${request.url.encodedPath}")
            }
        }) { api ->
            assertEquals("session-id", api.auth.login("student", "test-password"))
            val transcript = api.achievement.getTranscript()
            assertEquals("student", transcript.userId)
            assertEquals(2.0, transcript.items.single().score)
            assertNull(transcript.items.single().activityScore)
            val log = api.achievement.getTranscriptLogs().items.single()
            assertEquals("Test event", log.displayName)
            assertEquals(1700000000000L, log.time)
            val activity = api.activity.getEvents().single()
            assertEquals(1700000000000L, activity.startTime)
            assertEquals(1700003600000L, activity.endTime)
            assertNull(activity.participantCount)
            val myActivity = api.activity.getMyEvents(EventState.Ongoing).single()
            assertNull(myActivity.enrollEndTime)
            assertNull(myActivity.auditStatus)
            val oldDetail = api.activity.getEvent(7)
            assertEquals(7, oldDetail.id)
            assertEquals("2026-01-01T12:30:00", oldDetail.startTime)
            assertEquals("2026-01-01T14:00:00", oldDetail.endTime)
            assertEquals("2025-12-31", oldDetail.enrollEndTime)
            assertNull(oldDetail.isFinished)
            val currentDetail = api.activity.getEvent(8)
            assertEquals(8, currentDetail.id)
            assertEquals("2025-12-30", currentDetail.enrollEndTime)
            assertEquals(true, currentDetail.isFinished)
        }
    }

    @Test
    fun sendsTheRequestedPageAndKeepsTheStatusFilter() = runTest {
        withApi({ request ->
            when (request.url.encodedPath) {
                "/apps/common/login" -> reply("""{"id":"session-id"}""", token = "test-token")
                "/apps/activityImpl/list/getActivityByUser" -> {
                    assertEquals(mapOf("cur" to "2", "size" to "20"), params(request.url.parameters["para"]))
                    reply("""{"records":[$event]}""")
                }
                "/apps/activityImpl/getmyjoinactivitylist" -> {
                    assertEquals(mapOf("cur" to "3", "size" to "20", "type" to EventState.Finished.id.toString()),
                        params(request.url.parameters["para"]))
                    reply("""{"records":[]}""")
                }
                else -> error("Unexpected request")
            }
        }) { api ->
            api.auth.login("student", "test-password")
            assertEquals(7, api.activity.getEvents(page = 2).single().id)
            assertEquals(emptyList(), api.activity.getMyEvents(EventState.Finished, page = 3))
        }
    }

    @Test
    fun activityListsAndTranscriptLogsAcceptSchoolLocalDateTimes() = runTest {
        val datedEvent = event
            .replace("1700000000000", "\"2026-12-09T12:30:00\"")
            .replace("1700003600000", "\"2026-12-09T14:00:00\"")
        val myEvent = datedEvent
            .replace("2026-12-09T14:00:00", "2026-12-09T06:00:00Z")
            .replace("\"oto\":0", "\"oto\":0,\"enrollEndTime\":\"2026-12-09 11:00\"")
        withApi({ request ->
            when (request.url.encodedPath) {
                "/apps/common/login" -> reply("""{"id":"session-id"}""", token = "test-token")
                "/apps/activityImpl/list/getActivityByUser" -> reply("""{"records":[$datedEvent,$event]}""")
                "/apps/activityImpl/getmyjoinactivitylist" -> reply("""{"records":[$myEvent]}""")
                "/apps/user/achievement/by-classify-list-detail" -> reply(
                    """[{"actName":"Test event","className":"Service","score":2.0,
                         "sendTime":"2026-12-08T22:53:00","xueqiName":"Test term"}]""",
                )
                else -> error("Unexpected request ${request.url.encodedPath}")
            }
        }) { api ->
            api.auth.login("student", "test-password")
            val (activity, legacyActivity) = api.activity.getEvents()
            assertEquals(1796790600000L, activity.startTime)
            assertEquals(1796796000000L, activity.endTime)
            assertEquals(1700000000000L, legacyActivity.startTime)
            val enrolled = api.activity.getMyEvents(EventState.Enrolled).single()
            assertEquals(activity.startTime, enrolled.startTime)
            assertEquals(activity.endTime, enrolled.endTime)
            assertEquals(1796785200000L, enrolled.enrollEndTime)
            assertEquals(1796741580000L, api.achievement.getTranscriptLogs().items.single().time)
        }
    }

    @Test
    fun missingOptionalFieldsDoNotDiscardEventsOrTranscriptLogs() = runTest {
        val eventWithoutLogo = event.replace(""""logo":"",""", "")
        withApi({ request ->
            when (request.url.encodedPath) {
                "/apps/common/login" -> reply("""{"id":"session-id"}""", token = "test-token")
                "/apps/activityImpl/list/getActivityByUser",
                "/apps/activityImpl/getmyjoinactivitylist" -> reply("""{"records":[$eventWithoutLogo]}""")
                "/apps/user/achievement/by-classify-list-detail" -> reply(
                    """[{"proName":"Test project","className":"Service","score":2.0,
                         "sendTime":1700000000000,"xueqiName":"Test term"}]"""
                )
                else -> error("Unexpected request ${request.url.encodedPath}")
            }
        }) { api ->
            api.auth.login("student", "test-password")
            val activity = api.activity.getEvents().single()
            assertEquals("Test event", activity.name)
            assertNull(activity.imageUrl)
            val myActivity = api.activity.getMyEvents(EventState.Ongoing).single()
            assertEquals("Test event", myActivity.name)
            assertNull(myActivity.imageUrl)
            val log = api.achievement.getTranscriptLogs().items.single()
            assertEquals("Test project", log.displayName)
            assertNull(log.activityName)
            assertNull(log.optionName)
        }
    }

    @Test
    fun activityListsAcceptNullAndMissingOrganizers() = runTest {
        val eventWithNullOrganizer = event.replace("\"orgName\":\"Test group\"", "\"orgName\":null")
        val eventWithoutOrganizer = event
            .replace("\"id\":7", "\"id\":8")
            .replace("\"orgName\":\"Test group\",", "")
        val eventWithOrganizer = event.replace("\"id\":7", "\"id\":9")
        withApi({ request ->
            when (request.url.encodedPath) {
                "/apps/common/login" -> reply("""{"id":"session-id"}""", token = "test-token")
                "/apps/activityImpl/list/getActivityByUser",
                "/apps/activityImpl/getmyjoinactivitylist" ->
                    reply("""{"records":[$eventWithNullOrganizer,$eventWithoutOrganizer,$eventWithOrganizer]}""")
                else -> error("Unexpected request ${request.url.encodedPath}")
            }
        }) { api ->
            api.auth.login("student", "test-password")
            val activityLists = listOf(api.activity.getEvents(), api.activity.getMyEvents(EventState.Enrolled))
            for (events in activityLists) {
                assertEquals(listOf(7, 8, 9), events.map { it.id })
                assertEquals(listOf(null, null, "Test group"), events.map { it.organizer })
            }
        }
    }

    @Test
    fun loginRequiresBothSessionIdAndTokenBeforeSendingProtectedRequests() = runTest {
        var loginCount = 0
        withApi({ request ->
            assertEquals("/apps/common/login", request.url.encodedPath)
            loginCount++
            when (loginCount) {
                1 -> reply("""{"id":"incomplete"}""")
                2 -> reply("""{"id":" "}""", token = "test-token")
                else -> error("Unexpected login")
            }
        }) { api ->
            assertEquals(
                Res.string.second_classroom_login_missing_token,
                assertFailsWith<SecondClassroomResponseException> {
                    api.auth.login("student", "test-password")
                }.messageResource,
            )
            assertEquals(
                Res.string.second_classroom_login_missing_session,
                assertFailsWith<SecondClassroomResponseException> {
                    api.auth.login("student", "test-password")
                }.messageResource,
            )
            assertFailsWith<SessionExpiredException> { api.activity.getEvents() }
        }
    }

    @Test
    fun aProtected401RequiresSessionRecovery() = runTest {
        withApi({ request ->
            if (request.url.encodedPath == "/apps/common/login") {
                reply("""{"id":"session-id"}""", token = "test-token")
            } else jsonResponse("""{"code":401,"msg":"登录过期"}""")
        }) { api ->
            api.auth.login("student", "test-password")
            assertFailsWith<SessionExpiredException> { api.achievement.getTranscript() }
        }
    }

    @Test
    fun rejectedLoginKeepsTheExistingSessionAndReturnsSchoolMessages() = runTest {
        var calls = 0
        withApi({ request ->
            calls++
            when (calls) {
                1 -> reply("""{"id":"session-id"}""", token = "valid-token")
                2 -> jsonResponse("""{"code":401,"msg":"帳號暫停使用"}""")
                3 -> jsonResponse("""{"code":401,"msg":"密碼錯誤","data":[]}""", token = "invalid-token")
                4 -> {
                    assertEquals("valid-token", request.headers["X-Token"])
                    assertEquals(mapOf("userId" to "session-id"), params(request.url.parameters["para"]))
                    reply("[]")
                }
                5 -> jsonResponse("""{"code":403,"msg":"暫不提供活動名單","data":"不可用"}""")
                else -> error("Unexpected request")
            }
        }) { api ->
            api.auth.login("student", "test-password")
            for (message in listOf("帳號暫停使用", "密碼錯誤")) {
                val failure = assertFailsWith<IllegalStateException> { api.auth.login("student", "incorrect") }
                assertEquals(message, failure.message)
            }
            assertEquals("student", api.achievement.getTranscript().userId)
            val failure = assertFailsWith<IllegalStateException> { api.activity.getEvents() }
            assertEquals("暫不提供活動名單", failure.message)

            api.auth.restore("", "")
            assertFailsWith<SessionExpiredException> { api.activity.getEvents() }
            assertEquals(5, calls)
        }
    }

    @Test
    fun clearingTheSessionWhileLoginIsInFlightDoesNotRestoreIt() = runTest {
        val requested = CompletableDeferred<Unit>()
        val respondToLogin = CompletableDeferred<Unit>()
        withApi({ request ->
            assertEquals("/apps/common/login", request.url.encodedPath)
            requested.complete(Unit)
            respondToLogin.await()
            reply("""{"id":"session-id"}""", token = "test-token")
        }) { api ->
            val pending = async {
                assertFailsWith<SessionExpiredException> { api.auth.login("student", "test-password") }
            }
            requested.await()
            api.auth.restore("", "")
            respondToLogin.complete(Unit)
            pending.await()
            assertFailsWith<SessionExpiredException> { api.achievement.getTranscript() }
        }
    }

    private suspend fun withApi(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
        block: suspend (ExtracurricularActivity) -> Unit,
    ) {
        val client = HttpClient(MockEngine(handler)) {
            defaultRequest { url("https://second-classroom.example.test") }
            install(ContentNegotiation) { json(secondClassroomJson) }
        }
        try {
            block(ExtracurricularActivityImpl(client))
        } finally {
            client.close()
        }
    }

    private fun params(value: String?) =
        secondClassroomJson.parseToJsonElement(requireNotNull(value)).jsonObject
            .mapValues { (_, item) -> item.jsonPrimitive.content }

    private fun MockRequestHandleScope.reply(payload: String, token: String? = null) =
        jsonResponse("""{"code":200,"msg":"ok","data":$payload}""", token)

    private fun MockRequestHandleScope.jsonResponse(response: String, token: String? = null) = respond(
        response, headers = headersOf(*buildList {
            add(HttpHeaders.ContentType to listOf("application/json"))
            if (token != null) add("X-Token" to listOf(token))
        }.toTypedArray()),
    )

    private val event = """
        {"id":7,"name":"Test event","category":"Service","hours":2.0,"startTime":1700000000000,
         "endTime":1700003600000,"orgName":"Test group","logo":"","typeName":"Campus","oto":0}
    """.trimIndent()

    private val detail = """
        {"name":"Test event","introduce":"Test description","className":"Service","hours":2.0,
         "pitchAddress":"Test room","senrollEndTime":"2025-12-31","haibaoUrl":"","zhubanName":"Test group",
         "adminName":"Test administrator","adminContact":"","teacherName":null,"typeName":"Campus",
         "startTime":"2026-01-01T12:30:00","endTime":"2026-01-01T14:00:00","classHours":2.0,
         "subJob":0,"peopleLimit":10,"peopleCount":1}
    """.trimIndent()
}
