package com.chow.pomegranate.service.campuscard

import com.chow.pomegranate.network.CasCodeDelivery
import com.chow.pomegranate.network.CasVerificationMethod
import com.chow.pomegranate.network.ConnectionMode
import com.chow.pomegranate.network.ConnectionPolicy
import com.chow.pomegranate.network.MemoryVpnPersistence
import com.chow.pomegranate.network.NetworkService
import com.chow.pomegranate.network.WebVpnSession
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.Url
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

internal const val CARD_PASSWORD_PAGE = """<form id="pwdFromId"><input id="pwdEncryptSalt" value="0123456789abcdef"></form>"""

/** 先通过模拟的 CAS 表单登录，再把换票、用户资料和水电查询交给各用例。 */
internal fun nativeCardEngine(
    vpn: WebVpnSession,
    handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
) = MockEngine { request ->
    val url = vpn.router.original(request.url)
    when (url.encodedPath) {
        "/authserver/login" -> {
            assertEquals(CAMPUS_CARD_CAS_HOST, url.host)
            assertEquals(CAMPUS_CARD_LOGIN, url.parameters["service"])
            if (request.method == HttpMethod.Get) respond(CARD_PASSWORD_PAGE)
            else respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "${CAMPUS_CARD_PORTAL}?ticket=fixture"))
        }
        "/plat/" -> respond("")
        else -> handler(request)
    }
}

class CampusCardClientTest {
    private fun HttpRequestData.profileResponse(token: String): String {
        assertEquals(HttpMethod.Get, method)
        assertNull(headers[HttpHeaders.Authorization])
        assertEquals("bearer $token", headers["synjones-auth"])
        return """{"data":{"id":"fixture"}}"""
    }

    @Test
    fun emailThenWeChatUsesEachPagesServiceAndTheSameSession() = runTest {
        checkSecondFactorSequence(repeatEmail = false)
    }

    @Test
    fun repeatedFactorsFollowTheFiveRoundPythonLimit() = runTest {
        checkSecondFactorSequence(repeatEmail = true)
    }

