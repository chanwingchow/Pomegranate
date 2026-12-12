package com.chow.pomegranate.network

import com.fleeksoft.ksoup.Ksoup
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HeadersBuilder
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.encodedPath
import io.ktor.http.formUrlEncode
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

sealed class CasVerificationMethod(internal val type: String, internal val deliveryType: String? = null) {
    data object Sms : CasVerificationMethod("3", "reAuthDynamicCodeType")
    data object WeChat : CasVerificationMethod("4", "reAuthWChatDynamicCodeType")
    data object CampusApp : CasVerificationMethod("5", "reAuthCpdailyDynamicCodeType")
    data object SecurityQuestion : CasVerificationMethod("7")
    data object Otp : CasVerificationMethod("10")
    data object Email : CasVerificationMethod("11", "reAuthEmailDynamicCodeType")
    data object DingTalk : CasVerificationMethod("12", "reAuthDingTalkDynamicCodeType")
    data object WeLink : CasVerificationMethod("13", "reAuthWeLinkDynamicCodeType")

    /** e 卡脚本允许手工输入学校新增加的验证码种类。 */
    internal data class Manual(val number: Int) : CasVerificationMethod(number.toString())

    companion object {
        val entries: List<CasVerificationMethod>
            get() = listOf(Sms, WeChat, CampusApp, SecurityQuestion, Otp, Email, DingTalk, WeLink)
    }
}

internal data class CasVerification(
    val method: CasVerificationMethod,
    val service: String,
    val userId: String?,
) {
    fun accepts(code: String): Boolean = if (method == CasVerificationMethod.Otp) {
        code.length == 6 && code.all { it in '0'..'9' }
    } else {
        code.isNotBlank() && code.length <= 64
    }

    fun deliveryFields(): Map<String, String>? {
        // e 卡脚本按原值传递认证页下发的 reAuthUserId。
        val account = userId?.takeIf(String::isNotEmpty) ?: return null
        val deliveryType = method.deliveryType ?: return null
        return mapOf("userName" to account, "authCodeTypeName" to deliveryType)
    }

    fun submissionFields(code: String): Map<String, String> {
        val otp = method == CasVerificationMethod.Otp
        val question = method == CasVerificationMethod.SecurityQuestion
        return mapOf(
            "service" to service, "reAuthType" to method.type,
            "isMultifactor" to "true", "isMutifactor" to "true",
            "password" to "",
            "dynamicCode" to code.takeUnless { otp || question }.orEmpty(),
            "uuid" to "", "answer1" to code.takeIf { question }.orEmpty(), "answer2" to "",
            "otpCode" to code.takeIf { otp }.orEmpty(),
            "skipTmpReAuth" to "true",
        )
    }

    companion object {
        private val paramsPattern = Regex("""\breAuthParams\s*=\s*(\{.*?\})\s*(?=;|</script>|$)""", RegexOption.DOT_MATCHES_ALL)
        private val typePattern = Regex("""\breAuthType(?:=|%3D|["']?\s*:\s*["']?)(\d+)""", RegexOption.IGNORE_CASE)
        private val methodParameter = Regex("""(?:[?&]|%3F|%26)reAuthType(?:=|%3D)(\d+)(?=[&#]|%26|$)""", RegexOption.IGNORE_CASE)

        fun parse(url: Url, html: String, defaultService: String, userId: String?): CasVerification? =
            options(url, html, defaultService, userId).singleOrNull()

        fun options(
            url: Url,
            html: String,
            defaultService: String,
            userId: String?,
        ): List<CasVerification> {
            val raw = paramsPattern.find(html)?.groupValues?.get(1)
            val params = raw?.casObject()
            fun value(name: String): String? {
                if (params != null) return params.text(name)
                // Some CAS pages inline the configuration without assigning reAuthParams.
                val field = Regex("""\b$name["']?\s*:\s*["']([^"']*)["']""")
                return field.findAll(html).map { it.groupValues[1].replace("""\/""", "/").trim() }
                    .filter(String::isNotEmpty).distinct().singleOrNull()
            }
            val requiredType = listOfNotNull(value("reAuthType"), url.parameters["reAuthType"])
                .map(String::trim).firstOrNull { it.toIntOrNull() != null }
            val types = if (requiredType != null) listOf(requiredType) else buildSet {
                val page = Ksoup.parse(html)
                page.select("a[href]:not([aria-disabled=true])").forEach { link ->
                    methodParameter.find(link.attr("href"))?.groupValues?.get(1)?.let(::add)
                }
                page.select("select[name=reAuthType]:not([disabled]) option[value]:not([disabled]), input[name=reAuthType][value]:not([disabled])").forEach {
                    it.attr("value").takeIf(String::isNotBlank)?.let(::add)
                }
                if (isEmpty()) page.select("script").forEach { script ->
                    typePattern.findAll(script.data()).forEach { add(it.groupValues[1]) }
                }
                if (isEmpty() && page.selectFirst("input[name=otpCode]:not([type=hidden]):not([disabled])") != null) {
                    add(CasVerificationMethod.Otp.type)
                }
            }
            val service = value("service") ?: url.parameters["service"]?.takeIf(String::isNotBlank) ?: defaultService
            val account = (value("reAuthUserId") ?: userId)?.trim()
            val methods = types.mapNotNull { type -> CasVerificationMethod.entries.firstOrNull { it.type == type } }
            if (types.isEmpty() && params != null && params.text("reAuthType") == null && !account.isNullOrBlank()) {
                // A configured challenge without a type prompts for a linked method in the Python client.
                val page = Ksoup.parse(html)
                if (page.selectFirst("[name=reAuthType], [name=otpCode], a[href*=reAuthType]") == null) {
                    return CasVerificationMethod.entries.map { CasVerification(it, service, account) }
                }
            }
            return methods.map { CasVerification(it, service, account) }
        }
    }
}

