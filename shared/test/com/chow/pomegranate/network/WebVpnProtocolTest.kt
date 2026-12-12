package com.chow.pomegranate.network

import io.ktor.client.engine.mock.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class WebVpnProtocolTest {
    @Test
    fun automaticRoutingIsIndependentEvenWhileWaitingForGatewayLogin() = runTest {
        val vpn = WebVpnSession(MemoryVpnPersistence())
        try {
            val academic = vpn.connection(NetworkService.Academic)
            assertFailsWith<WebVpnLoginRequiredException> { vpn.fallback(NetworkService.CampusCard) }
            assertTrue(vpn.state.value.needsSignInFor("123", NetworkService.CampusCard))
            assertFalse(vpn.state.value.needsSignInFor("123", NetworkService.Academic))
            vpn.requireAccount("123", NetworkService.Academic)
            vpn.requireAccount("123", NetworkService.SecondClassroom)
            assertFailsWith<WebVpnLoginRequiredException> { vpn.fallback(NetworkService.Library) }
            assertEquals(ConnectionMode.Direct, academic.mode)
            assertEquals(ConnectionMode.Direct, vpn.connection(NetworkService.Academic).mode)
            assertEquals(ConnectionMode.Direct, vpn.connection(NetworkService.SecondClassroom).mode)
            vpn.disconnect()
            assertTrue(NetworkService.entries.none(vpn.state.value::usesProxy))
        } finally {
            vpn.close()
        }
    }

    @Test
    fun fallbackKeepsOtherRequestsValidAndManualPoliciesOverrideEveryService() = runTest {
        val saved = MemoryVpnPersistence().apply { account = "123" }
        var checks = 0
        val vpn = WebVpnSession(saved, engine = MockEngine {
            checks++
            respond("""{"code":0}""")
        })
        try {
            vpn.requireAccount("123", NetworkService.Academic)
            val academic = vpn.connection(NetworkService.Academic)
            val card = vpn.connection(NetworkService.CampusCard)
            val revision = vpn.state.value.revision
            assertEquals(ConnectionMode.WebVpn, vpn.fallback(NetworkService.SecondClassroom)?.mode)
            assertEquals(ConnectionMode.WebVpn, vpn.fallback(NetworkService.Library)?.mode)
            assertEquals(academic, vpn.connection(NetworkService.Academic))
            assertEquals(card, vpn.connection(NetworkService.CampusCard))
            assertEquals(revision, vpn.state.value.revision)
            assertEquals(1, checks)
            vpn.setPolicy(ConnectionPolicy.Proxy)
            NetworkService.entries.forEach { assertEquals(ConnectionMode.WebVpn, vpn.connection(it).mode) }
            vpn.setPolicy(ConnectionPolicy.Direct)
            NetworkService.entries.forEach {
                assertNull(vpn.fallback(it))
                assertEquals(ConnectionMode.Direct, vpn.connection(it).mode)
            }
            vpn.setPolicy(ConnectionPolicy.Automatic)
            assertTrue(NetworkService.entries.none(vpn.state.value::usesProxy))
        } finally {
            vpn.close()
        }
    }

    @Test
    fun parsesTheMobilePasswordFormAlongsideTheSmsForm() = runTest {
        val html = """
            <form id="loginFromId"><input type="hidden" name="execution" value="sms"></form>
            <form id="loginFromId" action="/authserver/login">
                <input type="password" name="userPassword">
                <input type="hidden" id="pwdEncryptSalt" value="0123456789abcdef">
                <input type="hidden" name="execution" value="password-form">
                <div id="captchaDiv" class="hide"></div>
            </form>
            <div id="formErrorTip2">验证码有误</div>
        """.trimIndent()
        val form = assertNotNull(CasPasswordForm.parse(html))
        assertEquals("/authserver/login", form.action)
        assertEquals("验证码有误", form.errorMessage)
        assertEquals("password-form", form.credentials("student", "fixture")["execution"])
        assertFalse(form.requiresCaptcha)
    }

    @Test
    fun automaticFallbackRejectsABusinessAccountDifferentFromTheGatewayAccount() = runTest {
        val fixture = GatewayFixture()
        val session = WebVpnSession(MemoryVpnPersistence(), fixture.router, fixture.engine())
        try {
            session.begin("demo-user", "fake-password")
            session.submitVerification("123456")
            session.requireAccount("other-user", NetworkService.Academic) // 直连不使用门户会话，可先正常选择其他账号。
            val failure = assertFailsWith<IllegalStateException> { session.fallback(NetworkService.Academic) }
            assertTrue(failure.message.orEmpty().contains("账号不同"))
            assertFailsWith<IllegalStateException> { session.connection(NetworkService.Academic) }
            session.requireAccount("demo-user", NetworkService.Academic)
            assertEquals(ConnectionMode.WebVpn, session.connection(NetworkService.Academic).mode)
        } finally {
            session.close()
        }
    }

    @Test
    fun cipherMatchesPythonCompatibleCbcVectorIncludingUtf8AndPadding() = runTest {
        // OpenSSL AES-128-CBC，固定的虚构密码/前缀/IV；绝不包含用户凭据。
        assertEquals(
            "RuHmQqcli5IsBN/z4mo6CrT8bhzylJ7J/01nBxQkV9ZEdo4dJQv0cW7UZRKtDxLl9ErEig0WJdQ76ovWOdTZKCfBJpF1YoOeiT/EPL/29XU=",
            CasPasswordCipher.encrypt(
                "测试Pass+123",
                "0123456789abcdef",
                "A".repeat(64),
                "abcdef0123456789"
            )
        )
    }

    @Test
    fun handlesHtmlJumpPostRedirectOtpAndGatewayValidationInOneSession() = runTest {
        val persistence = MemoryVpnPersistence()
        val fixture = GatewayFixture()
        val session = WebVpnSession(persistence, fixture.router, fixture.engine())
        try {
            session.begin("demo-user", "not-a-real-password")
            assertEquals(WebVpnStage.Verification, session.state.value.stage)
            assertNull(persistence.account, "出现 preauth Cookie 不应视为登录成功")
            session.submitVerification("111111")
            assertEquals(WebVpnStage.Verification, session.state.value.stage)
            session.submitVerification("123456")
            assertEquals(WebVpnStage.Connected, session.state.value.stage)
            assertEquals("demo-user", persistence.account)
            assertTrue(fixture.formServices.all { it == fixture.router.callback })
            assertFalse(persistence.cookies.orEmpty().contains("not-a-real-password"))
            assertFalse(persistence.cookies.orEmpty().contains("123456"))
            assertEquals(
                ConnectionMode.Direct,
                session.connection(NetworkService.Academic).mode,
                "自动模式预先连接 WebVPN 后仍优先直连"
            )
            session.setPolicy(ConnectionPolicy.Proxy)
            session.requireAccount("demo-user", NetworkService.Academic)
            assertFailsWith<IllegalStateException> { session.requireAccount("other-user", NetworkService.Academic) }
            assertEquals(
                ConnectionMode.WebVpn,
                session.connection(NetworkService.Academic).mode,
                "错误账号不应覆盖当前绑定"
            )
            session.requireAccount("demo-user", NetworkService.Academic)
            session.setPolicy(ConnectionPolicy.Automatic)
            assertEquals(ConnectionMode.Direct, session.connection(NetworkService.Academic).mode)
            assertEquals(ConnectionMode.WebVpn, session.fallback(NetworkService.Academic)?.mode)
            val identity = session.identity(NetworkService.Academic)
            session.fallback(NetworkService.Academic)
            assertEquals(identity, session.identity(NetworkService.Academic), "并发的直连失败不应反复作废代理请求")
        } finally {
            session.close()
        }
        val restoredFixture = GatewayFixture()
        val restored = WebVpnSession(persistence, restoredFixture.router, restoredFixture.engine())
        try {
            restored.setPolicy(ConnectionPolicy.Proxy)
            assertEquals(ConnectionMode.WebVpn, restored.connection(NetworkService.Academic).mode)
            assertEquals(WebVpnStage.Connected, restored.state.value.stage)
            assertFalse(restoredFixture.passwordSubmitted)
            restored.forgetAccount("demo-user")
            assertFailsWith<WebVpnLoginRequiredException> { restored.connection(NetworkService.Academic) }
        } finally {
            restored.close()
        }
    }

    @Test
    fun followsTheGatewayBridgeAndPerformsEmailVerification() = runTest {
        val fixture = GatewayFixture(
            useCasBridge = true,
            verificationMethod = CasVerificationMethod.Email,
        )
        val session = WebVpnSession(MemoryVpnPersistence(), fixture.router, fixture.engine())
        try {
            session.begin("demo-user", "fake-password")
            assertEquals(WebVpnStage.Verification, session.state.value.stage)
            assertEquals(CasVerificationMethod.Email, session.state.value.verificationMethod)
            assertFalse(session.state.value.verificationCodeSent)
            session.sendVerificationCode(session.state.value.revision)
            assertTrue(session.state.value.verificationCodeSent)
            fixture.deliveryResponse = """{"res":"fail","returnMessage":"请勿重复发送"}"""
            session.sendVerificationCode(session.state.value.revision)
            assertFalse(session.state.value.verificationCodeSent)
            assertEquals(CasCodeDelivery.Rejected("请勿重复发送"), session.state.value.codeDelivery)
            session.submitVerification("123456")
            assertEquals(WebVpnStage.Connected, session.state.value.stage)
            assertNull(session.state.value.verificationMethod)
        } finally {
            session.close()
        }
    }

    @Test
    fun multipleMethodsUseTheSameChallengeAndFormEncodingAsCampusCard() = runTest {
        val fixture = GatewayFixture(offerChoices = true, verificationMethod = CasVerificationMethod.Email)
        val session = WebVpnSession(MemoryVpnPersistence(), fixture.router, fixture.engine())
        try {
            session.begin("demo-user", "fixture")
            val state = session.state.value
            assertEquals(WebVpnStage.Verification, state.stage)
            assertEquals(listOf(CasVerificationMethod.Otp, CasVerificationMethod.Email), state.verificationMethods)
            assertNull(state.verificationMethod)
            session.selectVerification(CasVerificationMethod.Email, state.revision - 1)
            session.selectVerification(CasVerificationMethod.Sms, state.revision)
            assertNull(session.state.value.verificationMethod)
            session.selectVerification(CasVerificationMethod.Email, state.revision)
            session.sendVerificationCode(state.revision)
            assertTrue(session.state.value.verificationCodeSent)
            session.selectVerification(CasVerificationMethod.Otp, state.revision)
            assertFalse(session.state.value.verificationCodeSent)
            session.selectVerification(CasVerificationMethod.Email, state.revision)
            session.submitVerification("123456", state.revision)
            assertEquals(WebVpnStage.Connected, session.state.value.stage)
            assertTrue(session.state.value.verificationMethods.isEmpty())
        } finally {
            session.close()
        }
    }

    @Test
    fun acceptedCodeIsNotRequestedAgainWhenGatewayReturnsToVerification() = runTest {
        val fixture = GatewayFixture(repeatVerification = true)
        val session = WebVpnSession(MemoryVpnPersistence(), fixture.router, fixture.engine())
        try {
            session.begin("demo-user", "fixture")
            assertEquals(WebVpnStage.Verification, session.state.value.stage)
            session.submitVerification("123456")
            assertTrue(fixture.otpAccepted)
            assertEquals(WebVpnStage.Failed, session.state.value.stage)
            assertNull(session.state.value.verificationMethod)
            assertFailsWith<WebVpnLoginRequiredException> { session.submitVerification("123456") }
        } finally {
            session.close()
        }
    }

    @Test
    fun threeRejectedGatewayCodesEndTheChallenge() = runTest {
        val fixture = GatewayFixture()
        val session = WebVpnSession(MemoryVpnPersistence(), fixture.router, fixture.engine())
        try {
            session.begin("demo-user", "fixture")
            repeat(3) { session.submitVerification("000000") }
            assertEquals(WebVpnStage.Failed, session.state.value.stage)
            assertNull(session.state.value.verificationMethod)
            session.begin("demo-user", "fixture")
            session.submitVerification("123456")
            assertEquals(WebVpnStage.Connected, session.state.value.stage)
        } finally {
            session.close()
        }
    }

    @Test
    fun supportsCaptchaBeforeOtpAndClearsCancelledChallenges() = runTest {
        val fixture = GatewayFixture(captcha = true)
        val persistence = MemoryVpnPersistence()
        val session = WebVpnSession(persistence, fixture.router, fixture.engine())
        try {
            session.begin("demo-user", "fake-password")
            assertEquals(WebVpnStage.Captcha, session.state.value.stage)
            val first = assertNotNull(session.state.value.captcha)
            session.refreshCaptcha(session.state.value.revision)
            assertNotSame(first, session.state.value.captcha)
            assertFalse(fixture.passwordSubmitted)
            session.submitCaptcha("abcd")
            assertEquals(WebVpnStage.Verification, session.state.value.stage)
            session.cancelChallenge()
            assertEquals(WebVpnStage.Disconnected, session.state.value.stage)
            assertTrue(session.cookies.snapshot().isEmpty())
            assertNull(persistence.account)
            session.begin("demo-user", "fake-password")
            assertEquals(WebVpnStage.Captcha, session.state.value.stage)
            session.setPolicy(ConnectionPolicy.Direct)
            assertEquals(WebVpnStage.Disconnected, session.state.value.stage)
            assertFailsWith<IllegalStateException> { session.submitCaptcha("abcd") }
        } finally {
            session.close()
        }
    }

    @Test
    fun forcedDirectDoesNotFallbackAndExpiredGatewayRequiresUserAuthentication() = runTest {
        val persistence = MemoryVpnPersistence()
        val fixture = GatewayFixture()
        val session = WebVpnSession(persistence, fixture.router, fixture.engine())
        try {
            session.setPolicy(ConnectionPolicy.Direct)
            assertNull(session.fallback(NetworkService.Academic))
            session.setPolicy(ConnectionPolicy.Proxy)
            assertFailsWith<WebVpnLoginRequiredException> { session.connection(NetworkService.Academic) }
            assertFalse(fixture.passwordSubmitted)
        } finally {
            session.close()
        }
    }
}

