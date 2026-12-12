package com.chow.pomegranate.network

import io.ktor.http.Url
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CasVerificationTest {
    @Test
    fun securityQuestionUsesAnswerOnly() {
        val url = Url("https://authserver.gdufe.edu.cn/authserver/reAuthCheck/reAuthUI.do")
        val html = """<script>var reAuthParams = {"reAuthType":"7"};</script>"""
        val question = assertNotNull(CasVerification.parse(url, html, "service", "fixture"))
        assertNull(question.deliveryFields())
        val fields = question.submissionFields("答案")
        assertEquals("答案", fields["answer1"])
        assertEquals("", fields["dynamicCode"])
        assertEquals("", fields["otpCode"])
    }

    @Test
    fun formBodiesMatchThePythonClientForAllSupportedMethods() {
        val service = "https://cardsp.gdufe.edu.cn/plat/?name=loginTransit&from=mail"
        val encoded = "https%3A%2F%2Fcardsp.gdufe.edu.cn%2Fplat%2F%3Fname%3DloginTransit%26from%3Dmail"
        for (method in CasVerificationMethod.entries) {
            val verification = CasVerification(method, service, "user+1")
            val fields = verification.submissionFields("012345")
            val answer = if (method.type == "7") "012345" else ""
            val otp = if (method.type == "10") "012345" else ""
            val dynamic = if (method.type in setOf("7", "10")) "" else "012345"
            val expected = "service=$encoded&reAuthType=${method.type}&isMultifactor=true&isMutifactor=true" +
                "&password=&dynamicCode=$dynamic&uuid=&answer1=$answer&answer2=&otpCode=$otp&skipTmpReAuth=true"
            assertEquals(expected, encodedForm(fields).text)
            val delivery = verification.deliveryFields()
            if (dynamic.isEmpty()) assertNull(delivery) else assertEquals(
                "userName=user%2B1&authCodeTypeName=${method.deliveryType}",
                encodedForm(assertNotNull(delivery)).text,
            )
        }
    }

    @Test
    fun bothFlowsReadTheSameCasResponses() {
        assertEquals(true, casCaptchaRequired("""{"isNeed":"1"}"""))
        assertEquals(false, casCaptchaRequired("""{"isNeed":false}"""))
        assertNull(casCaptchaRequired("<html>error</html>"))
        assertEquals(true, casVerificationSucceeded("reAuth_success"))
        assertNull(casVerificationSucceeded("{}"))
        assertEquals(false, casVerificationSucceeded("""{"code":"403","msg":"验证成功"}"""))
        assertEquals(false, casVerificationSucceeded("""{"success":false,"code":"reAuth_success"}"""))
        assertEquals(true, casVerificationSucceeded("""{"msg":"验证成功"}"""))
        assertEquals(false, casVerificationSucceeded("""{"code":"reAuth_failed","msg":"验证成功"}"""))
        assertEquals(false, casVerificationSucceeded("""{"msg":"认证未成功"}"""))
        assertNull(casVerificationSucceeded("<html>认证成功</html>"))
    }

    @Test
    fun onlyOffersMethodsIdentifiedOnTheServerPage() {
        val url = Url("https://authserver.gdufe.edu.cn/authserver/reAuthCheck/reAuthUI.do")
        fun methods(html: String) = CasVerification.options(url, html, "service", "fixture")
            .map { it.method }

        assertNull(CasChallenge.fromPage(url, "<h1>多因子认证</h1>", "service", "fixture"))
        assertEquals(emptyList(), methods("""<a aria-disabled="true" href="?reAuthType=3">SMS</a>
            <input name="otpCode" disabled><input name="reAuthType" value="11" disabled>"""))
        assertEquals(emptyList(), methods("""<script>var reAuthParams = {"reAuthType":"2"};</script>"""))
        assertEquals(listOf(CasVerificationMethod.Email), methods("""<script>const url = 'next?reAuthType=11';</script>"""))
    }

    @Test
    fun allowsManualChoiceForAnUnspecifiedChallengeWithoutOverridingDisabledMethods() {
        val url = Url("https://authserver.gdufe.edu.cn/authserver/reAuthCheck/reAuthUI.do")
        val config = """<script>var reAuthParams = {"reAuthType":"","service":"callback"};</script>"""
        val challenge = assertNotNull(CasChallenge.fromPage(url, config, "default", "student"))
        assertNull(challenge.selected)
        assertTrue(challenge.select(CasVerificationMethod.Email))
        assertEquals("student", challenge.selected?.deliveryFields()?.get("userName"))
        assertEquals("callback", challenge.service)
        val disabled = config + """<input name="reAuthType" value="11" disabled>"""
        assertNull(CasChallenge.fromPage(url, disabled, "default", "student"))
    }

    @Test
    fun requiredMethodOverridesChoicesAndCannotBeSwitched() {
        val url = Url("https://authserver.gdufe.edu.cn/authserver/reAuthCheck/reAuthUI.do?reAuthType=3")
        val page = """<a href="?reAuthType=10">OTP</a><a href="?reAuthType=11">Email</a>"""
        val challenge = assertNotNull(CasChallenge.fromPage(url, page, "service", "fixture"))
        assertEquals(listOf(CasVerificationMethod.Sms), challenge.methods)
        assertEquals(false, challenge.select(CasVerificationMethod.Email))
        assertEquals(CasVerificationMethod.Sms, challenge.selected?.method)
    }

    @Test
    fun usesTheExplicitMethodEvenWhenThePageAlsoIncludesAnOtpInput() {
        val url = Url("https://authserver.gdufe.edu.cn/authserver/reAuthCheck/reAuthUI.do")
        val deliveredMethods = mapOf(
            "3" to "reAuthDynamicCodeType",
            "4" to "reAuthWChatDynamicCodeType",
            "5" to "reAuthCpdailyDynamicCodeType",
            "11" to "reAuthEmailDynamicCodeType",
            "12" to "reAuthDingTalkDynamicCodeType",
            "13" to "reAuthWeLinkDynamicCodeType",
        )
        for ((method, deliveryType) in deliveredMethods) {
            val html = """<script>var reAuthParams = {"reAuthType":"$method","service":"fixture-service","reAuthUserId":"fixture-user"};</script>
                <input name="otpCode">"""
            val challenge = assertNotNull(CasVerification.parse(url, html, "default", "default-user"))
            assertEquals(mapOf("authCodeTypeName" to deliveryType, "userName" to "fixture-user"), challenge.deliveryFields())
            val fields = challenge.submissionFields("012345")
            assertEquals(method, fields["reAuthType"])
            assertEquals("fixture-service", fields["service"])
            assertEquals("012345", fields["dynamicCode"])
            assertEquals("", fields["otpCode"])
            assertEquals("true", fields["isMultifactor"])
            assertEquals("true", fields["isMutifactor"])
            assertEquals("true", fields["skipTmpReAuth"])
        }
    }

    @Test
    fun requiresAnOtpSignalAndRejectsExplicitlyUnsupportedMethods() {
        val url = Url("https://authserver.gdufe.edu.cn/authserver/reAuthCheck/reAuthUI.do")
        assertNull(CasVerification.parse(url, "reAuthSubmit", "default", "fixture-user"))
        val unsupported = """<script>var reAuthParams = {"reAuthType":"2"};</script><input name="otpCode">"""
        assertNull(CasVerification.parse(url, unsupported, "default", "fixture-user"))
        val otp = assertNotNull(CasVerification.parse(url, """<input name="otpCode">""", "default", "fixture-user"))
        assertEquals(CasVerificationMethod.Otp, otp.method)
        assertNull(otp.deliveryFields())
        assertTrue(otp.accepts("012345"))
        assertEquals("012345", otp.submissionFields("012345")["otpCode"])
    }
}
