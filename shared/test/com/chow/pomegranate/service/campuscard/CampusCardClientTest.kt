package com.chow.pomegranate.service.campuscard

import com.chow.pomegranate.network.ConnectionMode
import com.chow.pomegranate.network.ConnectionPolicy
import com.chow.pomegranate.network.MemoryVpnPersistence
import com.chow.pomegranate.network.NetworkService
import com.chow.pomegranate.network.WebVpnSession
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.content.OutgoingContent
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CampusCardClientTest {
    @Test
    fun campusCardTimeoutOnlyRoutesCampusCardThroughTheGateway() = runTest {
        val persistence = MemoryVpnPersistence().apply { account = "123" }
        val vpn = WebVpnSession(persistence, engine = MockEngine { respond("""{"code":0}""") })
        var attempts = 0
        val client = CampusCardClient(vpn, MockEngine { request ->
            if (++attempts == 1) {
                assertEquals(CAMPUS_CARD_HOST, request.url.host)
                throw kotlinx.io.IOException("direct connection unavailable")
            }
            assertTrue(vpn.router.isGateway(request.url))
            when (vpn.router.original(request.url).encodedPath) {
                "/berserker-auth/cas/login/wisedu" -> respond(
                    "", HttpStatusCode.Found,
                    headersOf(HttpHeaders.Location, "${CAMPUS_CARD_PORTAL}?ticket=fixture-ticket"),
                )
                "/berserker-auth/oauth/token" -> respond("""{"access_token":"fixture-access"}""")
                else -> error("Unexpected endpoint")
            }
        })
        try {
            val academic = vpn.connection(NetworkService.Academic)
            assertEquals(CampusCardLogin.Ready, client.authorize())
            assertEquals(ConnectionMode.WebVpn, vpn.connection(NetworkService.CampusCard).mode)
            assertEquals(academic, vpn.connection(NetworkService.Academic))
            vpn.requireAccount("123", NetworkService.Academic)
            assertEquals(ConnectionMode.Direct, vpn.connection(NetworkService.Academic).mode)
            assertEquals(ConnectionMode.Direct, vpn.connection(NetworkService.Library).mode)
            assertEquals(ConnectionMode.Direct, vpn.connection(NetworkService.SecondClassroom).mode)
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun directCasFlowHandlesCaptchaAndOtpBeforeExchangingSchoolTicket() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val authHost = "authserver.gdufe.edu.cn"
        var casEntry: String? = null
        var otpAccepted = false
        val client = CampusCardClient(vpn, MockEngine { request ->
            when (request.url.encodedPath) {
                "/berserker-auth/cas/login/wisedu" -> {
                    assertEquals(CAMPUS_CARD_HOST, request.url.host)
                    casEntry = request.url.toString()
                    respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://$authHost/authserver/login"))
                }
                "/authserver/login" -> {
                    assertEquals(authHost, request.url.host)
                    when {
                        request.method == HttpMethod.Post -> {
                            assertEquals(casEntry, request.url.parameters["service"])
                            val form = request.form()
                            assertEquals("123", form["username"])
                            assertEquals("abcd", form["captcha"])
                            assertTrue(form["password"].orEmpty().length > 80)
                            respond(
                                "", HttpStatusCode.Found,
                                headersOf(HttpHeaders.Location, "/authserver/reAuthCheck/reAuth"),
                            )
                        }
                        otpAccepted -> {
                            assertEquals(casEntry, request.url.parameters["service"])
                            respond(
                                "", HttpStatusCode.Found,
                                headersOf(HttpHeaders.Location, "${CAMPUS_CARD_PORTAL}?name=loginTransit&ticket=fixture-ticket"),
                            )
                        }
                        else -> respond(
                            """<form id="pwdFromId" action="/authserver/login">
                                <input type="hidden" name="execution" id="execution" value="e1s1">
                                <input type="hidden" id="pwdEncryptSalt" value="0123456789abcdef">
                            </form>""",
                        )
                    }
                }
                "/authserver/checkNeedCaptcha.htl" -> respond("""{"isNeed":true}""")
                "/authserver/getCaptcha.htl" -> respond(byteArrayOf(1, 2, 3))
                "/authserver/reAuthCheck/reAuth" -> respond("<html><input name=otpCode></html>")
                "/authserver/reAuthCheck/reAuthSubmit.do" -> {
                    assertEquals(casEntry, request.form()["service"])
                    otpAccepted = request.form()["otpCode"] == "123456"
                    respond(if (otpAccepted) """{"code":"reAuth_success"}""" else """{"code":"failed"}""")
                }
                "/berserker-auth/oauth/token" -> {
                    assertEquals(CAMPUS_CARD_HOST, request.url.host)
                    assertNotNull(request.headers[HttpHeaders.Authorization])
                    assertEquals("fixture-ticket", request.form()["username"])
                    assertEquals("sso", request.form()["logintype"])
                    respond("""{"access_token":"fixture-access"}""")
                }
                else -> error("Unexpected endpoint ${request.url.encodedPath}")
            }
        })
        try {
            assertEquals(CampusCardLogin.Credentials, client.authorize())
            assertNull(client.authenticatedAccount)
            val challenge = client.signIn("123", "fixture-password") as CampusCardLogin.Captcha
            assertEquals(listOf<Byte>(1, 2, 3), challenge.image.toList())
            assertEquals(CampusCardLogin.Otp, client.submitPassword("abcd"))
            assertEquals(
                CampusCardFailure.Verification,
                assertFailsWith<CampusCardException> { client.submitOtp("123555") }.failure,
            )
            assertEquals(CampusCardLogin.Ready, client.submitOtp("123456"))
            assertEquals("123", client.authenticatedAccount)
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun webVpnReusesGatewaySessionAndUsesTheCorrectReadOnlyFeeQueries() = runTest {
        val persistence = MemoryVpnPersistence().apply {
            account = "123"
            selectedPolicy = ConnectionPolicy.Proxy
        }
        val vpn = WebVpnSession(persistence, engine = MockEngine { request ->
            assertEquals("/rump_frontend/getHomeParam/", request.url.encodedPath)
            respond("""{"code":0}""")
        })
        val room = DormAddress("02", "7", "301")
        var expired = false
        val client = CampusCardClient(vpn, MockEngine { request ->
            assertEquals(vpn.router.gateway.host, request.url.host)
            val logical = vpn.router.original(request.url)
            assertEquals(CAMPUS_CARD_HOST, logical.host)
            when (logical.encodedPath) {
                "/berserker-auth/cas/login/wisedu" -> respond(
                    "", HttpStatusCode.Found,
                    headersOf(HttpHeaders.Location, "${CAMPUS_CARD_PORTAL}?ticket=fixture-ticket"),
                )
                "/berserker-auth/oauth/token" -> respond("""{"access_token":"fixture-access"}""")
                "/charge/feeitem/singleFeeitem" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    assertEquals("1", logical.parameters["feeitemid"])
                    respond(
                        """{"code":200,"feeitem":{"feeitemid":1,"bindStatus":1},
                           "sceneinfo":"campus:02#$#校区;building:7#$#楼栋;room:301#$#房间;"}""",
                    )
                }
                "/charge/feeitem/getThirdData" -> {
                    assertEquals("Bearer fixture-access", request.headers["synjones-auth"])
                    val form = request.form()
                    if (form["type"] == "select") {
                        assertEquals("2", form["level"])
                        assertEquals("1", form["feeitemid"])
                        assertEquals("02", form["campus"])
                        assertEquals("7", form["building"])
                        assertEquals(null, form["room"])
                        respond("""{"code":200,"map":{"data":[{"name":"301","value":301}]}}""")
                    } else {
                        assertEquals("IEC", form["type"])
                        assertEquals("3", form["level"])
                        assertEquals("5", form["feeitemid"])
                        room.ids.forEach { (level, id) -> assertEquals(id, form[level.field]) }
                        if (expired) respond("""{"code":401}""")
                        else respond("""{"code":200,"map":{"surplusCharge":"0.00"}}""")
                    }
                }
                else -> error("Unexpected endpoint ${logical.encodedPath}")
            }
        })
        try {
            assertEquals(CampusCardLogin.Ready, client.authorize())
            assertEquals("123", client.authenticatedAccount)
            assertEquals(room, client.boundRoom(CampusFee.Electricity))
            assertEquals(listOf(DormChoice("301", "301")), client.choices(CampusFee.Electricity, DormLevel.Room, room.ids))
            assertEquals(CampusFeeBalance(CampusFee.Water, "0.00"), client.balance(CampusFee.Water, room))
            expired = true
            assertEquals(
                CampusCardFailure.SessionExpired,
                assertFailsWith<CampusCardException> { client.balance(CampusFee.Water, room) }.failure,
            )
            assertNull(client.authenticatedAccount)
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun loginDoesNotFollowAnOffSiteRedirect() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val client = CampusCardClient(vpn, MockEngine { request ->
            assertEquals(CAMPUS_CARD_HOST, request.url.host)
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://example.org/"))
        })
        try {
            assertEquals(
                CampusCardFailure.Response,
                assertFailsWith<CampusCardException> { client.authorize() }.failure,
            )
        } finally {
            client.close()
            vpn.close()
        }
    }

    private fun HttpRequestData.form(): Parameters =
        parseQueryString((body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
}
