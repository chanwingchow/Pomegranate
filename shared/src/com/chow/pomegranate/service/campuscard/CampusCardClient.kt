package com.chow.pomegranate.service.campuscard

import com.chow.pomegranate.network.CAS_SEND_CODE_PATH
import com.chow.pomegranate.network.CAS_VERIFY_PATH
import com.chow.pomegranate.network.CasChallenge
import com.chow.pomegranate.network.CasCodeDelivery
import com.chow.pomegranate.network.CasPasswordForm
import com.chow.pomegranate.network.CasVerificationMethod
import com.chow.pomegranate.network.ConnectionMode
import com.chow.pomegranate.network.NetworkService
import com.chow.pomegranate.network.ServiceConnection
import com.chow.pomegranate.network.ServiceCookieStorage
import com.chow.pomegranate.network.WebVpnAccountMismatchException
import com.chow.pomegranate.network.WebVpnLoginRequiredException
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.network.casForm
import com.chow.pomegranate.network.casHeaders
import com.chow.pomegranate.network.casVerificationFailureDetail
import com.chow.pomegranate.network.encodedForm
import com.chow.pomegranate.session.CookieStorage
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.client.statement.request
import io.ktor.http.ContentType
import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.http.renderCookieHeader
import io.ktor.http.setCookie
import kotlinx.coroutines.delay
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal const val CAMPUS_CARD_HOST = "cardsp.gdufe.edu.cn"
internal const val CAMPUS_CARD_PORTAL = "https://$CAMPUS_CARD_HOST/plat/"
internal const val CAMPUS_CARD_CAS_HOST = "authserver.gdufe.edu.cn"
private const val CARD_ORIGIN = "https://$CAMPUS_CARD_HOST"
private const val CAS_LOGIN = "https://$CAMPUS_CARD_CAS_HOST/authserver/login"
internal const val CAMPUS_CARD_LOGIN = "$CARD_ORIGIN/berserker-auth/cas/login/wisedu?targetUrl=${CAMPUS_CARD_PORTAL}?name=loginTransit"
private const val TOKEN_PATH = "/berserker-auth/oauth/token"
private const val MAX_FEE_RESPONSE_BYTES = 1024 * 1024
private const val FEE_DATA = "$CARD_ORIGIN/charge/feeitem/getThirdData"
private const val FEE_ITEM = "$CARD_ORIGIN/charge/feeitem/singleFeeitem"

// The campus card public client uses this static OAuth client header.
private const val CARD_AUTHORIZATION = "Basic bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm06bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm1fc2VjcmV0"
private const val READ_TOKEN_HEADER = "synjones-auth"

internal sealed interface CampusCardLogin {
    data object Credentials : CampusCardLogin
    data class Captcha(val image: ByteArray) : CampusCardLogin
    data class Verification(
        val method: CasVerificationMethod?,
        val methods: List<CasVerificationMethod> = listOfNotNull(method),
    ) : CampusCardLogin
    data object Ready : CampusCardLogin
}

internal enum class CampusCardFailure {
    Login, CredentialsRejected, Captcha, CaptchaRejected, TicketExchange,
    Verification, VerificationLoop, CodeDelivery, UnsupportedVerification, SessionExpired, Response, ConnectionChanged,
}

internal class CampusCardException(val failure: CampusCardFailure, val detail: String? = null) : IllegalStateException()