    private suspend fun checkSecondFactorSequence(repeatEmail: Boolean) {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val service = CAMPUS_CARD_LOGIN + "&from=fixture"
        var accepted = 0
        val client = CampusCardClient(vpn, MockEngine { request ->
            when (request.url.encodedPath) {
                "/authserver/login" -> {
                    if (accepted == 0 && request.method == HttpMethod.Get) return@MockEngine respond(CARD_PASSWORD_PAGE)
                    if (accepted > 0) {
                        assertEquals(if (accepted == 1) service else vpn.router.callback, request.url.parameters["service"])
                        assertTrue("sid=step$accepted" in request.headers[HttpHeaders.Cookie].orEmpty())
                    }
                    when (accepted) {
                        0 -> respond("""<script>var reAuthParams = {"reAuthType":11,"service":"$service","reAuthUserId":"student"};</script>""")
                        1 -> respond("""<script>var reAuthParams = {"reAuthType":4};</script>""")
                        else -> if (repeatEmail) {
                            respond("""<script>var reAuthParams = {"reAuthType":11};</script>""")
                        } else {
                            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "${CAMPUS_CARD_PORTAL}?ticket=card"))
                        }
                    }
                }
                "/authserver/dynamicCode/getDynamicCodeByReauth.do" -> {
                    assertEquals(if (accepted == 0) "student" else "login-id", request.form()["userName"])
                    val type = if (accepted == 0) "reAuthEmailDynamicCodeType" else "reAuthWChatDynamicCodeType"
                    assertEquals(type, request.form()["authCodeTypeName"])
                    respond("""{"res":"success"}""")
                }
                "/authserver/reAuthCheck/reAuthSubmit.do" -> {
                    assertEquals(if (accepted == 0) service else vpn.router.callback, request.form()["service"])
                    assertEquals(if (accepted == 1) "4" else "11", request.form()["reAuthType"])
                    assertEquals(if (accepted == 1) "222222" else "111111", request.form()["dynamicCode"])
                    accepted++
                    respond(
                        """{"code":"reAuth_success"}""",
                        headers = headersOf(HttpHeaders.SetCookie, "sid=step$accepted; Path=/authserver; Secure; HttpOnly"),
                    )
                }
                "/plat/" -> respond("")
                "/berserker-auth/oauth/token" -> respond("""{"access_token":"fixture-access"}""")
                "/berserker-base/user" -> respond(request.profileResponse("fixture-access"))
                else -> error("Unexpected endpoint")
            }
        })
        try {
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.Email), client.signIn("login-id", "fixture"))
            client.sendVerificationCode()
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.WeChat), client.submitVerification("111111"))
            client.sendVerificationCode()
            if (repeatEmail) {
                val email = CampusCardLogin.Verification(CasVerificationMethod.Email)
                assertEquals(email, client.submitVerification("222222"))
                repeat(2) { assertEquals(email, client.submitVerification("111111")) }
                val failure = assertFailsWith<CampusCardException> { client.submitVerification("111111") }
                assertEquals(CampusCardFailure.Login, failure.failure)
                assertEquals(5, accepted)
                assertEquals(false, client.hasPendingVerification)
                assertNull(client.authenticatedAccount)
                accepted = 0
                assertEquals(email, client.signIn("login-id", "fixture"))
            } else {
                assertEquals(CampusCardLogin.Ready, client.submitVerification("222222"))
            }
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun threeRejectedCodesEndTheChallenge() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val client = CampusCardClient(vpn, MockEngine { request ->
            when (request.url.encodedPath) {
                "/authserver/login" -> if (request.method == HttpMethod.Get) respond(CARD_PASSWORD_PAGE) else respond(
                    "", HttpStatusCode.Found,
                    headersOf(HttpHeaders.Location, "https://authserver.gdufe.edu.cn/authserver/reAuthCheck/reAuthUI.do"),
                )
                "/authserver/reAuthCheck/reAuthUI.do" -> respond("""<script>var reAuthParams = {"reAuthType":10};</script>""")
                "/authserver/reAuthCheck/reAuthSubmit.do" -> respond("""{"code":"reAuth_failed"}""")
                else -> error("Unexpected request")
            }
        })
        try {
            assertTrue(client.signIn("student", "fixture") is CampusCardLogin.Verification)
            repeat(3) { attempt ->
                val error = assertFailsWith<CampusCardException> { client.submitVerification("111111") }
                assertEquals(CampusCardFailure.Verification, error.failure)
                assertEquals(attempt < 2, client.hasPendingVerification)
            }
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun missingUserDoesNotEnableFeeQueries() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val client = CampusCardClient(vpn, nativeCardEngine(vpn) { request ->
            when (request.url.encodedPath) {
                "/berserker-auth/oauth/token" -> respond("""{"access_token":"invalid"}""")
                "/berserker-base/user" -> respond("""{"data":{}}""")
                else -> error("Unexpected request")
            }
        })
        try {
            vpn.initialize()
            val error = assertFailsWith<CampusCardException> {
                client.signIn("student", "fixture")
            }
            assertEquals(CampusCardFailure.Login, error.failure)
            assertEquals(
                CampusCardFailure.SessionExpired,
                assertFailsWith<CampusCardException> { client.boundRoom(CampusFee.Water) }.failure,
            )
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun passwordResponseCanRequireCaptchaWithNewExecution() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        var posts = 0
        val client = CampusCardClient(vpn, MockEngine { request ->
            when (request.url.encodedPath) {
                "/authserver/login" -> {
                    assertEquals(CAMPUS_CARD_LOGIN, request.url.parameters["service"])
                    if (request.method == HttpMethod.Post) {
                        assertEquals("step$posts", request.form()["execution"])
                        assertEquals(if (posts == 0) "" else "abcd", request.form()["captcha"])
                        posts++
                    }
                    if (posts == 2) {
                        respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "${CAMPUS_CARD_PORTAL}?ticket=card"))
                    } else {
                        respond("""<form id="pwdFromId">
                            <input type="hidden" id="pwdEncryptSalt" value="0123456789abcdef">
                            <input type="hidden" name="execution" value="step$posts">
                            <div id="captchaDiv" class="${if (posts == 0) "hide" else "visible"}"></div>
                        </form>""")
                    }
                }
                "/authserver/getCaptcha.htl" -> respond(byteArrayOf(1), headers = headersOf(HttpHeaders.ContentType, "image/png"))
                "/plat/" -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/plat/shouyeUser"))
                "/plat/shouyeUser" -> respond("")
                "/berserker-auth/oauth/token" -> respond("""{"access_token":"fixture-access"}""")
                "/berserker-base/user" -> respond(request.profileResponse("fixture-access"))
                else -> error("Unexpected request")
            }
        })
        try {
            assertTrue(client.signIn("fixture", "fixture-password") is CampusCardLogin.Captcha)
            assertEquals(CampusCardLogin.Ready, client.submitPassword("abcd"))
            assertEquals(2, posts)
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun directTimeoutDoesNotInitiateAnotherLogin() = runTest {
        val persistence = MemoryVpnPersistence().apply { account = "123" }
        val vpn = WebVpnSession(persistence, engine = MockEngine { error("Unexpected gateway probe") })
        var attempts = 0
        val client = CampusCardClient(vpn, MockEngine { request ->
            attempts++
            assertEquals(CAMPUS_CARD_CAS_HOST, request.url.host)
            throw kotlinx.io.IOException("direct connection unavailable")
        })
        try {
            assertEquals(CampusCardLogin.Credentials, client.authorize())
            assertFailsWith<kotlinx.io.IOException> { client.signIn("123", "fixture") }
            assertEquals(1, attempts)
            assertEquals(ConnectionMode.Direct, vpn.connection(NetworkService.CampusCard).mode)
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun codeOnlySignInUsesAnAdvertisedMethodAndExchangesTheReturnedTicket() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        var accepted = false
        val client = CampusCardClient(vpn, MockEngine { request ->
            when (request.url.encodedPath) {
                "/authserver/login" -> when {
                    request.method == HttpMethod.Post -> {
                        assertEquals("e1s1", request.form()["execution"])
                        assertEquals(CAMPUS_CARD_LOGIN, request.url.parameters["service"])
                        respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/authserver/reAuthCheck/reAuthUI.do"))
                    }
                    accepted -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location,
                        "$CAMPUS_CARD_LOGIN&ticket=ST-test"))
                    else -> respond("""<form id="pwdFromId" action="/authserver/login">
                        <input type="hidden" id="pwdEncryptSalt" value="0123456789abcdef">
                        <input type="hidden" id="execution" name="execution" value="e1s1"></form>""")
                }

                "/authserver/reAuthCheck/reAuthUI.do" -> respond("""<h1>多因子认证</h1>
                    <script>var reAuthParams = {"service":"$CAMPUS_CARD_LOGIN","reAuthUserId":"fixture"};</script>
                    <a href="?reAuthType=10">OTP</a><a href="?reAuthType=11">Email</a>""")
                "/authserver/reAuthCheck/reAuthSubmit.do" -> {
                    assertEquals(CAMPUS_CARD_LOGIN, request.form()["service"])
                    assertEquals("10", request.form()["reAuthType"])
                    assertEquals("123456", request.form()["otpCode"])
                    accepted = true
                    respond("""{"msg":"认证成功"}""")
                }
                "/berserker-auth/cas/login/wisedu" -> {
                    assertEquals(listOf("ST-test"), request.url.parameters.getAll("ticket"))
                    respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location,
                        "${CAMPUS_CARD_PORTAL}?name=loginTransit&ticket=fixture-ticket"))
                }
                "/plat/" -> respond("")
                "/berserker-base/user" -> respond(request.profileResponse("fixture-access"))
                "/berserker-auth/oauth/token" -> {
                    assertTrue(accepted)
                    assertEquals("fixture-ticket", request.form()["password"])
                    respond("""{"access_token":"fixture-access"}""")
                }
                else -> error("Unexpected endpoint ${request.url.encodedPath}")
            }
        })
        try {
            val methods = listOf(CasVerificationMethod.Otp, CasVerificationMethod.Email)
            assertEquals(CampusCardLogin.Verification(null, methods), client.signIn("fixture", "fixture-password"))
            assertFailsWith<CampusCardException> { client.selectVerification(CasVerificationMethod.Sms) }
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.Otp, methods), client.selectVerification(CasVerificationMethod.Otp))
            assertEquals(CampusCardLogin.Ready, client.submitVerification("123456"))
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun directCasFlowHandlesCaptchaAndOtpBeforeExchangingSchoolTicket() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val authHost = "authserver.gdufe.edu.cn"
        val casEntry = CAMPUS_CARD_LOGIN
        var otpAccepted = false
        var captchaRequests = 0
        val client = CampusCardClient(vpn, MockEngine { request ->
            when (request.url.encodedPath) {
                "/authserver/login" -> {
                    assertEquals(authHost, request.url.host)
                    when {
                        request.method == HttpMethod.Post -> {
                            assertEquals(casEntry, request.url.parameters["service"])
                            assertEquals("https://$authHost", request.headers[HttpHeaders.Origin])
                            assertEquals(casEntry, Url(request.headers[HttpHeaders.Referrer].orEmpty()).parameters["service"])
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
                            """<div><script>var needCaptcha = "1";</script></div><form id="pwdFromId" action="/authserver/login">
                                <input type="hidden" name="execution" id="execution" value="e1s1">
                                <input type="hidden" id="pwdEncryptSalt" value="0123456789abcdef">
                            </form>""",
                        )
                    }
                }

                "/authserver/getCaptcha.htl" -> {
                    captchaRequests++
                    if (captchaRequests == 1) {
                        respond("<html>Service unavailable</html>", headers = headersOf(HttpHeaders.ContentType, "text/html"))
                    } else {
                        respond(byteArrayOf(1, 2, 3), headers = headersOf(HttpHeaders.ContentType, "image/png"))
                    }
                }
                "/authserver/reAuthCheck/reAuth" -> respond("""<script>var reAuthParams = {"reAuthType":10,"service":"$casEntry"};</script>""")
                "/authserver/reAuthCheck/reAuthSubmit.do" -> {
                    assertEquals(casEntry, request.form()["service"])
                    when (request.form()["otpCode"]) {
                        "000000" -> respond("<html>Unexpected verification response</html>")
                        "123456" -> {
                            otpAccepted = true
                            respond("""{"code":"reAuth_success"}""")
                        }
                        else -> respond("""{"code":"failed"}""")
                    }
                }
                "/plat/" -> respond("")
                "/berserker-base/user" -> respond(request.profileResponse("fixture-access"))
                "/berserker-auth/oauth/token" -> {
                    assertEquals(CAMPUS_CARD_HOST, request.url.host)
                    assertNotNull(request.headers[HttpHeaders.Authorization])
                    val form = request.form()
                    assertEquals(
                        setOf("username", "password", "grant_type", "scope", "loginFrom", "logintype", "device_token"),
                        form.names(),
                    )
                    assertEquals("fixture-ticket", form["username"])
                    assertEquals("fixture-ticket", form["password"])
                    assertEquals("password", form["grant_type"])
                    assertEquals("all", form["scope"])
                    assertEquals("app", form["loginFrom"])
                    assertEquals("sso", form["logintype"])
                    assertEquals("h5", form["device_token"])
                    respond("""{"access_token":"fixture-access"}""")
                }
                else -> error("Unexpected endpoint ${request.url.encodedPath}")
            }
        })
        try {
            assertEquals(CampusCardLogin.Credentials, client.authorize())
            assertNull(client.authenticatedAccount)
            assertEquals(
                CampusCardFailure.Captcha,
                assertFailsWith<CampusCardException> { client.signIn("123", "fixture-password") }.failure,
            )
            val challenge = client.captcha()
            assertEquals(listOf<Byte>(1, 2, 3), challenge.image.toList())
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.Otp), client.submitPassword("abcd"))
            assertEquals(
                CampusCardFailure.Verification,
                assertFailsWith<CampusCardException> { client.submitVerification("000000") }.failure,
            )
            assertEquals(
                CampusCardFailure.Verification,
                assertFailsWith<CampusCardException> { client.submitVerification("123555") }.failure,
            )
            assertEquals(CampusCardLogin.Ready, client.submitVerification("123456"))
            assertEquals("123", client.authenticatedAccount)
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun captchaSwitchDoesNotOverrideTheScriptCaptchaDecision() = runTest {
        for (requiresSlider in listOf(true, false)) {
            val vpn = WebVpnSession(MemoryVpnPersistence())
            var passwordPosts = 0
            val client = CampusCardClient(vpn, MockEngine { request ->
                when (request.url.encodedPath) {
                    "/authserver/login" -> {
                        val service = request.url.parameters["service"]
                        assertTrue(service.orEmpty().startsWith("https://$CAMPUS_CARD_HOST/berserker-auth/cas/login/wisedu"))
                        if (request.method == HttpMethod.Post) passwordPosts++
                        val message = if (passwordPosts > 0) "用户名或密码错误" else ""
                        respond(
                            """<script>var captchaSwitch = "2"; var needCaptcha = "$requiresSlider";</script>
                               <span id="showErrorTip">$message</span>
                               <form id="pwdFromId" action="/authserver/login">
                                 <input type="hidden" id="execution" name="execution" value="e1s1">
                                 <input type="hidden" id="pwdEncryptSalt" value="0123456789abcdef">
                                 <div id="captchaDiv" class="captcha hide"></div>
                               </form>""",
                            headers = headersOf(HttpHeaders.ContentType, "text/html"),
                        )
                    }

                    "/authserver/getCaptcha.htl" -> respond(
                        byteArrayOf(1), headers = headersOf(HttpHeaders.ContentType, "image/png"),
                    )
                    else -> error("Unexpected endpoint " + request.url.encodedPath)
                }
            })
            try {
                if (requiresSlider) {
                    assertTrue(client.signIn("123", "fixture-password") is CampusCardLogin.Captcha)
                } else {
                    val error = assertFailsWith<CampusCardException> { client.signIn("123", "fixture-password") }
                    assertEquals(CampusCardFailure.CredentialsRejected, error.failure)
                }
                assertEquals(if (requiresSlider) 0 else 1, passwordPosts)
            } finally {
                client.close()
                vpn.close()
            }
        }
    }

    @Test
    fun emailDeliveryUsesInlineCasIdentityAndKeepsTheChallengeAfterResendFailure() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        var requests = 0
        val service = CAMPUS_CARD_PORTAL + "?name=loginTransit&from=mail"
        val client = CampusCardClient(vpn, MockEngine { request ->
            when (request.url.encodedPath) {
                "/authserver/reAuthCheck/reAuthUI.do" -> respond(
                    """<script>window.authConfig = {"reAuthType":"11","service":"$service","reAuthUserId":"user+1"};</script>""",
                    headers = headersOf(HttpHeaders.SetCookie, "sid=mail; Path=/authserver; Secure; HttpOnly"),
                )
                "/authserver/dynamicCode/getDynamicCodeByReauth.do" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals("user+1", request.form()["userName"])
                    assertEquals("reAuthEmailDynamicCodeType", request.form()["authCodeTypeName"])
                    assertEquals("https://authserver.gdufe.edu.cn/authserver/login", request.headers[HttpHeaders.Referrer])
                    assertEquals("https://authserver.gdufe.edu.cn", request.headers[HttpHeaders.Origin])
                    assertEquals("zh-CN,zh;q=0.9", request.headers[HttpHeaders.AcceptLanguage])
                    assertTrue(request.headers[HttpHeaders.Cookie].orEmpty().contains("sid=mail"))
                    when (++requests) {
                        1 -> respond("""{"res":"success","returnMessage":"邮件已发送"}""")
                        2 -> respond("""{"res":"fail","returnMessage":"请稍后再试"}""", HttpStatusCode.TooManyRequests)
                        else -> respond("<html>login</html>")
                    }
                }
                "/authserver/reAuthCheck/reAuthSubmit.do" -> {
                    assertEquals(service, request.form()["service"])
                    assertEquals("11", request.form()["reAuthType"])
                    assertEquals("012345", request.form()["dynamicCode"])
                    assertEquals("", request.form()["otpCode"])
                    respond("""{"code":"reAuth_success"}""")
                }
                "/authserver/login" -> if (request.url.parameters["service"] == CAMPUS_CARD_LOGIN) {
                    if (request.method == HttpMethod.Get) return@MockEngine respond(CARD_PASSWORD_PAGE)
                    respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/authserver/reAuthCheck/reAuthUI.do"))
                } else {
                    assertEquals(service, request.url.parameters["service"])
                    respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "$service&ticket=mail-test"))
                }
                "/plat/" -> respond("")
                "/berserker-base/user" -> respond(request.profileResponse("test-token"))
                "/berserker-auth/oauth/token" -> respond("""{"access_token":"test-token"}""")
                else -> error("Unexpected endpoint")
            }
        })
        try {
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.Email), client.signIn("student", "fixture"))
            assertEquals(0, requests)
            assertEquals(CasCodeDelivery.Accepted("邮件已发送"), client.sendVerificationCode())
            assertEquals(CasCodeDelivery.Rejected("请稍后再试"), client.sendVerificationCode())
            assertEquals(CasCodeDelivery.Unconfirmed, client.sendVerificationCode())
            assertEquals(3, requests)
            assertEquals(CampusCardLogin.Ready, client.submitVerification("012345"))
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun usesTheSmsMethodAndServiceReturnedByCas() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val service = CAMPUS_CARD_PORTAL + "?name=loginTransit&from=verification"
        var codeSent = false
        var verified = false
        val client = CampusCardClient(vpn, MockEngine { request ->
            when (request.url.encodedPath) {
                "/authserver/reAuthCheck/reAuthUI.do" -> respond(
                    """<script>var reAuthParams = {"reAuthType":3,"service":"$service","reAuthUserId":"fixture-user"};</script>
                       <input name="otpCode">""",
                )
                "/authserver/dynamicCode/getDynamicCodeByReauth.do" -> {
                    assertEquals("https://authserver.gdufe.edu.cn", request.headers[HttpHeaders.Origin])
                    assertEquals("https://authserver.gdufe.edu.cn/authserver/login", request.headers[HttpHeaders.Referrer])
                    assertEquals("fixture-user", request.form()["userName"])
                    assertEquals("reAuthDynamicCodeType", request.form()["authCodeTypeName"])
                    codeSent = true
                    respond("""{"res":"success"}""")
                }
                "/authserver/reAuthCheck/reAuthSubmit.do" -> {
                    val form = request.form()
                    assertEquals("3", form["reAuthType"])
                    assertEquals("https://authserver.gdufe.edu.cn", request.headers[HttpHeaders.Origin])
                    assertEquals("https://authserver.gdufe.edu.cn/authserver/login", request.headers[HttpHeaders.Referrer])
                    assertEquals(service, form["service"])
                    assertEquals("013579", form["dynamicCode"])
                    assertEquals("", form["otpCode"])
                    assertTrue(codeSent)
                    verified = true
                    respond("""{"code":"reAuth_success"}""")
                }
                "/authserver/login" -> if (request.url.parameters["service"] == CAMPUS_CARD_LOGIN) {
                    if (request.method == HttpMethod.Get) return@MockEngine respond(CARD_PASSWORD_PAGE)
                    respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/authserver/reAuthCheck/reAuthUI.do"))
                } else {
                    assertTrue(verified)
                    assertEquals(service, request.url.parameters["service"])
                    respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "$service&ticket=fixture-ticket"))
                }
                "/plat/" -> respond("")
                "/berserker-base/user" -> respond(request.profileResponse("fixture-access"))
                "/berserker-auth/oauth/token" -> respond("""{"access_token":"fixture-access"}""")
                else -> error("Unexpected endpoint " + request.url.encodedPath)
            }
        })
        try {
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.Sms), client.signIn("student", "fixture"))
            assertTrue(!codeSent)
            client.sendVerificationCode()
            assertEquals(CampusCardLogin.Ready, client.submitVerification("013579"))
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun explicitWebVpnTransportsTheSameCasLoginAndReadOnlyFeeQueries() = runTest {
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
            if (logical.host == CAMPUS_CARD_CAS_HOST) {
                assertEquals("/authserver/login", logical.encodedPath)
                assertEquals(CAMPUS_CARD_LOGIN, logical.parameters["service"])
                return@MockEngine if (request.method == HttpMethod.Get) respond(CARD_PASSWORD_PAGE)
                else respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, CAMPUS_CARD_LOGIN))
            }
            assertEquals(CAMPUS_CARD_HOST, logical.host)
            when (logical.encodedPath) {
                "/berserker-auth/cas/login/wisedu" -> respond(
                    "", HttpStatusCode.Found,
                    headersOf(HttpHeaders.Location, "${CAMPUS_CARD_PORTAL}?ticket=fixture-ticket"),
                )
                "/plat/" -> respond("")
                "/berserker-base/user" -> respond(request.profileResponse("fixture-access"))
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
                        assertTrue(form["feeitemid"] in setOf("1", "5"))
                        room.ids.forEach { (level, id) -> assertEquals(id, form[level.field]) }
                        if (expired) respond("""{"code":401}""")
                        else if (form["feeitemid"] == "1") respond("""{"code":200,"map":{"surplusCharge":"36.72"}}""")
                        else respond("""{"code":200,"map":{"surplusCharge":"0.00"}}""")
                    }
                }
                else -> error("Unexpected endpoint ${logical.encodedPath}")
            }
        })
        try {
            assertEquals(CampusCardLogin.Credentials, client.authorize())
            assertEquals(CampusCardLogin.Ready, client.signIn("123", "fixture"))
            assertEquals("123", client.authenticatedAccount)
            assertEquals(room, client.boundRoom(CampusFee.Electricity))
            assertEquals(listOf(DormChoice("301", "301")), client.choices(CampusFee.Electricity, DormLevel.Room, room.ids))
            assertEquals(CampusFeeBalance(CampusFee.Electricity, "36.72"), client.balance(CampusFee.Electricity, room))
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
    fun automaticModeKeepsAnExistingGatewaySeparateFromCardLogin() = runTest {
        val persistence = MemoryVpnPersistence().apply { account = "123" }
        val vpn = WebVpnSession(persistence, engine = MockEngine { error("Unexpected gateway probe") })
        val client = CampusCardClient(vpn, MockEngine { error("Unexpected request before password entry") })
        try {
            for (user in listOf("123", "456")) {
                vpn.requireAccount(user, NetworkService.Academic)
                assertEquals(CampusCardLogin.Credentials, client.authorize(user))
                assertNull(client.authenticatedAccount)
                assertNull(client.gatewayAccount)
                assertEquals(ConnectionMode.Direct, vpn.connection(NetworkService.Academic).mode)
            }
        } finally {
            client.close()
            vpn.close()
        }
    }

    @Test
    fun loginDoesNotFollowAnOffSiteRedirect() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val client = CampusCardClient(vpn, MockEngine { request ->
            assertEquals(CAMPUS_CARD_CAS_HOST, request.url.host)
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://example.org/"))
        })
        try {
            assertEquals(
                CampusCardFailure.Response,
                assertFailsWith<CampusCardException> { client.signIn("student", "fixture") }.failure,
            )
        } finally {
            client.close()
            vpn.close()
        }
    }

    private fun HttpRequestData.form(): Parameters =
        parseQueryString((body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
}
