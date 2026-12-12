package com.chow.pomegranate.service.campuscard

import com.chow.pomegranate.network.CasChallenge
import com.chow.pomegranate.network.CasCodeDelivery
import com.chow.pomegranate.network.CasVerification
import com.chow.pomegranate.network.CasVerificationMethod
import io.ktor.http.Url
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** 一体化平台登录(1).py 的 handle_mfa。仅用于 e 卡，独立于应用的 WebVPN 登录。 */
internal object CampusCardCas {
    private val config = Regex("""var\s+reAuthParams\s*=\s*(\{.*?\});""", RegexOption.DOT_MATCHES_ALL)
    private val method = Regex("""reAuthType(?:=|%3D|["'\s:]+)(\d+)""")
    private val markers = listOf("reAuthSubmit", "reAuthType", "多因子认证", "二次认证")

    fun isVerificationPage(html: String) = markers.any(html::contains)

    fun challenge(
        url: Url,
        html: String,
        username: String,
        fallbackService: String,
    ): CasChallenge {
        val params = config.find(html)?.groupValues?.get(1)?.let(::parseObject)
        fun value(key: String): String? {
            if (params != null) return params.string(key)
            val field = Regex(""""$key"\s*:\s*"([^"]*)"""")
            return field.find(html)?.groupValues?.get(1)?.replace("""\/""", "/")
        }

        val service = value("service").orEmpty().ifEmpty { fallbackService }
        val user = value("reAuthUserId").orEmpty().ifEmpty { username }
        val specified = value("reAuthType")?.toIntOrNull()
        val types = if (specified != null) listOf(specified) else {
            // 仅配置对象能直接指定方式。URL 和页面里的其他编号一起作为候选项。
            listOf(url.toString(), html).flatMap { source ->
                method.findAll(source).mapNotNull { it.groupValues[1].toIntOrNull() }
            }.distinct().sorted()
        }
        if (types.singleOrNull() == 2) fail(CampusCardFailure.UnsupportedVerification)
        val known = CasVerificationMethod.entries
        val methods = if (types.isEmpty()) known else types.map { type ->
            known.firstOrNull { it.type == type.toString() } ?: CasVerificationMethod.Manual(type)
        }
        return CasChallenge(methods.map { CasVerification(it, service, user) }).apply {
            if (types.isEmpty()) select(CasVerificationMethod.Sms)
        }
    }

    fun delivery(body: String): CasCodeDelivery {
        val result = parseObject(body) ?: return CasCodeDelivery.Unconfirmed
        val detail = result.string("returnMessage")
        return when (result.string("res")) {
            "success", "wechat_success", "cpdaily_success" -> CasCodeDelivery.Accepted(detail)
            else -> CasCodeDelivery.Rejected(detail)
        }
    }

    fun succeeded(body: String): Boolean {
        val result = parseObject(body) ?: return "reAuth_success" in body || "认证成功" in body
        return "success" in result.string("code").orEmpty().lowercase() ||
            "成功" in result.string("msg").orEmpty()
    }

    private fun parseObject(body: String): JsonObject? =
        runCatching { Json.parseToJsonElement(body.removePrefix("\uFEFF")) as? JsonObject }.getOrNull()
}