internal class CampusCardClient(
    private val vpn: WebVpnSession,
    engine: HttpClientEngine? = null,
) : CampusCardQueries {
    private val directCookies = CookieStorage()
    private val router get() = vpn.router
    private val client: HttpClient
    private var connection: ServiceConnection? = null
    private val cookies = ServiceCookieStorage(directCookies, vpn.cookies, router) {
        connection?.mode == ConnectionMode.WebVpn
    }
    private var account: String? = null
    private var token: String? = null
    private var passwordForm: PendingPassword? = null
    private var challenge: CasChallenge? = null
    private var loginRounds = 0
    private var verificationFailures = 0
    private var mfaDone = false
    val hasPendingVerification: Boolean get() = challenge != null

    val gatewayAccount: String?
        get() = vpn.state.value.account.takeIf {
            connection?.let { it.mode == ConnectionMode.WebVpn && it.identity == vpn.identity(NetworkService.CampusCard) } == true
        }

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
            install(HttpTimeout) {
                requestTimeoutMillis = 20_000
                connectTimeoutMillis = 20_000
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
        challenge = null
        mfaDone = false
        directCookies.clear()
    }

    fun close() = client.close()

    suspend fun authorize(currentAccount: String? = null): CampusCardLogin {
        val selected = vpn.connection(NetworkService.CampusCard)
        if (selected.mode == ConnectionMode.WebVpn && currentAccount != null && currentAccount != vpn.state.value.account) {
            throw WebVpnAccountMismatchException()
        }
        begin(selected)
        account = null
        // e卡登录.py 先获取账号密码，再新建会话请求 CAS。自动模式不试探网关。
        return CampusCardLogin.Credentials
    }

    suspend fun signIn(userId: String, password: String): CampusCardLogin {
        val selectedConnection = if (connection == null) vpn.connection(NetworkService.CampusCard) else activeConnection()
        if (selectedConnection.mode == ConnectionMode.WebVpn && vpn.state.value.account != userId) {
            fail(CampusCardFailure.ConnectionChanged)
        }
        directCookies.clear()
        account = userId
        begin(selectedConnection)
        val login = casLoginUrl()
        val page = loginRequest(login)
        val form = CasPasswordForm.parse(page.response.bodyAsText(), campusCard = true)
            ?: fail(CampusCardFailure.Login)
        return preparePassword(PendingPassword(login, userId, password, page.response.request.url, form))
    }

    private fun casLoginUrl(service: String = CAMPUS_CARD_LOGIN) =
        URLBuilder(CAS_LOGIN).apply { parameters["service"] = service }.buildString()

    private suspend fun preparePassword(pending: PendingPassword): CampusCardLogin {
        val form = pending.form
        passwordForm = pending
        return if (form.requiresCaptcha) captcha() else submitPassword("")
    }

    suspend fun captcha(): CampusCardLogin.Captcha {
        val form = passwordForm ?: fail(CampusCardFailure.Captcha)
        val response = loginRequest("https://$CAMPUS_CARD_CAS_HOST/authserver/getCaptcha.htl") {
            header(HttpHeaders.Referrer, form.referrer.toString())
        }.response
        val type = response.contentType()
        if (type?.match(ContentType.Image.Any) != true) {
            fail(CampusCardFailure.Captcha)
        }
        val image = response.readRawBytes()
        return CampusCardLogin.Captcha(image)
    }

    suspend fun submitPassword(captcha: String): CampusCardLogin {
        val pending = passwordForm ?: fail(CampusCardFailure.Captcha)
        if (pending.form.requiresCaptcha && captcha.isBlank()) fail(CampusCardFailure.CaptchaRejected)
        passwordForm = null
        val fields = pending.form.credentials(pending.userId, pending.password) + ("captcha" to captcha.trim())
        return finish(sendCasForm(pending.url, fields, pending.referrer), pending)
    }

    fun selectVerification(method: CasVerificationMethod): CampusCardLogin.Verification {
        activeConnection()
        val pending = challenge ?: fail(CampusCardFailure.Verification)
        if (method.type == "2") {
            challenge = null
            fail(CampusCardFailure.UnsupportedVerification)
        }
        if (!pending.select(method)) fail(CampusCardFailure.Verification)
        return CampusCardLogin.Verification(method, pending.methods)
    }

    suspend fun sendVerificationCode(): CasCodeDelivery {
        val pending = challenge?.selected ?: fail(CampusCardFailure.CodeDelivery)
        val fields = pending.deliveryFields() ?: fail(CampusCardFailure.CodeDelivery)
        return try {
            CampusCardCas.delivery(verificationRequest(CAS_SEND_CODE_PATH, fields))
        } catch (_: IOException) {
            CasCodeDelivery.Rejected(null)
        }
    }

    suspend fun submitVerification(code: String): CampusCardLogin {
        val pending = challenge?.selected ?: fail(CampusCardFailure.Verification)
        val value = code.trim()
        val body = if (value.isEmpty()) "" else verificationRequest(CAS_VERIFY_PATH, pending.submissionFields(value))
        if (!CampusCardCas.succeeded(body)) {
            if (++verificationFailures >= 3) challenge = null
            val detail = casVerificationFailureDetail(body)
            throw CampusCardException(CampusCardFailure.Verification, detail)
        }
        mfaDone = true
        challenge = null
        return finish(loginRequest(casLoginUrl(pending.service)))
    }

    private suspend fun verificationRequest(path: String, fields: Map<String, String>): String {
        val referer = router.route(Url(CAS_LOGIN), activeConnection().mode)
        return sendCasForm("https://$CAMPUS_CARD_CAS_HOST$path", fields, referer).response.bodyAsText()
    }

    private suspend fun sendCasForm(url: String, fields: Map<String, String>, referer: Url) = loginRequest(url) {
        method = HttpMethod.Post
        casForm(fields, referer, if (router.isGateway(referer)) router.origin else "https://$CAMPUS_CARD_CAS_HOST")
    }

    override suspend fun boundRoom(fee: CampusFee): DormAddress? {
        val url = URLBuilder(FEE_ITEM).apply { parameters["feeitemid"] = fee.id }.buildString()
        return feeRequest(url).boundDorm(fee)
    }

    override suspend fun choices(
        fee: CampusFee,
        level: DormLevel,
        parents: Map<DormLevel, String>,
    ): List<DormChoice> {
        val fields = buildMap {
            put("feeitemid", fee.id)
            put("type", "select")
            put("level", level.ordinal.toString())
            for (parent in DormLevel.entries.take(level.ordinal)) {
                val id = parents[parent]?.takeIf(String::isNotBlank) ?: fail(CampusCardFailure.Response)
                put(parent.field, id)
            }
        }
        return feeRequest(FEE_DATA, fields).dormChoices()
    }

    override suspend fun balance(fee: CampusFee, room: DormAddress): CampusFeeBalance {
        val address = room.ids.mapKeys { it.key.field }
        if (address.values.any(String::isBlank)) fail(CampusCardFailure.Response)
        val fields = address + mapOf("type" to "IEC", "level" to "3", "feeitemid" to fee.id)
        val amount = feeRequest(FEE_DATA, fields).dormBalance()
        return CampusFeeBalance(fee, amount)
    }

    private fun begin(selected: ServiceConnection) {
        connection = selected
        loginRounds = 0
        mfaDone = false
        token = null
        passwordForm = null
        challenge = null
    }

    /** e卡登录.py 的 cas_login 循环。每次密码提交或验码后的 CAS 回访占一轮。 */
    private suspend fun finish(page: AuthPage, submitted: PendingPassword? = null): CampusCardLogin {
        if (++loginRounds > 5) fail(CampusCardFailure.Login)
        val html = page.response.bodyAsText()
        val form = CasPasswordForm.parse(html, campusCard = true)
        val onCas = page.url.host == CAMPUS_CARD_CAS_HOST
        if (form == null && CampusCardCas.isVerificationPage(html) && (onCas || "reAuthSubmit" in html)) {
            val pending = CampusCardCas.challenge(page.url, html, checkNotNull(account), router.callback)
            verificationFailures = 0
            challenge = pending
            return CampusCardLogin.Verification(pending.selected?.method, pending.methods)
        }
        if (onCas) {
            if (mfaDone) fail(CampusCardFailure.VerificationLoop)
            if (form?.requiresCaptcha == true && submitted != null) {
                return preparePassword(
                    PendingPassword(submitted.url, submitted.userId, submitted.password, page.response.request.url, form),
                )
            }
            fail(CampusCardFailure.CredentialsRejected)
        }
        return exchangeTicket(page.ticket ?: fail(CampusCardFailure.TicketExchange))
    }

    private suspend fun exchangeTicket(ticket: String): CampusCardLogin.Ready {
        val tokenData = loginRequest("$CARD_ORIGIN$TOKEN_PATH") {
            method = HttpMethod.Post
            val fields = mapOf(
                "username" to ticket, "password" to ticket, "grant_type" to "password", "scope" to "all",
                "loginFrom" to "app", "logintype" to "sso", "device_token" to "h5",
            )
            setBody(encodedForm(fields))
            header(HttpHeaders.Authorization, CARD_AUTHORIZATION)
        }.response.jsonObject()
        val accessToken = tokenData.string("access_token")?.takeIf(String::isNotEmpty)
            ?: fail(CampusCardFailure.TicketExchange)
        val profile = loginRequest("$CARD_ORIGIN/berserker-base/user") {
            header(READ_TOKEN_HEADER, "bearer $accessToken")
        }.response.jsonObject()
        if ((profile["data"] as? JsonObject).isNullOrEmpty()) fail(CampusCardFailure.Login)
        token = accessToken
        return CampusCardLogin.Ready
    }

    private suspend fun feeRequest(url: String, form: Map<String, String>? = null): JsonObject {
        val credential = token ?: fail(CampusCardFailure.SessionExpired)
        val balance = form?.get("type") == "IEC"
        // 只重试只读查询的网络故障，登录、验码和业务失败均不重发。
        val backoff = if (balance) listOf(3_000L, 10_000L) else listOf(2_000L)
        var attempt = 0
        while (true) {
            if (token != credential) fail(CampusCardFailure.SessionExpired)
            val response = try {
                send(url, form) { header(READ_TOKEN_HEADER, "Bearer $credential") }
            } catch (error: Exception) {
                if (!error.isTransientNetworkFailure() || attempt == backoff.size) throw error
                null
            }
            if (response == null || response.status.value == 429 || response.status.value >= 500) {
                delay(backoff.getOrNull(attempt++) ?: fail(CampusCardFailure.Response))
                continue
            }
            val status = response.status.value
            if (status == 401 || status == 403 || status in 300..399) {
                token = null
                fail(CampusCardFailure.SessionExpired)
            }
            if (status != 200) fail(CampusCardFailure.Response)
            val data = response.jsonObject(maxBytes = MAX_FEE_RESPONSE_BYTES)
            if (data.sessionExpired()) {
                token = null
                fail(CampusCardFailure.SessionExpired)
            }
            if (data.reportsFailure() || !balance && data.string("code") == null) fail(CampusCardFailure.Response)
            return data
        }
    }

    private fun JsonObject.reportsFailure(): Boolean =
        string("success")?.trim().equals("false", ignoreCase = true) || string("code")?.trim() !in setOf(null, "0", "200")

    private fun JsonObject.sessionExpired(): Boolean =
        string("code")?.trim() in setOf("401", "403") || listOfNotNull(string("msg"), string("message")).any { message ->
            AUTH_ERRORS.any { message.contains(it, ignoreCase = true) }
        }

    private suspend fun send(
        url: String,
        form: Map<String, String>? = null,
        newLoginRequest: Boolean = false,
        headers: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse {
        val selected = activeConnection()
        val logical = Url(url)
        if (!logical.isLoginOrigin()) fail(CampusCardFailure.Response)
        val routed = router.route(logical, selected.mode)
        val matching = cookies.get(routed)
        // 本地 Python 3.9 requests 在新请求中按域、路径和名称复制 Cookie，
        // 然后优先发送路径更长的项。跟随重定向时沿用当前会话的顺序。
        val sent = if (newLoginRequest && selected.mode == ConnectionMode.Direct) {
            matching.sortedWith(
                compareByDescending<Cookie> { it.path.orEmpty().length }
                    .thenBy { it.domain }.thenBy { it.path }.thenBy { it.name },
            )
        } else matching
        val response = client.request(routed) {
            this.headers.casHeaders()
            if (sent.isNotEmpty()) header(HttpHeaders.Cookie, sent.joinToString("; ", transform = ::renderCookieHeader))
            if (form != null) {
                method = HttpMethod.Post
                setBody(encodedForm(form))
            }
            headers()
        }
        activeConnection()
        for (cookie in response.setCookie()) cookies.addCookie(routed, cookie)
        return response
    }

    /** requests 优先读取落地 URL，再按顺序查找 Location 和历史请求 URL。 */
    private suspend fun loginRequest(
        url: String,
        configure: HttpRequestBuilder.() -> Unit = {},
    ): AuthPage {
        var response = send(url, newLoginRequest = true, headers = configure)
        var locationTicket: String? = null
        var requestTicket: String? = null
        for (redirects in 0..30) {
            val current = router.original(response.request.url)
            val status = response.status.value
            val location = response.headers[HttpHeaders.Location]
            if (status !in setOf(301, 302, 303, 307, 308) || location.isNullOrEmpty()) {
                return AuthPage(current, response, current.ticket() ?: locationTicket ?: requestTicket)
            }
            if (redirects == 30) fail(CampusCardFailure.Response)
            val mode = activeConnection().mode
            val next = router.original(router.redirect(response.request.url, location, mode))
            if (!next.isLoginOrigin()) fail(CampusCardFailure.Response)
            if (mode == ConnectionMode.WebVpn && router.isLoginPage(next) && next.encodedPath != Url(router.callback).encodedPath) {
                vpn.expired()
                throw WebVpnLoginRequiredException()
            }
            if (locationTicket == null) locationTicket = next.ticket()
            if (requestTicket == null) requestTicket = current.ticket()
            val previous = response.request
            val repeatPost = status in 307..308 && previous.method == HttpMethod.Post
            if (repeatPost && current.host != next.host) fail(CampusCardFailure.Response)
            response = if (repeatPost) {
                send(next.toString(), headers = configure)
            } else {
                send(next.toString()) {
                    previous.headers[HttpHeaders.Referrer]?.let { header(HttpHeaders.Referrer, it) }
                    previous.headers[HttpHeaders.Origin]?.let { header(HttpHeaders.Origin, it) }
                    if (current.host == next.host) {
                        previous.headers[HttpHeaders.Authorization]?.let { header(HttpHeaders.Authorization, it) }
                        previous.headers[READ_TOKEN_HEADER]?.let { header(READ_TOKEN_HEADER, it) }
                    }
                }
            }
        }
        fail(CampusCardFailure.Response)
    }

    private fun Url.isLoginOrigin(): Boolean =
        user == null && password == null && (router.isGateway(this) ||
            protocol == URLProtocol.HTTPS && port == 443 && (host == CAMPUS_CARD_HOST || host == CAMPUS_CARD_CAS_HOST))

    private fun Url.ticket() = parameters.getAll("ticket")?.firstOrNull { it.isNotEmpty() }

    private fun activeConnection(): ServiceConnection {
        val selected = checkNotNull(connection)
        if (selected.identity != vpn.identity(NetworkService.CampusCard)) fail(CampusCardFailure.ConnectionChanged)
        return selected
    }

    private suspend fun HttpResponse.jsonObject(maxBytes: Int? = null): JsonObject {
        val body = if (maxBytes == null) {
            bodyAsText()
        } else {
            val length = headers[HttpHeaders.ContentLength]?.toLongOrNull()
            if (length != null && length > maxBytes) fail(CampusCardFailure.Response)
            val bytes = readRawBytes()
            if (bytes.size > maxBytes) fail(CampusCardFailure.Response)
            bytes.decodeToString()
        }
        return runCatching { Json.parseToJsonElement(body.removePrefix("\uFEFF")) as? JsonObject }.getOrNull()
            ?: fail(CampusCardFailure.Response)
    }

    private fun Throwable.isTransientNetworkFailure(): Boolean =
        (this is IOException || this is HttpRequestTimeoutException) &&
            generateSequence<Throwable>(this) { it.cause }.take(12).none {
                val name = it::class.simpleName.orEmpty()
                "SSL" in name || "Certificate" in name
            }

    private class PendingPassword(
        val url: String,
        val userId: String,
        val password: String,
        val referrer: Url,
        val form: CasPasswordForm,
    )
    private data class AuthPage(val url: Url, val response: HttpResponse, val ticket: String?)

    private companion object {
        val AUTH_ERRORS = listOf("未登录", "登录失效", "登录过期", "token失效", "token过期", "invalid token", "invalid_token", "token expired", "unauthorized")
    }
}

internal fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

internal fun fail(reason: CampusCardFailure): Nothing = throw CampusCardException(reason)
