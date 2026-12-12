package com.chow.pomegranate.service.campuscard

import com.chow.pomegranate.network.CasCodeDelivery
import com.chow.pomegranate.network.CasVerificationMethod
import com.chow.pomegranate.network.MemoryVpnPersistence
import com.chow.pomegranate.network.WebVpnSession
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 用虚构账号和本地响应运行两份 Python 脚本，记录 requests 准备发送的请求。 */
class CampusCardScriptTest {
    @Test
    fun finalTicketMatchesPythonRequests() = runTest {
        checkFlow(redirectToHome = false)
    }

    @Test
    fun ticketFromHistoryMatchesPythonRequests() = runTest {
        checkFlow(redirectToHome = true)
    }

    @Test
    fun passwordOnlyMatchesPythonRequests() = runTest {
        checkFlow(redirectToHome = false, passwordOnly = true)
    }

    @Test
    fun existingGatewaySessionDoesNotAddRequestsToDirectLogin() = runTest {
        checkFlow(redirectToHome = false, hasGatewaySession = true)
    }

    @Test
    fun urlWeChatAndPageEmailOfferBothMethodsAndUseThePythonServiceFallback() = runTest {
        checkFlow(redirectToHome = false, mixedMethods = true)
    }

    private suspend fun checkFlow(
        redirectToHome: Boolean,
        passwordOnly: Boolean = false,
        hasGatewaySession: Boolean = false,
        mixedMethods: Boolean = false,
    ) {
        val service = "https%3A%2F%2Fcardsp.gdufe.edu.cn%2Fberserker-auth%2Fcas%2Flogin%2Fwisedu" +
            "%3FtargetUrl%3Dhttps%3A%2F%2Fcardsp.gdufe.edu.cn%2Fplat%2F%3Fname%3DloginTransit"
        val login = "https://authserver.gdufe.edu.cn/authserver/login?service=$service"
        val verificationService = if (mixedMethods) {
            "https%3A%2F%2Fsec.gdufe.edu.cn%2Frump_frontend%2FloginFromCas%2F"
        } else service
        val verificationPath = "/authserver/reAuthCheck/reAuthUI.do" + if (mixedMethods) "?reAuthType=4" else ""
        val ticket = if (redirectToHome) "ST-test" else "card%2B%2F%3D"
        val casOrigin = "https://authserver.gdufe.edu.cn"
        val callback = "https://cardsp.gdufe.edu.cn/berserker-auth/cas/login/wisedu" +
            "?targetUrl=https://cardsp.gdufe.edu.cn/plat/?name=loginTransit&ticket=ST-test"
        val expected = if (passwordOnly) listOf(
            Step(
                "GET", login,
                response = """<form id="pwdFromId"><input id="pwdEncryptSalt" value="0123456789abcdef">
                    <div id="captchaDiv" class="hide"></div></form>""",
            ),
            Step(
                "POST", login,
                body = "username=user%2B1&password=MASK&_eventId=submit&cllt=userNameLogin&dllt=generalLogin&captcha=",
                referer = login,
                origin = casOrigin,
                contentType = "application/x-www-form-urlencoded",
                redirect = true,
                response = callback,
            ),
        ) else listOf(
            Step(
                "GET", login,
                response = "<form id=\"pwdFromId\" action=\"/ignore\"><input type=\"hidden\" id=\"pwdEncryptSalt\" value=\"0123456789abcdef\"><input type=\"hidden\" name=\"execution\" value=\"e1s1\"><input type=\"hidden\" disabled name=\"extra\" value=\"a+b /~*\"><input type=\"hidden\" name=\"passwordText\" value=\"skip\"><div id=\"captchaDiv\"></div></form>",
            ),
            Step(
                "GET", "https://authserver.gdufe.edu.cn/authserver/getCaptcha.htl",
                referer = login,
                response = "png",
            ),
            Step(
                "POST", login,
                body = "execution=e1s1&extra=a%2Bb+%2F~%2A&username=user%2B1&password=MASK&_eventId=submit&cllt=userNameLogin&dllt=generalLogin&captcha=abcd",
                referer = login,
                origin = "https://authserver.gdufe.edu.cn",
                contentType = "application/x-www-form-urlencoded",
                redirect = true,
                response = verificationPath,
            ),
            Step(
                "GET", "$casOrigin$verificationPath",
                referer = login,
                origin = "https://authserver.gdufe.edu.cn",
                response = if (mixedMethods) {
                    """<script>var reAuthParams = {"reAuthUserId":"u+1"};</script><a href="?reAuthType=11">Email</a>"""
                } else {
                    """<script>var reAuthParams = {"reAuthType": 11, "reAuthUserId": "u+1", "service": "$CAMPUS_CARD_LOGIN"};</script>"""
                },
            ),
            Step(
                "POST", "https://authserver.gdufe.edu.cn/authserver/dynamicCode/getDynamicCodeByReauth.do",
                body = "userName=u%2B1&authCodeTypeName=reAuthEmailDynamicCodeType",
                referer = "https://authserver.gdufe.edu.cn/authserver/login",
                origin = "https://authserver.gdufe.edu.cn",
                contentType = "application/x-www-form-urlencoded",
                response = if (mixedMethods) "text response" else """{"res":"success"}""",
            ),
            Step(
                "POST", "https://authserver.gdufe.edu.cn/authserver/reAuthCheck/reAuthSubmit.do",
                body = "service=$verificationService&reAuthType=11&isMultifactor=true&isMutifactor=true&password=&dynamicCode=012345&uuid=&answer1=&answer2=&otpCode=&skipTmpReAuth=true",
                referer = "https://authserver.gdufe.edu.cn/authserver/login",
                origin = "https://authserver.gdufe.edu.cn",
                contentType = "application/x-www-form-urlencoded",
                response = if (mixedMethods) """{"code":"project_success_200"}""" else """{"code":"reAuth_success"}""",
            ),
            Step(
                "GET", "$casOrigin/authserver/login?service=$verificationService",
                redirect = true,
                response = callback,
            ),
        )
        val requests = expected + listOfNotNull(
            Step(
                "GET", callback,
                referer = login.takeIf { passwordOnly },
                origin = casOrigin.takeIf { passwordOnly },
                redirect = true,
                response = "https://cardsp.gdufe.edu.cn/plat/?name=loginTransit&ticket=card%2B%2F%3D",
            ),
            Step(
                "GET", "https://cardsp.gdufe.edu.cn/plat/?name=loginTransit&ticket=card%2B%2F%3D",
                referer = login.takeIf { passwordOnly },
                origin = casOrigin.takeIf { passwordOnly },
                response = if (redirectToHome) "/plat/shouyeUser" else "home",
                redirect = redirectToHome,
            ),
            if (!redirectToHome) null else Step(
                "GET", "https://cardsp.gdufe.edu.cn/plat/shouyeUser",
                response = "home",
            ),
            Step(
                "POST", "https://cardsp.gdufe.edu.cn/berserker-auth/oauth/token",
                body = "username=$ticket&password=$ticket&grant_type=password&scope=all&loginFrom=app&logintype=sso&device_token=h5",
                authorization = "Basic bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm06bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm1fc2VjcmV0",
                contentType = "application/x-www-form-urlencoded",
                response = "{\"access_token\":\"fixture-token\"}",
            ),
            Step(
                "GET", "https://cardsp.gdufe.edu.cn/berserker-base/user",
                auth = "bearer fixture-token",
                response = "{\"data\":{\"id\":\"fixture\"}}",
            ),
        )
        var index = 0
        val persistence = MemoryVpnPersistence().apply { if (hasGatewaySession) account = "user+1" }
        val vpn = WebVpnSession(persistence, engine = MockEngine { respond("""{"code":0}""") })
        val client = CampusCardClient(vpn, MockEngine { request ->
            assertTrue(!vpn.router.isGateway(request.url))
            val step = requests[index++]
            assertEquals(step.method, request.method.value)
            assertEquals(step.url, request.url.toString())
            val raw = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
            // AES 每次使用新的随机前缀和 IV，密文本身另有固定向量测试。
            val body = if (step.url == login && step.method == "POST") raw.replace(Regex("password=[^&]+"), "password=MASK") else raw
            assertEquals(step.body, body)
            assertEquals(step.referer, request.headers[HttpHeaders.Referrer])
            assertEquals(step.origin, request.headers[HttpHeaders.Origin])
            assertEquals(step.authorization, request.headers[HttpHeaders.Authorization])
            assertEquals(step.auth, request.headers["synjones-auth"])
            assertEquals(step.contentType, request.body.contentType?.toString())
            assertEquals("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", request.headers[HttpHeaders.UserAgent])
            assertEquals("text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8", request.headers[HttpHeaders.Accept])
            assertEquals("zh-CN,zh;q=0.9", request.headers[HttpHeaders.AcceptLanguage])
            val cookies = request.headers[HttpHeaders.Cookie]?.split("; ")?.toSet().orEmpty()
            if (index == 1) {
                assertTrue(cookies.isEmpty())
                return@MockEngine respond(
                    step.response,
                    headers = headersOf(HttpHeaders.SetCookie, listOf(
                        "JSESSIONID=first; Path=/authserver; HttpOnly; Secure",
                        "route=node; Path=/authserver; Secure",
                    )),
                )
            }
            if (step.url.startsWith(casOrigin)) {
                val session = if (!passwordOnly && index == 7) "verified" else "first"
                assertTrue("JSESSIONID=$session" in cookies && "route=node" in cookies)
                assertEquals(1, cookies.count { it.startsWith("JSESSIONID=") })
                if (session == "verified") assertTrue("CASTGC=TGT-a+/==" in cookies)
            } else {
                assertTrue(cookies.isEmpty())
            }
            when {
                step.url.endsWith("/reAuthSubmit.do") -> respond(
                    step.response,
                    headers = headersOf(HttpHeaders.SetCookie, listOf(
                        "JSESSIONID=verified; Path=/authserver; HttpOnly; Secure",
                        "CASTGC=TGT-a+/==; Path=/authserver; Secure",
                    )),
                )
                step.response == "png" -> respond(step.response.encodeToByteArray(), headers = headersOf(HttpHeaders.ContentType, "image/png"))
                step.redirect -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, step.response))
                else -> respond(step.response)
            }
        })
        try {
            assertEquals(CampusCardLogin.Credentials, client.authorize())
            assertEquals(0, index)
            val result = client.signIn("user+1", "fixture")
            if (passwordOnly) {
                assertEquals(CampusCardLogin.Ready, result)
            } else {
                assertTrue(result is CampusCardLogin.Captcha)
                val stage = client.submitPassword("abcd")
                if (mixedMethods) {
                    val options = listOf(CasVerificationMethod.WeChat, CasVerificationMethod.Email)
                    assertEquals(CampusCardLogin.Verification(null, options), stage)
                    assertEquals(
                        CampusCardLogin.Verification(CasVerificationMethod.Email, options),
                        client.selectVerification(CasVerificationMethod.Email),
                    )
                } else {
                    assertEquals(CampusCardLogin.Verification(CasVerificationMethod.Email), stage)
                }
                val delivery = client.sendVerificationCode()
                if (mixedMethods) assertEquals(CasCodeDelivery.Unconfirmed, delivery)
                else assertEquals(CasCodeDelivery.Accepted(null), delivery)
                assertEquals(CampusCardLogin.Ready, client.submitVerification("012345"))
            }
            assertEquals(requests.size, index)
        } finally {
            client.close()
            vpn.close()
        }
    }

    private class Step(
        val method: String,
        val url: String,
        val response: String,
        val redirect: Boolean = false,
        val body: String = "",
        val referer: String? = null,
        val origin: String? = null,
        val authorization: String? = null,
        val auth: String? = null,
        val contentType: String? = null,
    )
}
