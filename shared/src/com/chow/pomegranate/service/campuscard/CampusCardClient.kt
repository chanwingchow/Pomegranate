package com.chow.pomegranate.service.campuscard

import com.chow.pomegranate.network.CasPasswordForm
import com.chow.pomegranate.network.ConnectionMode
import com.chow.pomegranate.network.NetworkService
import com.chow.pomegranate.network.ServiceConnection
import com.chow.pomegranate.network.ServiceCookieStorage
import com.chow.pomegranate.network.WebVpnLoginRequiredException
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.session.CookieStorage
import com.fleeksoft.ksoup.Ksoup
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.client.statement.request
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.Parameters
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.http.isSuccess
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.time.Clock

internal const val CAMPUS_CARD_HOST = "cardsp.gdufe.edu.cn"
internal const val CAMPUS_CARD_PORTAL = "https://$CAMPUS_CARD_HOST/plat/"
private const val CAS_HOST = "authserver.gdufe.edu.cn"
private const val CARD_ORIGIN = "https://$CAMPUS_CARD_HOST"
private const val CAS_LOGIN = "https://$CAS_HOST/authserver/login"
private const val CARD_LOGIN = "$CARD_ORIGIN/berserker-auth/cas/login/wisedu?targetUrl=${CAMPUS_CARD_PORTAL}?name=loginTransit"
private const val TOKEN_PATH = "/berserker-auth/oauth/token"
private const val FEE_DATA = "$CARD_ORIGIN/charge/feeitem/getThirdData"
private const val FEE_ITEM = "$CARD_ORIGIN/charge/feeitem/singleFeeitem"

// The Synjones H5 public client uses this static OAuth client header.
private const val H5_AUTHORIZATION = "Basic bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm06bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm1fc2VjcmV0"
private const val READ_TOKEN_HEADER = "synjones-auth"

internal sealed interface CampusCardLogin {
    data object Credentials : CampusCardLogin
    data class Captcha(val image: ByteArray) : CampusCardLogin
    data object Otp : CampusCardLogin
    data object Ready : CampusCardLogin
}

internal enum class CampusCardFailure { Login, Verification, SessionExpired, Response, ConnectionChanged }

internal class CampusCardException(val failure: CampusCardFailure) : IllegalStateException()

