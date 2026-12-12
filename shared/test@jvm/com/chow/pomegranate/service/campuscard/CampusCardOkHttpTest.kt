package com.chow.pomegranate.service.campuscard

import com.chow.pomegranate.network.CasCodeDelivery
import com.chow.pomegranate.network.CasVerificationMethod
import com.chow.pomegranate.network.MemoryVpnPersistence
import com.chow.pomegranate.network.WebVpnSession
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.test.runTest
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CampusCardOkHttpTest {
    // 同一组模拟响应先走 Python request_code，再走 Android 的 OkHttp。
    @Test
    fun weChatSendAfterEmailResendUsesTheNewPageAndUpdatedCookies() = runTest {
        val origin = "https://authserver.gdufe.edu.cn"
        val sendUrl = "$origin/authserver/dynamicCode/getDynamicCodeByReauth.do"
        var calls = 0
        val deliveries = mutableListOf<Pair<okhttp3.Request, String>>()
        val engine = OkHttp.create {
            addInterceptor { chain ->
                val request = chain.request()
                if (request.url.toString() == sendUrl) {
                    deliveries += request to Buffer().apply { checkNotNull(request.body).writeTo(this) }.readUtf8()
                }
                val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                fun cookies(vararg pairs: String) {
                    for (pair in pairs) response.addHeader("Set-Cookie", "$pair; Path=/authserver; Secure")
                }
                fun redirect(): String {
                    response.code(302).header("Location", "/authserver/reAuthCheck/reAuthUI.do")
                    return ""
                }
                val body = when (++calls) {
                    1 -> {
                        cookies("JSESSIONID=one", "route=a")
                        CARD_PASSWORD_PAGE
                    }
                    2 -> {
                        cookies("CASTGC=tgt", "first=1", "second=2")
                        redirect()
                    }
                    3 -> """var reAuthParams = {"reAuthType":11,"service":"$CAMPUS_CARD_LOGIN","reAuthUserId":"mail+id"};"""
                    4 -> """{"res":"success"}"""
                    5 -> """{"res":"fail"}"""
                    6 -> """{"code":"reAuth_success"}"""
                    7 -> {
                        cookies("route=b", "first=3")
                        redirect()
                    }
                    8 -> """var reAuthParams = {"reAuthType":4,"service":"$CAMPUS_CARD_LOGIN","reAuthUserId":"wc+id"};"""
                    9 -> """{"res":"wechat_success"}"""
                    else -> error("Unexpected request")
                }
                response.body(body.toResponseBody()).build()
            }
        }
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val card = CampusCardClient(vpn, engine)
        try {
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.Email), card.signIn("fixture", "fixture"))
            assertEquals(CasCodeDelivery.Accepted(null), card.sendVerificationCode())
            assertEquals(CasCodeDelivery.Rejected(null), card.sendVerificationCode())
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.WeChat), card.submitVerification("123456"))
            assertEquals(CasCodeDelivery.Accepted(null), card.sendVerificationCode())
            assertEquals(9, calls)
            val email = "userName=mail%2Bid&authCodeTypeName=reAuthEmailDynamicCodeType"
            assertEquals(listOf(email, email, "userName=wc%2Bid&authCodeTypeName=reAuthWChatDynamicCodeType"), deliveries.map { it.second })
            val request = deliveries.last().first
            assertEquals("POST", request.method)
            assertEquals(listOf(origin), request.headers("Origin"))
            assertEquals(listOf("$origin/authserver/login"), request.headers("Referer"))
            assertEquals("application/x-www-form-urlencoded", request.body?.contentType().toString())
            assertEquals("CASTGC=tgt; JSESSIONID=one; first=3; route=b; second=2", request.headers("Cookie").single())
        } finally {
            card.close()
            engine.close()
            vpn.close()
        }
    }

    @Test
    fun emailDeliveryUsesTheChallengeSessionAndPythonFormWithoutAutomaticResends() = runTest {
        var calls = 0
        val engine = OkHttp.create {
            addInterceptor { chain ->
                val request = chain.request()
                val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                val body = when (++calls) {
                    1 -> {
                        response.addHeader("Set-Cookie", "JSESSIONID=start; Path=/authserver; Secure")
                        CARD_PASSWORD_PAGE
                    }
                    2 -> {
                        response.addHeader("Set-Cookie", "JSESSIONID=\"mail\"; Path=/authserver; Secure; HttpOnly")
                        response.addHeader("Set-Cookie", "route=node; Path=/authserver; Secure")
                        """<script>var reAuthParams = {"reAuthType":11,"reAuthUserId":"u+1"};</script>"""
                    }
                    3, 4, 5 -> {
                        val origin = "https://authserver.gdufe.edu.cn"
                        assertEquals("POST", request.method)
                        assertEquals("$origin/authserver/dynamicCode/getDynamicCodeByReauth.do", request.url.toString())
                        assertEquals(listOf("JSESSIONID=mail; route=node"), request.headers("Cookie"))
                        assertEquals(listOf("$origin/authserver/login"), request.headers("Referer"))
                        assertEquals(listOf(origin), request.headers("Origin"))
                        val data = checkNotNull(request.body)
                        assertEquals("application/x-www-form-urlencoded", data.contentType().toString())
                        assertEquals(
                            "userName=u%2B1&authCodeTypeName=reAuthEmailDynamicCodeType",
                            Buffer().apply { data.writeTo(this) }.readUtf8(),
                        )
                        when (calls) {
                            3 -> throw IOException("fixture offline")
                            4 -> CARD_PASSWORD_PAGE
                            else -> """{"res":"success"}"""
                        }
                    }
                    else -> error("Unexpected request")
                }
                response.body(body.toResponseBody()).build()
            }
        }
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val card = CampusCardClient(vpn, engine)
        try {
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.Email), card.signIn("user", "fixture"))
            assertEquals(2, calls)
            assertEquals(CasCodeDelivery.Rejected(null), card.sendVerificationCode())
            assertEquals(CasCodeDelivery.Unconfirmed, card.sendVerificationCode())
            assertEquals(CasCodeDelivery.Accepted(null), card.sendVerificationCode())
            assertEquals(5, calls)
        } finally {
            card.close()
            engine.close()
            vpn.close()
        }
    }

    @Test
    fun verificationAndRedirectsUseCookieValuesParsedByKtor() = runTest {
        val sent = mutableListOf<String?>()
        val engine = OkHttp.create {
            // 在 OkHttp 内拦截全部请求。只使用虚构响应，不连接学校服务器。
            addInterceptor { chain ->
                val request = chain.request()
                sent += request.header("Cookie")
                val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                val body = when (sent.size) {
                    1 -> {
                        response.addHeader("Set-Cookie", "JSESSIONID=\"start\"; Path=/authserver; Secure; HttpOnly")
                        CARD_PASSWORD_PAGE
                    }
                    2 -> """<script>var reAuthParams = {"reAuthType":11,"service":"$CAMPUS_CARD_LOGIN"};</script>"""
                    3 -> {
                        response.addHeader("Set-Cookie", "JSESSIONID=\"mail\"; Path=/authserver; Secure")
                        """{"code":"reAuth_success"}"""
                    }
                    4 -> """<script>var reAuthParams = {"reAuthType":4,"service":"$CAMPUS_CARD_LOGIN"};</script>"""
                    5 -> {
                        response.addHeader("Set-Cookie", "JSESSIONID=\"verified\"; Path=/authserver; Secure")
                        response.addHeader("Set-Cookie", "CASTGC=\"TGT-a+/==\"; Path=/authserver; Secure; HttpOnly")
                        """{"code":"reAuth_success"}"""
                    }
                    6 -> {
                        response.code(302).header("Location", "${CAMPUS_CARD_PORTAL}?ticket=fixture")
                        ""
                    }
                    7 -> "home"
                    8 -> """{"access_token":"fixture"}"""
                    9 -> """{"data":{"id":"user"}}"""
                    else -> error("Unexpected request")
                }
                response.body(body.toResponseBody()).build()
            }
        }
        val vpn = WebVpnSession(MemoryVpnPersistence())
        val card = CampusCardClient(vpn, engine)
        try {
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.Email), card.signIn("user", "fixture"))
            assertEquals(CampusCardLogin.Verification(CasVerificationMethod.WeChat), card.submitVerification("111111"))
            assertEquals(CampusCardLogin.Ready, card.submitVerification("222222"))
            assertNull(sent.first())
            assertEquals("JSESSIONID=start", sent[1])
            assertEquals("JSESSIONID=mail", sent[3])
            assertEquals(setOf("CASTGC=TGT-a+/==", "JSESSIONID=verified"), sent[5]?.split("; ")?.toSet())
            assertTrue(sent.drop(6).all { it == null })
        } finally {
            card.close()
            engine.close()
            vpn.close()
        }
    }
}