internal fun isCasVerificationPage(url: Url, html: String): Boolean =
    url.encodedPath.contains("reAuth", ignoreCase = true) ||
        "reAuthParams" in html || "reAuthSubmit" in html || "reAuthType" in html || "otpCode" in html ||
        "多因子认证" in html || "二次认证" in html

sealed interface CasCodeDelivery {
    data class Accepted(val message: String?) : CasCodeDelivery
    data class Rejected(val message: String?) : CasCodeDelivery
    data object Unconfirmed : CasCodeDelivery
}

internal suspend fun HttpResponse.casCodeDelivery(): CasCodeDelivery {
    val result = bodyAsText().casObject()
    val statusText = result?.text("res")
    val detail = (result?.text("returnMessage") ?: result?.text("msg") ?: result?.text("message"))
        ?.take(180)?.takeUnless { '<' in it || '>' in it }
    if (!status.isSuccess()) return CasCodeDelivery.Rejected(detail)
    return when (statusText?.lowercase()) {
        "success", "wechat_success", "cpdaily_success" -> CasCodeDelivery.Accepted(detail)
        null -> CasCodeDelivery.Unconfirmed
        "fail", "failed", "error" -> CasCodeDelivery.Rejected(detail)
        else -> CasCodeDelivery.Rejected(detail ?: statusText.take(80).takeUnless { '<' in it })
    }
}

internal const val CAS_SEND_CODE_PATH = "/authserver/dynamicCode/getDynamicCodeByReauth.do"
internal const val CAS_VERIFY_PATH = "/authserver/reAuthCheck/reAuthSubmit.do"

internal fun HeadersBuilder.casHeaders() {
    append(HttpHeaders.UserAgent, "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
    append(HttpHeaders.Accept, "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
    append(HttpHeaders.AcceptLanguage, "zh-CN,zh;q=0.9")
}

/** 两个入口共用验证方式的选择逻辑，切换方式时保留原 service 和用户。 */
internal class CasChallenge(private val options: List<CasVerification>) {
    val methods = options.map { it.method }
    val service = options.first().service
    var selected = options.singleOrNull()
        private set

    fun select(method: CasVerificationMethod): Boolean {
        selected = options.firstOrNull { it.method == method } ?: return false
        return true
    }

    companion object {
        fun fromPage(url: Url, html: String, service: String, account: String?): CasChallenge? {
            val options = CasVerification.options(url, html, service, account)
            return options.takeIf { it.isNotEmpty() }?.let(::CasChallenge)
        }
    }
}

/** 由 Ktor 统一编码一次，保留空字段和 service 内嵌的查询参数。 */
internal fun HttpRequestBuilder.casForm(fields: Map<String, String>, referer: Url, origin: String) {
    header(HttpHeaders.Referrer, referer.toString())
    header(HttpHeaders.Origin, origin)
    setBody(encodedForm(fields))
}

// 与 requests 保持一致，保留大小写不同的键、空值和原始字段顺序。
internal fun encodedForm(fields: Map<String, String>) =
    TextContent(fields.toList().formUrlEncode(), ContentType.Application.FormUrlEncoded)

internal fun casCaptchaRequired(body: String): Boolean? = when (body.casField("isNeed")?.lowercase()) {
    "true", "1" -> true
    "false", "0" -> false
    else -> null
}

private fun String.casObject() = runCatching { Json.parseToJsonElement(removePrefix("\uFEFF")) as? JsonObject }.getOrNull()

private fun JsonObject.text(key: String): String? =
    (get(key) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

private fun String.casField(key: String): String? = casObject()?.text(key)

internal fun casVerificationFailureDetail(body: String): String? {
    val result = body.casObject() ?: return null
    return (result.text("msg") ?: result.text("returnMessage"))?.take(180)
        ?.takeUnless { '<' in it || '>' in it || "成功" in it }
}

/** null 表示非预期响应，避免将网关错误页当作验证码错误。 */
internal fun casVerificationSucceeded(body: String): Boolean? {
    val result = body.casObject() ?: return when (body.removePrefix("\uFEFF").trim()) {
        "reAuth_success", "认证成功" -> true
        else -> null
    }
    val status = result.text("code")?.lowercase()
    val message = result.text("msg")
    return when {
        result.text("success").equals("false", ignoreCase = true) -> false
        status?.contains("fail") == true || status in setOf("error", "401", "403") -> false
        status in setOf("reauth_success", "success") -> true
        message in setOf("认证成功", "验证成功", "二次认证成功") -> true
        message != null || result.text("returnMessage") != null -> false
        else -> null
    }
}
