package com.chow.pomegranate.service.campuscard

import com.chow.pomegranate.network.CasCodeDelivery
import com.chow.pomegranate.network.CasVerificationMethod
import com.chow.pomegranate.network.ConnectionPolicy
import com.chow.pomegranate.network.MemoryVpnPersistence
import com.chow.pomegranate.network.WebVpnAccountMismatchException
import com.chow.pomegranate.network.WebVpnSession
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CampusCardRegressionTest {
    @Test
    fun firstCasPageMustHaveAPasswordForm() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val client = CampusCardClient(vpn, MockEngine { request ->
            assertEquals(HttpMethod.Get, request.method)
            respond("""<script>var reAuthParams = {"reAuthType":4};</script>""")
        })
        try {
            val failure = assertFailsWith<CampusCardException> { client.signIn("student", "fixture") }
            assertEquals(CampusCardFailure.Login, failure.failure)
            assertEquals(false, client.hasPendingVerification)
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun returningToCasDoesNotExchangeAnIntermediateTicket() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val client = CampusCardClient(vpn, MockEngine { request ->
            when (request.url.encodedPath) {
                "/authserver/login" -> if (request.method == HttpMethod.Get) respond(CARD_PASSWORD_PAGE)
                else respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "$CAMPUS_CARD_LOGIN&ticket=ST-old"))
                "/berserker-auth/cas/login/wisedu" -> respond(
                    "", HttpStatusCode.Found,
                    headersOf(HttpHeaders.Location, "https://$CAMPUS_CARD_CAS_HOST/authserver/reAuthCheck/reAuthUI.do"),
                )
                "/authserver/reAuthCheck/reAuthUI.do" -> respond("""<script>var reAuthParams = {"reAuthType":11};</script>""")
                else -> error("Unexpected ticket exchange")
            }
        })
        try {
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.Email), client.signIn("student", "fixture"))
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun redirectedVerificationRetainsCookiesAndDoesNotReplayTheCode() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        var verified = false
        var submissions = 0
        val client = CampusCardClient(vpn, MockEngine { request ->
            when (request.url.encodedPath) {
                "/authserver/login" -> if (!verified) {
                    if (request.method == HttpMethod.Get) return@MockEngine respond(CARD_PASSWORD_PAGE)
                    respond("""<script>var reAuthParams = {"reAuthType":11};</script>""")
                } else {
                    assertEquals("sid=verified", request.headers[HttpHeaders.Cookie])
                    respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "${CAMPUS_CARD_PORTAL}?ticket=t"))
                }
                "/authserver/dynamicCode/getDynamicCodeByReauth.do" -> respond(
                    "", HttpStatusCode.SeeOther, headersOf(HttpHeaders.Location, "/authserver/sendResult"),
                )
                "/authserver/sendResult" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    respond("""{"res":"success"}""")
                }
                "/authserver/reAuthCheck/reAuthSubmit.do" -> {
                    submissions++
                    respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/authserver/checkResult"))
                }
                "/authserver/checkResult" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    verified = true
                    respond("\uFEFF{\"code\":\"reAuth_success\"}", headers = headersOf(HttpHeaders.SetCookie, "sid=verified; Path=/authserver"))
                }
                "/plat/" -> respond("")
                "/berserker-auth/oauth/token" -> respond("""{"access_token":"fixture"}""")
                "/berserker-base/user" -> respond("""{"data":{"id":"student"}}""")
                else -> error("Unexpected endpoint")
            }
        })
        try {
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.Email), client.signIn("student", "fixture"))
            assertTrue(client.sendVerificationCode() is CasCodeDelivery.Accepted)
            assertEquals(CampusCardLogin.Ready, client.submitVerification("123456"))
            assertEquals(1, submissions)
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun catalogRequiresUnambiguousCodesAndNames() {
        fun choices(rows: String) = Json.parseToJsonElement("""{"map":{"data":[$rows]}}""").jsonObject.dormChoices()

        assertEquals(listOf(DormChoice("1", "A")), choices("""{"value":1,"name":" A "}"""))
        assertEquals(emptyList(), choices(""))
        for (row in listOf(
            "null", "{}", """{"value":"","name":"请选择"}""", """{"value":true,"name":"A"}""",
            """{"value":1,"name":2}""", """{"value":"1","name":"B"}""",
        )) {
            assertFailsWith<CampusCardException> { choices("""{"value":1,"name":"A"},$row""") }
        }
    }

    @Test
    fun onlyCompleteBindingsForTheRequestedItemAreUsable() {
        fun binding(scene: String, status: Int = 1, item: Int = 1) = Json.parseToJsonElement(
            """{"feeitem":{"feeitemid":$item,"bindStatus":$status},"sceneinfo":"$scene"}""",
        ).jsonObject.boundDorm(CampusFee.Electricity)

        val complete = "campus:02#$#校区;building:7#$#七栋;room:301#$#301;"
        assertEquals(DormAddress("02", "7", "301"), binding(complete))
        assertNull(binding(complete, status = 0))
        assertFailsWith<CampusCardException> { binding(complete, item = 5) }
        for (extra in listOf("room:302", "unknown:1", "invalid")) assertNull(binding(complete + extra))
        assertNull(binding("campus:02;building:7;"))
        assertNull(binding("campus:02;building:7;room:;"))
    }

    @Test
    fun proxyMustMatchTheRequestedAccount() = runTest {
        val persistence = MemoryVpnPersistence().apply {
            account = "first"
            selectedPolicy = ConnectionPolicy.Proxy
        }
        val vpn = WebVpnSession(persistence, engine = MockEngine { respond("""{"code":0}""") })
        val client = CampusCardClient(vpn, MockEngine { error("Wrong account must not reach cardsp") })
        try {
            assertFailsWith<WebVpnAccountMismatchException> { client.authorize("other") }
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun directAndProxiedFeeQueriesMatchCampusBalance() = runTest {
        for (policy in listOf(ConnectionPolicy.Direct, ConnectionPolicy.Proxy)) {
            val persistence = MemoryVpnPersistence().apply {
                account = "student"
                selectedPolicy = policy
            }
            val vpn = WebVpnSession(persistence, engine = MockEngine { respond("""{"code":0}""") })
            val requests = mutableListOf<String>()
            val client = CampusCardClient(vpn, nativeCardEngine(vpn) { request ->
                assertEquals(policy == ConnectionPolicy.Proxy, vpn.router.isGateway(request.url))
                val url = vpn.router.original(request.url)
                assertEquals(CAMPUS_CARD_HOST, url.host)
                when (url.encodedPath) {
                    "/berserker-auth/oauth/token" -> respond("""{"access_token":"fixture"}""")
                    "/berserker-base/user" -> respond("""{"data":{"id":"student"}}""")
                    "/charge/feeitem/singleFeeitem" -> {
                        assertEquals(HttpMethod.Get, request.method)
                        assertEquals("Bearer fixture", request.headers["synjones-auth"])
                        requests += url.encodedQuery
                        val id = url.parameters["feeitemid"]
                        respond("""{"code":200,"feeitem":{"feeitemid":"$id","bindStatus":1},"sceneinfo":"campus:02;building:7;room:301;"}""")
                    }
                    "/charge/feeitem/getThirdData" -> {
                        assertEquals(HttpMethod.Post, request.method)
                        assertEquals("Bearer fixture", request.headers["synjones-auth"])
                        assertEquals("application/x-www-form-urlencoded", request.body.contentType.toString())
                        requests += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                        respond("""{"code":200,"map":{"data":[{"value":"id","name":"name"}],"surplusCharge":"0.00"}}""")
                    }
                    else -> error("Unexpected endpoint")
                }
            })
            try {
                vpn.initialize()
                assertEquals(CampusCardLogin.Ready, client.signIn("student", "fixture"))
                for ((fee, id) in listOf(CampusFee.Electricity to "1", CampusFee.Water to "5")) {
                    val room = DormAddress("02", "7", "301")
                    assertEquals(room, client.boundRoom(fee))
                    for (level in DormLevel.entries) {
                        assertEquals(listOf(DormChoice("id", "name")), client.choices(fee, level, room.ids))
                    }
                    assertEquals("0.00", client.balance(fee, room).amount)
                    assertEquals(
                        listOf(
                            "feeitemid=$id",
                            "feeitemid=$id&type=select&level=0",
                            "feeitemid=$id&type=select&level=1&campus=02",
                            "feeitemid=$id&type=select&level=2&campus=02&building=7",
                            "campus=02&building=7&room=301&type=IEC&level=3&feeitemid=$id",
                        ),
                        requests,
                    )
                    requests.clear()
                }
            } finally {
                client.close()
                vpn.close()
            }
        }
    }

    @Test
    fun onlyTransientFeeQueriesAreRetried() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        var detailCalls = 0
        var balanceCalls = 0
        val client = CampusCardClient(vpn, nativeCardEngine(vpn) { request ->
            when (request.url.encodedPath) {
                "/berserker-auth/oauth/token" -> respond("""{"access_token":"fixture"}""")
                "/berserker-base/user" -> respond("""{"data":{"id":"student"}}""")
                "/charge/feeitem/singleFeeitem" -> when (++detailCalls) {
                    1 -> throw IOException("temporary")
                    2 -> respond("""{"code":0,"feeitem":{"feeitemid":5,"bindStatus":0}}""")
                    3 -> respond("""{"feeitem":{"feeitemid":5,"bindStatus":0}}""")
                    else -> error("Business errors must not be retried")
                }
                "/charge/feeitem/getThirdData" -> when (++balanceCalls) {
                    1 -> respond("", HttpStatusCode.TooManyRequests)
                    2 -> respond("", HttpStatusCode.ServiceUnavailable)
                    3 -> respond("""{"map":{"surplusCharge":"12.50"}}""")
                    4 -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, CAMPUS_CARD_LOGIN))
                    else -> error("Authentication failures must not be retried")
                }
                else -> error("Unexpected endpoint")
            }
        })
        try {
            vpn.initialize()
            assertEquals(CampusCardLogin.Ready, client.signIn("student", "fixture"))
            val room = DormAddress("01", "3", "301")
            assertFailsWith<CampusCardException> { client.balance(CampusFee.Water, room.copy(roomId = "")) }
            assertFailsWith<CampusCardException> { client.choices(CampusFee.Water, DormLevel.Room, emptyMap()) }
            assertEquals(0, balanceCalls)
            assertNull(client.boundRoom(CampusFee.Water))
            assertEquals(2, detailCalls)
            assertFailsWith<CampusCardException> { client.boundRoom(CampusFee.Water) }
            assertEquals(3, detailCalls)
            assertEquals("12.50", client.balance(CampusFee.Water, room).amount)
            assertEquals(3, balanceCalls)
            val expired = assertFailsWith<CampusCardException> { client.balance(CampusFee.Water, room) }
            assertEquals(CampusCardFailure.SessionExpired, expired.failure)
            assertEquals(4, balanceCalls)
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun loginAndFeeErrorsCannotPublishBalances() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        var query = 0
        val client = CampusCardClient(vpn, nativeCardEngine(vpn) { request ->
            when (request.url.encodedPath) {
                "/berserker-auth/oauth/token" -> respond("""{"access_token":"fixture"}""")
                "/berserker-base/user" -> respond("""{"data":{"id":"student"}}""")
                "/charge/feeitem/getThirdData" -> when (++query) {
                    1 -> respond("""{"success":"False","map":{"surplusCharge":"9"}}""")
                    2 -> respond("""{"map":{"surplusCharge":"NaN"}}""")
                    3 -> respond(" ".repeat(1024 * 1024) + """{"map":{"surplusCharge":"9"}}""")
                    4 -> respond("""{"msg":"","message":"token expired","map":{"surplusCharge":"9"}}""")
                    else -> error("Expired credentials were reused")
                }
                else -> error("Unexpected endpoint")
            }
        })
        try {
            vpn.initialize()
            assertEquals(CampusCardLogin.Ready, client.signIn("student", "fixture"))
            val room = DormAddress("1", "2", "3")
            repeat(5) { index ->
                val failure = assertFailsWith<CampusCardException> { client.balance(CampusFee.Water, room) }
                assertEquals(if (index < 3) CampusCardFailure.Response else CampusCardFailure.SessionExpired, failure.failure)
            }
        } finally {
            client.close()
            vpn.close()
        }
    }
}
