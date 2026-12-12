package com.chow.pomegranate.service.campuscard

import com.chow.pomegranate.network.CasCodeDelivery
import com.chow.pomegranate.network.CasVerificationMethod
import io.ktor.http.Url
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CampusCardCasTest {
    private val callback = "https://sec.gdufe.edu.cn/rump_frontend/loginFromCas/"
    private val url = Url("https://authserver.gdufe.edu.cn/authserver/reAuthCheck/reAuthUI.do")

    @Test
    fun configuredTypeWinsWhileUrlAloneIsOnlyACandidate() {
        val weChatUrl = Url("$url?reAuthType=4&service=ignored")
        val links = """<a href="?reAuthType=11">Email</a><a href="?reAuthType=4">WeChat</a>"""
        val page = """<script>var reAuthParams = {"reAuthType":"11","service":"$CAMPUS_CARD_LOGIN"};</script>"""
        val configured = CampusCardCas.challenge(weChatUrl, page + links, "fixture", callback)
        assertEquals(CasVerificationMethod.Email, configured.selected?.method)
        assertEquals(CAMPUS_CARD_LOGIN, configured.service)
        val choices = CampusCardCas.challenge(weChatUrl, links, "fixture", callback)
        assertNull(choices.selected)
        assertEquals(listOf(CasVerificationMethod.WeChat, CasVerificationMethod.Email), choices.methods)
        assertEquals(callback, choices.service)
    }

    @Test
    fun weChatDeliveryPreservesThePageIdentifierLikeRequestCode() {
        val html = """var reAuthParams = {"reAuthType":4,"reAuthUserId":" wc+id "};"""
        val challenge = CampusCardCas.challenge(url, html, "fixture", callback)
        assertEquals(" wc+id ", challenge.selected?.deliveryFields()?.get("userName"))
    }

    @Test
    fun missingTypeDefaultsToSmsAndUnknownCodeUsesDynamicCode() {
        val absent = CampusCardCas.challenge(url, "二次认证", "student", callback)
        assertEquals(CasVerificationMethod.Sms, absent.selected?.method)
        assertEquals("student", absent.selected?.deliveryFields()?.get("userName"))
        val manual = CampusCardCas.challenge(url, "reAuthType=19", "student", callback)
        assertNull(manual.selected?.deliveryFields())
        val fields = manual.selected?.submissionFields("1234")
        assertEquals("19", fields?.get("reAuthType"))
        assertEquals("1234", fields?.get("dynamicCode"))
        val failure = assertFailsWith<CampusCardException> {
            CampusCardCas.challenge(url, "reAuthType=2", "student", callback)
        }
        assertEquals(CampusCardFailure.UnsupportedVerification, failure.failure)
    }

    @Test
    fun scriptMarkersAndResponseRulesAreIndependentFromWebVpn() {
        assertFalse(CampusCardCas.isVerificationPage("<input name=otpCode>"))
        assertTrue(CampusCardCas.isVerificationPage("reAuthSubmit"))
        assertEquals(CasCodeDelivery.Unconfirmed, CampusCardCas.delivery("not json"))
        assertEquals(CasCodeDelivery.Rejected(null), CampusCardCas.delivery("{}"))
        assertTrue(CampusCardCas.succeeded("""{"code":"REAUTH_SUCCESS_200"}"""))
        assertTrue(CampusCardCas.succeeded("""{"msg":"学校验证成功，正在跳转"}"""))
        assertTrue(CampusCardCas.succeeded("<html>reAuth_success</html>"))
        assertFalse(CampusCardCas.succeeded("""{"code":"reAuth_failed"}"""))
        assertFalse(CampusCardCas.succeeded("""{"success":true}"""))
    }
}