internal class CampusCardClient(
    private val vpn: WebVpnSession,
    engine: HttpClientEngine? = null,
) : CampusCardQueries {
    private val directCookies = CookieStorage()
    private val router get() = vpn.router
    private val client: HttpClient
    private var connection: ServiceConnection? = null
    private var account: String? = null
    private var token: String? = null
    private var passwordForm: PendingPassword? = null
    private var needsOtp = false

    val authenticatedAccount: String?
        get() {
            val selected = connection ?: return null
            if (token == null || selected.identity != vpn.identity(NetworkService.CampusCard)) return null
            val userId = if (selected.mode == ConnectionMode.WebVpn) vpn.state.value.account else account
            return userId?.takeIf { it.isNotBlank() }
        }

    init {
        val configure: HttpClientConfig<*>.() -> Unit = {
            followRedirects = false
            expectSuccess = false
            install(HttpCookies) { storage = ServiceCookieStorage(directCookies, vpn.cookies, router) }
            install(HttpTimeout) {
                requestTimeoutMillis = 20_000
                connectTimeoutMillis = 8_000
                socketTimeoutMillis = 20_000
            }
        }
        client = if (engine == null) HttpClient(configure) else HttpClient(engine, configure)
    }

    suspend fun reset() {
        token = null
        account = null
        connection = null
        passwordForm = null
        needsOtp = false
        directCookies.clear()
    }

    fun close() = client.close()

    suspend fun authorize(): CampusCardLogin {
        begin(vpn.connection(NetworkService.CampusCard))
        val initial = try {
            send(CARD_LOGIN)
        } catch (error: Exception) {
            if (connection?.mode != ConnectionMode.Direct || !error.canTryWebVpn()) throw error
            begin(vpn.fallback(NetworkService.CampusCard) ?: throw error)
            send(CARD_LOGIN)
        }
        return finish(follow(initial), triedPassword = false)
    }

    suspend fun signIn(userId: String, password: String): CampusCardLogin {
        val selectedConnection = vpn.connection(NetworkService.CampusCard)
        if (selectedConnection.mode == ConnectionMode.WebVpn && vpn.state.value.account != userId) {
            fail(CampusCardFailure.ConnectionChanged)
        }
        if (account != userId) {
            directCookies.clear()
            account = userId
        }
        begin(selectedConnection)
        val page = follow(send(CARD_LOGIN))
        val destination = page.url
        if (destination.hasCardTicket()) return finish(page, triedPassword = false)
        val response = checkNotNull(page.response)
        checkCasLogin(destination)
        val form = CasPasswordForm.parse(response.bodyAsText()) ?: fail(CampusCardFailure.Login)
        val action = router.original(resolve(response.request.url, form.action.ifBlank { destination.toString() }))
        checkCasLogin(action)
        val target = URLBuilder(action).apply { parameters["service"] = CARD_LOGIN }.build()
        passwordForm = PendingPassword(target.toString(), form.credentials(userId, password))
        val captchaUrl = URLBuilder("https://$CAS_HOST/authserver/checkNeedCaptcha.htl").apply {
            parameters["username"] = userId
        }.buildString()
        val captchaRequired = send(captchaUrl).jsonObject().string("isNeed") == "true"
        return if (captchaRequired) captcha() else submitPassword("")
    }

    suspend fun captcha(): CampusCardLogin.Captcha {
        checkNotNull(passwordForm)
        val url = URLBuilder("https://$CAS_HOST/authserver/getCaptcha.htl").apply {
            parameters["t"] = Clock.System.now().toEpochMilliseconds().toString()
        }.buildString()
        val response = send(url)
        if (!response.status.isSuccess()) fail(CampusCardFailure.Verification)
        return CampusCardLogin.Captcha(response.readRawBytes())
    }

    suspend fun submitPassword(captcha: String): CampusCardLogin {
        val form = checkNotNull(passwordForm)
        passwordForm = null
        return finish(follow(send(form.url, form.fields + ("captcha" to captcha))), triedPassword = true)
    }

    suspend fun submitOtp(code: String): CampusCardLogin {
        check(needsOtp)
        if (!code.matches(Regex("[0-9]{6}"))) fail(CampusCardFailure.Verification)
        val data = send(
            "https://$CAS_HOST/authserver/reAuthCheck/reAuthSubmit.do",
            mapOf(
                "service" to CARD_LOGIN, "reAuthType" to "10", "isMultifactor" to "true",
                "otpCode" to code, "password" to "", "dynamicCode" to "", "uuid" to "",
                "answer1" to "", "answer2" to "",
            ),
        ).jsonObject()
        if (data.string("code") != "reAuth_success") fail(CampusCardFailure.Verification)
        needsOtp = false
        val login = URLBuilder(CAS_LOGIN).apply { parameters["service"] = CARD_LOGIN }.buildString()
        return finish(follow(send(login)), triedPassword = true)
    }

    override suspend fun boundRoom(fee: CampusFee): DormAddress? {
        val url = URLBuilder(FEE_ITEM).apply { parameters["feeitemid"] = fee.id }.buildString()
        val data = feeRequest(url)
        val item = data["feeitem"] as? JsonObject ?: return null
        if (item.string("feeitemid") != fee.id || item.string("bindStatus") != "1") return null
        val fields = data.string("sceneinfo").orEmpty().split(';').mapNotNull { entry ->
            val key = entry.substringBefore(':')
            val level = DormLevel.entries.firstOrNull { it.field == key } ?: return@mapNotNull null
            val value = entry.substringAfter(':', "").substringBefore("#\$#").trim()
            level to value
        }
        val ids = fields.toMap().takeIf {
            fields.size == DormLevel.entries.size && it.size == fields.size && it.values.none(String::isBlank)
        } ?: return null
        return DormAddress.from(ids)
    }

    override suspend fun choices(
        fee: CampusFee,
        level: DormLevel,
        parents: Map<DormLevel, String>,
    ): List<DormChoice> {
        val ancestors = DormLevel.entries.take(level.ordinal).associate { it.field to parents.getValue(it) }
        return feeRequest(
            FEE_DATA,
            ancestors + mapOf("feeitemid" to fee.id, "type" to "select", "level" to level.ordinal.toString()),
        ).dormChoices()
    }

    override suspend fun balance(fee: CampusFee, room: DormAddress): CampusFeeBalance {
        val address = room.ids.mapKeys { it.key.field }
        val amount = feeRequest(
            FEE_DATA,
            address + mapOf("feeitemid" to fee.id, "type" to "IEC", "level" to "3"),
        ).dormBalance()
        return CampusFeeBalance(fee, amount)
    }

    private fun begin(selected: ServiceConnection) {
        connection = selected
        token = null
        passwordForm = null
        needsOtp = false
    }

    private suspend fun finish(page: AuthPage, triedPassword: Boolean): CampusCardLogin {
        val url = page.url
        if (url.hasCardTicket()) {
            val ticket = url.parameters.getAll("ticket")?.singleOrNull()
                ?.takeIf { it.isNotBlank() && it.length <= 4096 } ?: fail(CampusCardFailure.Login)
            val data = send(
                "$CARD_ORIGIN$TOKEN_PATH",
                mapOf(
                    "username" to ticket, "password" to ticket, "grant_type" to "password", "scope" to "all",
                    "loginFrom" to "h5", "logintype" to "sso", "device_token" to "h5", "synAccessSource" to "h5",
                ),
            ) {
                header(HttpHeaders.Authorization, H5_AUTHORIZATION)
                header(HttpHeaders.Referrer, CAMPUS_CARD_PORTAL)
            }.jsonObject()
            token = data.string("access_token")?.takeIf(::validToken) ?: fail(CampusCardFailure.Login)
            return CampusCardLogin.Ready
        }
        if (url.host != CAS_HOST) fail(CampusCardFailure.Login)
        val html = checkNotNull(page.response).bodyAsText()
        if (url.encodedPath.contains("reAuth", ignoreCase = true) || "reAuthSubmit" in html || "otpCode" in html) {
            needsOtp = true
            return CampusCardLogin.Otp
        }
        if (!triedPassword && CasPasswordForm.parse(html) != null) return CampusCardLogin.Credentials
        fail(CampusCardFailure.Login)
    }

    private fun validToken(value: String): Boolean =
        value.isNotEmpty() && value.length <= 16_384 && value.all { it in '!'..'~' }

    private suspend fun feeRequest(url: String, form: Map<String, String>? = null): JsonObject {
        val credential = token ?: fail(CampusCardFailure.SessionExpired)
        val response = send(url, form) { header(READ_TOKEN_HEADER, "Bearer $credential") }
        if (response.status.value in setOf(401, 403) || response.status.value in 300..399) {
            token = null
            fail(CampusCardFailure.SessionExpired)
        }
        val data = response.jsonObject()
        val code = data.string("code")
        val message = (data.string("msg") ?: data.string("message")).orEmpty().lowercase()
        if (code in setOf("401", "403") || AUTH_ERRORS.any(message::contains)) {
            token = null
            fail(CampusCardFailure.SessionExpired)
        }
        if (data.string("success") == "false" || code !in setOf(null, "0", "200")) {
            fail(CampusCardFailure.Response)
        }
        return data
    }

    private suspend fun send(
        url: String,
        form: Map<String, String>? = null,
        headers: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse {
        val selected = activeConnection()
        val logical = Url(url)
        if (!logical.isSchoolOrigin()) fail(CampusCardFailure.Response)
        val routed = router.route(logical, selected.mode)
        val response = client.request(routed) {
            if (form != null) {
                method = HttpMethod.Post
                setBody(FormDataContent(Parameters.build { form.forEach { (key, value) -> append(key, value) } }))
            }
            headers()
        }
        activeConnection()
        return response
    }

    private suspend fun follow(initial: HttpResponse): AuthPage {
        var response = initial
        repeat(10) {
            val current = router.original(response.request.url)
            val location = when (response.status.value) {
                301, 302, 303 -> response.headers[HttpHeaders.Location]
                307, 308 -> {
                    if (response.request.method != HttpMethod.Get) fail(CampusCardFailure.Response)
                    response.headers[HttpHeaders.Location]
                }
                else -> if (response.contentType()?.match(ContentType.Text.Html) == true) {
                    val page = Ksoup.parse(response.bodyAsText())
                    page.selectFirst("a#url[href]")?.attr("href")
                        ?: page.selectFirst("meta[http-equiv=refresh]")?.attr("content")
                            ?.substringAfter("url=", "")?.trim()?.trim('\'', '"')?.takeIf(String::isNotEmpty)
                } else null
            } ?: return AuthPage(current, response)
            val next = router.original(resolve(response.request.url, location))
            if (next.hasCardTicket()) return AuthPage(next, null)
            response = send(next.toString())
        }
        fail(CampusCardFailure.Response)
    }

    private suspend fun resolve(current: Url, destination: String): Url {
        val next = router.redirect(current, destination, activeConnection().mode)
        val original = router.original(next)
        if (router.isGateway(original) && original.encodedPath.startsWith("/rump_frontend/login")) {
            vpn.expired()
            throw WebVpnLoginRequiredException()
        }
        if (!original.isSchoolOrigin()) fail(CampusCardFailure.Response)
        return next
    }

    private fun activeConnection(): ServiceConnection {
        val selected = checkNotNull(connection)
        if (selected.identity != vpn.identity(NetworkService.CampusCard)) fail(CampusCardFailure.ConnectionChanged)
        return selected
    }

    private fun Url.isSchoolOrigin(): Boolean = protocol == URLProtocol.HTTPS && port == 443 &&
        user == null && password == null && host in setOf(CAS_HOST, CAMPUS_CARD_HOST)

    private fun Url.hasCardTicket(): Boolean = host == CAMPUS_CARD_HOST &&
        (encodedPath == "/plat" || encodedPath.startsWith("/plat/")) && "ticket" in parameters.names()

    private fun checkCasLogin(url: Url) {
        if (url.host != CAS_HOST || url.encodedPath != "/authserver/login" || !url.isSchoolOrigin()) {
            fail(CampusCardFailure.Login)
        }
    }

    private suspend fun HttpResponse.jsonObject(): JsonObject {
        if (!status.isSuccess()) fail(CampusCardFailure.Response)
        val body = bodyAsText()
        return runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: fail(CampusCardFailure.Response)
    }

    private fun Throwable.canTryWebVpn(): Boolean =
        (this is IOException || this is HttpRequestTimeoutException) &&
            generateSequence<Throwable>(this) { it.cause }.take(12).none {
                val name = it::class.simpleName.orEmpty()
                "SSL" in name || "Certificate" in name
            }

    private data class PendingPassword(val url: String, val fields: Map<String, String>)
    private data class AuthPage(val url: Url, val response: HttpResponse?)

    private companion object {
        val AUTH_ERRORS = listOf("未登录", "登录失效", "登录过期", "token失效", "token过期", "invalid token", "invalid_token", "token expired", "unauthorized")
    }
}

internal fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

internal fun fail(reason: CampusCardFailure): Nothing = throw CampusCardException(reason)