internal class MemoryVpnPersistence : WebVpnPersistence {
    var selectedPolicy = ConnectionPolicy.Automatic
    var account: String? = null
    var cookies: String? = null
    override suspend fun load() = SavedWebVpnConnection(selectedPolicy, account, cookies)
    override suspend fun policy(value: ConnectionPolicy) {
        selectedPolicy = value
    }

    override suspend fun save(account: String, cookies: String) {
        this.account = account; this.cookies = cookies
    }

    override suspend fun forget(account: String?, requireRemoval: Boolean) {
        if (account == this.account) {
            this.account = null; cookies = null
        }
    }
}

internal class GatewayFixture(
    private val captcha: Boolean = false,
    private val expectedUserId: String = "demo-user",
    private val useCasBridge: Boolean = false,
    private val offerChoices: Boolean = false,
    private val repeatVerification: Boolean = false,
    private val verificationMethod: CasVerificationMethod = CasVerificationMethod.Otp,
) {
    val router = WebVpnUrlRouter()
    var passwordSubmitted = false
    var otpAccepted = false
    var deliveryResponse = """{"res":"success"}"""
    val formServices = mutableListOf<String?>()
    fun engine(dispatcher: CoroutineDispatcher? = null) = MockEngine(MockEngineConfig().apply {
        this.dispatcher = dispatcher
        addHandler { request -> handleRequest(request) }
    })

    private suspend fun MockRequestHandleScope.handleRequest(request: HttpRequestData): HttpResponseData {
        assertEquals(router.gateway.host, request.url.host, "认证链不能跳回直连地址")
        val logical = router.original(request.url)
        val path = logical.encodedPath
        val html = headersOf(HttpHeaders.ContentType, "text/html;charset=UTF-8")
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        return when {
            path == "/rump_frontend/login/" && useCasBridge -> {
                val cas = router.route(Url("http://authserver.gdufe.edu.cn/authserver/login"), ConnectionMode.WebVpn)
                val bridge = URLBuilder(router.origin).apply {
                    encodedPath = "/frontend_static/frontend/login/cas_login.html"
                    parameters.append("url", cas.toString())
                }.build()
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, bridge.toString()))
            }

            path == "/frontend_static/frontend/login/cas_login.html" && useCasBridge -> respond(
                """<html><a id="url" href="">统一认证中心跳转中</a></html>""",
                headers = html,
            )

            path == "/rump_frontend/login/" -> respond(
                """<html><a id="url" href="http://authserver.gdufe.edu.cn/authserver/login?service=${router.callback}">登录</a></html>""",
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("text/html"),
                    HttpHeaders.SetCookie to listOf("my_vpn_ticket=preauth; Domain=.gdufe.edu.cn; Path=/; Secure; HttpOnly")
                )
            )

            path == "/authserver/login" && request.method == HttpMethod.Get && !otpAccepted -> respond(
                """
                <form id="pwdFromId" action="/authserver/login">
                <input type="hidden" name="execution" id="execution" value="e1s1">
                <input type="hidden" id="pwdEncryptSalt" value="0123456789abcdef">
                <input type="hidden" name="_eventId" value="submit"></form>
            """, headers = html
            )

            path == "/authserver/checkNeedCaptcha.htl" -> respond(
                """{"isNeed":$captcha}""",
                headers = json
            )

            path == "/authserver/getCaptcha.htl" -> respond(
                byteArrayOf(1, 2, 3),
                headers = headersOf(HttpHeaders.ContentType, "image/png")
            )

            path == "/authserver/login" && request.method == HttpMethod.Post -> {
                passwordSubmitted = true
                assertEquals(router.origin, request.headers[HttpHeaders.Origin])
                assertEquals(listOf(router.callback), request.url.parameters.getAll("service"))
                val fields = parseQueryString(
                    (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                )
                assertEquals(expectedUserId, fields["username"])
                assertTrue(fields["password"].orEmpty().length > 80)
                if (captcha) assertEquals("abcd", fields["captcha"])
                formServices += request.url.parameters["service"]
                respond(
                    "",
                    HttpStatusCode.Found,
                    headersOf(HttpHeaders.Location, "/authserver/reAuthCheck/reAuth")
                )
            }

            path == "/authserver/reAuthCheck/reAuth" && offerChoices -> respond(
                """<script>var reAuthParams = {"service":"${router.callback}","reAuthUserId":"fixture-user"};</script>
                   <a href="?reAuthType=10">OTP</a><a href="?reAuthType=11">Email</a>""",
                headers = html,
            )

            path == "/authserver/reAuthCheck/reAuth" && verificationMethod != CasVerificationMethod.Otp -> respond(
                """<script>var reAuthParams = {"reAuthType":"${verificationMethod.type}","service":"${router.callback}","reAuthUserId":"fixture-user"};</script>""",
                headers = html,
            )

            path == "/authserver/reAuthCheck/reAuth" -> respond(
                "<html><input name=otpCode>reAuthSubmit</html>",
                headers = html
            )

            path == "/authserver/dynamicCode/getDynamicCodeByReauth.do" -> {
                val fields = parseQueryString(
                    (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                )
                assertEquals(verificationMethod.deliveryType, fields["authCodeTypeName"])
                assertEquals("fixture-user", fields["userName"])
                respond(deliveryResponse, headers = json)
            }

            path == "/authserver/reAuthCheck/reAuthSubmit.do" -> {
                val fields = parseQueryString(
                    (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                )
                assertEquals(router.origin, request.headers[HttpHeaders.Origin])
                val referer = Url(assertNotNull(request.headers[HttpHeaders.Referrer]))
                assertTrue(router.isGateway(referer))
                assertEquals("/authserver/login", router.original(referer).encodedPath)
                assertEquals(listOf(router.callback), fields.getAll("service"))
                formServices += fields["service"]
                assertEquals(verificationMethod.type, fields["reAuthType"])
                val otp = verificationMethod == CasVerificationMethod.Otp
                assertEquals("", fields[if (otp) "dynamicCode" else "otpCode"])
                otpAccepted = fields[if (otp) "otpCode" else "dynamicCode"] == "123456"
                respond(
                    when {
                        !otpAccepted -> """{"code":"failed","msg":"invalid"}"""
                        offerChoices -> """{"msg":"认证成功"}"""
                        else -> """{"code":"reAuth_success","msg":"ok"}"""
                    },
                    headers = json
                )
            }

            path == "/authserver/login" && otpAccepted && repeatVerification -> respond(
                "<html><input name=otpCode>reAuthSubmit</html>", headers = html,
            )

            path == "/authserver/login" && otpAccepted -> respond(
                "", HttpStatusCode.Found,
                headersOf(HttpHeaders.Location, "${router.callback}?ticket=FAKE-TICKET")
            )

            path == "/rump_frontend/loginFromCas/" -> respond(
                "<html>ok</html>", headers = headersOf(
                    HttpHeaders.ContentType to listOf("text/html"),
                    HttpHeaders.SetCookie to listOf("my_vpn_ticket=authenticated; Domain=.gdufe.edu.cn; Path=/; Secure; HttpOnly")
                )
            )

            path == "/rump_frontend/getHomeParam/" -> respond(
                if (request.headers[HttpHeaders.Cookie].orEmpty()
                        .contains("my_vpn_ticket=authenticated")
                )
                    """{"code":0}""" else """{"code":11}""", headers = json
            )

            else -> error("Unexpected fixture route: $path")
        }
    }
}
