package com.chow.pomegranate.network

import com.chow.pomegranate.Res
import com.chow.pomegranate.cas_slider_required
import com.chow.pomegranate.cas_verification_failed
import com.chow.pomegranate.cas_verification_invalid
import com.chow.pomegranate.cas_verification_unsupported
import com.chow.pomegranate.service.academic.affairs.internal.decodeCookies
import com.chow.pomegranate.service.academic.affairs.internal.encodeCookies
import com.chow.pomegranate.session.CookieStorage
import com.chow.pomegranate.session.LoginInputException
import com.chow.pomegranate.webvpn_auth_failed
import com.chow.pomegranate.webvpn_auth_incomplete
import com.chow.pomegranate.webvpn_captcha_failed
import com.chow.pomegranate.webvpn_credentials_required
import com.chow.pomegranate.webvpn_expired
import com.chow.pomegranate.webvpn_otp_failed
import com.chow.pomegranate.webvpn_otp_invalid
import com.chow.pomegranate.webvpn_otp_required
import com.chow.pomegranate.webvpn_required
import com.fleeksoft.ksoup.Ksoup
import io.ktor.client.*
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import kotlin.time.Clock
import org.jetbrains.compose.resources.StringResource

private const val CAS_HOST = "authserver.gdufe.edu.cn"
private const val CAS_LOGIN_PATH = "/authserver/login"
private const val CAS_BRIDGE_PATH = "/frontend_static/frontend/login/cas_login.html"

enum class WebVpnStage { Disconnected, Restoring, Connecting, Verification, Captcha, Connected, Expired, Failed }
sealed interface WebVpnMessage {
    data class Local(val resource: StringResource) : WebVpnMessage
    data class Remote(val text: String) : WebVpnMessage
}

enum class NetworkService { Academic, SecondClassroom, CampusCard, Library }

data class WebVpnState(
    val policy: ConnectionPolicy = ConnectionPolicy.Automatic,
    val stage: WebVpnStage = WebVpnStage.Disconnected,
    val account: String = "",
    val automaticProxyServices: Set<NetworkService> = emptySet(),
    val message: WebVpnMessage? = null,
    val captcha: ByteArray? = null,
    val revision: Long = 0,
    val verificationMethod: CasVerificationMethod? = null,
    val codeDelivery: CasCodeDelivery? = null,
    val verificationMethods: List<CasVerificationMethod> = emptyList(),
) {
    val verificationCodeSent: Boolean get() = codeDelivery is CasCodeDelivery.Accepted

    fun usesProxy(service: NetworkService): Boolean = when (policy) {
        ConnectionPolicy.Direct -> false
        ConnectionPolicy.Proxy -> true
        ConnectionPolicy.Automatic -> service in automaticProxyServices
    }
}

internal class WebVpnAccountMismatchException :
    IllegalStateException("WebVPN 与登录账号不同，请先连接对应账号的 WebVPN。")

internal fun WebVpnState.needsSignInFor(userId: String, service: NetworkService): Boolean =
    usesProxy(service) &&
        (stage != WebVpnStage.Connected && stage != WebVpnStage.Restoring ||
            userId.isNotBlank() && account != userId)

internal val WebVpnState.reusableAccount: String?
    get() = account.takeIf {
        it.isNotBlank() && policy != ConnectionPolicy.Direct &&
            (stage == WebVpnStage.Connected || stage == WebVpnStage.Restoring)
    }

/** 门户认证独立于教务登录，不保存门户密码或 OTP；仅加密保存已验证的网关 Cookie。 */
class WebVpnSession(
    private val persistence: WebVpnPersistence,
    val router: WebVpnUrlRouter = WebVpnUrlRouter(),
    engine: HttpClientEngine? = null
) {
    val cookies = CookieStorage()
    val state: StateFlow<WebVpnState>
        field = MutableStateFlow(WebVpnState())
    private val mutex = Mutex()
    private var loaded = false
    private var businessAccount: String? = null
    private var saveGatewayCookies = true
    private var pendingForm: Pair<Url, Map<String, String>>? = null
    private var challenge: CasChallenge? = null
    private var verificationFailures = 0
    private val verifiedMethods = mutableSetOf<CasVerificationMethod>()
    private var casProtocol = URLProtocol.HTTPS
    private var passwordReferer: Url? = null
    private val json = Json { ignoreUnknownKeys = true }

    // 网关或账号变化全局失效，自动切换仅使对应业务的旧请求失效。
    fun identity(service: NetworkService): String = state.value.let {
        "${it.revision}:${it.usesProxy(service)}:${it.account}:${businessAccount.orEmpty()}"
    }

    private val client: HttpClient

    init {
        val configure: HttpClientConfig<*>.() -> Unit = {
            followRedirects = false
            install(HttpTimeout) {
                requestTimeoutMillis = 20_000; connectTimeoutMillis = 8_000; socketTimeoutMillis =
                20_000
            }
            install(HttpCookies) { storage = cookies }
            defaultRequest {
                headers.casHeaders()
                header(HttpHeaders.AcceptEncoding, "identity")
            }
        }
        client = if (engine == null) HttpClient(configure) else HttpClient(engine, configure)
    }

    private suspend fun load() {
        if (loaded) return
        val saved = persistence.load()
        cookies.restore(decodeCookies(saved.cookies.orEmpty()))
        state.value = WebVpnState(
            saved.policy,
            if (saved.account == null) WebVpnStage.Disconnected else WebVpnStage.Restoring,
            saved.account.orEmpty(),
            revision = state.value.revision + 1
        )
        loaded = true
    }

    suspend fun initialize() = mutex.withLock { load() }

    suspend fun setPolicy(policy: ConnectionPolicy) = mutex.withLock {
        load(); persistence.policy(policy)
        cancelChallengeInternal()
        state.value = state.value.copy(
            policy = policy,
            automaticProxyServices = emptySet(),
            message = null,
            revision = state.value.revision + 1
        )
    }

    suspend fun connection(service: NetworkService): ServiceConnection = mutex.withLock {
        load()
        if (!state.value.usesProxy(service)) {
            return@withLock ServiceConnection(ConnectionMode.Direct, identity(service))
        }
        ensureGateway()
        checkAccount()
        ServiceConnection(ConnectionMode.WebVpn, identity(service))
    }

    suspend fun fallback(service: NetworkService): ServiceConnection? = mutex.withLock {
        load()
        if (state.value.policy != ConnectionPolicy.Automatic) return@withLock null
        val current = state.value
        if (!current.usesProxy(service)) {
            state.value = current.copy(automaticProxyServices = current.automaticProxyServices + service)
        }
        ensureGateway()
        checkAccount()
        ServiceConnection(ConnectionMode.WebVpn, identity(service))
    }

    suspend fun requireAccount(account: String, service: NetworkService, saveCookies: Boolean? = null) = mutex.withLock {
        load()
        if (state.value.usesProxy(service)) {
            ensureGateway()
            checkAccount(account)
        }
        if (state.value.account == account && saveCookies != null) saveGatewayCookies = saveCookies
        businessAccount = account
    }

    private fun checkAccount(account: String? = businessAccount) {
        if (account != null && state.value.account != account) throw WebVpnAccountMismatchException()
    }

    fun releaseAccount() {
        businessAccount = null
    }

    private suspend fun ensureGateway() {
        if (state.value.stage == WebVpnStage.Restoring) {
            if (gatewayActive()) state.value = state.value.copy(stage = WebVpnStage.Connected)
            else expireInternal()
        }
        if (state.value.stage != WebVpnStage.Connected) {
            state.value =
                state.value.copy(message = WebVpnMessage.Local(Res.string.webvpn_required))
            throw WebVpnLoginRequiredException()
        }
    }

    private suspend fun gatewayActive(): Boolean = try {
        val response = client.get("${router.origin}/rump_frontend/getHomeParam/")
        response.status.isSuccess() &&
            json.parseToJsonElement(response.bodyAsText()).jsonObject["code"]?.jsonPrimitive?.content == "0"
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    suspend fun begin(account: String, password: String, saveCookies: Boolean = true) = mutex.withLock {
        load()
        if (account.isBlank() || password.isBlank()) {
            throw LoginInputException(Res.string.webvpn_credentials_required)
        }
        persistence.forget(state.value.account.takeIf(String::isNotBlank)); cookies.clear()
        if (businessAccount != account.trim()) businessAccount = null
        clearChallenge()
        saveGatewayCookies = saveCookies
        state.value = state.value.copy(
            account = account.trim(),
            stage = WebVpnStage.Connecting,
            message = null,
            captcha = null,
            revision = state.value.revision + 1,
            verificationMethod = null, verificationMethods = emptyList(),
            codeDelivery = null,
        )
        try {
            val response = follow(client.get("${router.origin}/rump_frontend/login/"))
            val form = CasPasswordForm.parse(response.bodyAsText())
                ?: error("认证页面格式已变化。")
            val action = router.redirect(
                response.request.url,
                form.action.ifBlank { response.request.url.toString() },
                ConnectionMode.WebVpn,
            )
            checkCasLogin(action)
            casProtocol = router.original(action).protocol
            passwordReferer = response.request.url
            pendingForm = action to form.credentials(state.value.account, password)
            val needsCaptcha = form.requiresCaptcha || run {
                val probe = client.get(requestUrl("/authserver/checkNeedCaptcha.htl")) {
                    parameter("username", state.value.account)
                    header(HttpHeaders.Referrer, response.request.url.toString())
                }
                check(probe.status.isSuccess())
                checkNotNull(casCaptchaRequired(probe.bodyAsText()))
            }
            if (needsCaptcha && form.usesSliderCaptcha) {
                fail(WebVpnMessage.Local(Res.string.cas_slider_required))
            } else if (needsCaptcha) {
                loadCaptcha()
            } else submitPassword("")
        } catch (cancelled: CancellationException) {
            abandonCancelled(); throw cancelled
        } catch (_: Exception) {
            fail(WebVpnMessage.Local(Res.string.webvpn_auth_failed))
        }
    }

    private suspend fun loadCaptcha() {
        val response = client.get(requestUrl("/authserver/getCaptcha.htl")) {
            parameter("t", Clock.System.now().toEpochMilliseconds())
            header(HttpHeaders.Referrer, checkNotNull(passwordReferer).toString())
        }
        check(response.status.isSuccess())
        val type = response.contentType()
        check(type == null || type.match(ContentType.Image.Any) || type.match(ContentType.Application.OctetStream))
        val bytes = response.readRawBytes()
        check(bytes.isNotEmpty())
        state.value = state.value.copy(stage = WebVpnStage.Captcha, captcha = bytes, message = null)
    }

    internal suspend fun refreshCaptcha(expectedRevision: Long) = mutex.withLock {
        if (state.value.revision != expectedRevision || state.value.stage != WebVpnStage.Captcha) return@withLock
        try {
            loadCaptcha()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state.value = state.value.copy(message = WebVpnMessage.Local(Res.string.webvpn_captcha_failed))
        }
    }

    suspend fun submitCaptcha(code: String) = mutex.withLock {
        if (state.value.stage != WebVpnStage.Captcha) throw WebVpnLoginRequiredException()
        try {
            state.value = state.value.copy(message = null); submitPassword(code.trim())
        } catch (cancelled: CancellationException) {
            abandonCancelled(); throw cancelled
        } catch (_: Exception) {
            fail(WebVpnMessage.Local(Res.string.webvpn_captcha_failed))
        }
    }

    private suspend fun submitPassword(captcha: String) {
        val (action, fields) = requireNotNull(pendingForm)
        val post = URLBuilder(action).apply { parameters["service"] = router.callback }.build()
        val response = follow(client.post(post) {
            casForm(fields + ("captcha" to captcha), checkNotNull(passwordReferer), router.origin)
        })
        pendingForm = null
        passwordReferer = null
        finishLogin(response)
    }

    private suspend fun finishLogin(response: HttpResponse) {
        if (gatewayActive()) {
            accept()
            return
        }
        val html = response.bodyAsText()
        val current = router.original(response.request.url)
        if (current.host == CAS_HOST && CasPasswordForm.parse(html) == null && isCasVerificationPage(current, html)) {
            val pending = CasChallenge.fromPage(current, html, router.callback, state.value.account)
            val callback = pending?.let { Url(it.service) }
            if (pending == null || callback == null || !router.isGateway(callback) ||
                callback.user != null || callback.password != null ||
                callback.encodedPath.trimEnd('/') != Url(router.callback).encodedPath.trimEnd('/')
            ) {
                fail(WebVpnMessage.Local(Res.string.cas_verification_unsupported))
                return
            }
            if (pending.methods.all { it in verifiedMethods }) {
                fail(WebVpnMessage.Local(Res.string.webvpn_auth_incomplete))
                return
            }
            verificationFailures = 0
            challenge = pending
            state.value = state.value.copy(
                stage = WebVpnStage.Verification, captcha = null, message = null,
                verificationMethod = pending.selected?.method, verificationMethods = pending.methods,
                codeDelivery = null,
            )
        } else {
            val message =
                Ksoup.parse(html).selectFirst("#showErrorTip, #msg, #errorMsg, .auth_error")?.text()
                    ?.take(180)?.takeIf(String::isNotBlank)
            fail(message?.let { WebVpnMessage.Remote(it) }
                ?: WebVpnMessage.Local(Res.string.webvpn_auth_incomplete))
        }
    }

    internal suspend fun selectVerification(method: CasVerificationMethod, expectedRevision: Long) = mutex.withLock {
        val current = state.value
        if (current.revision != expectedRevision || current.stage != WebVpnStage.Verification ||
            current.verificationMethod == method || challenge?.select(method) != true
        ) return@withLock
        state.value = current.copy(verificationMethod = method, codeDelivery = null, message = null)
    }

    internal suspend fun sendVerificationCode(expectedRevision: Long): CasCodeDelivery? = mutex.withLock {
        if (state.value.revision != expectedRevision || state.value.stage != WebVpnStage.Verification) return@withLock null
        val fields = challenge?.selected?.deliveryFields() ?: return@withLock null
        state.value = state.value.copy(message = null, codeDelivery = null)
        val delivery = try {
            verificationRequest(CAS_SEND_CODE_PATH, fields).casCodeDelivery()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CasCodeDelivery.Unconfirmed
        }
        state.value = state.value.copy(codeDelivery = delivery)
        delivery
    }

    suspend fun submitVerification(code: String, expectedRevision: Long? = null) = mutex.withLock {
        if (expectedRevision != null && state.value.revision != expectedRevision) return@withLock
        val pending = challenge?.selected?.takeIf { state.value.stage == WebVpnStage.Verification }
            ?: throw WebVpnLoginRequiredException()
        val otp = pending.method == CasVerificationMethod.Otp
        if (!pending.accepts(code)) {
            val message = if (otp) Res.string.webvpn_otp_required else Res.string.cas_verification_invalid
            state.value = state.value.copy(message = WebVpnMessage.Local(message))
            return@withLock
        }
        state.value = state.value.copy(message = null, codeDelivery = null)
        try {
            val response = verificationRequest(CAS_VERIFY_PATH, pending.submissionFields(code))
            check(response.status.isSuccess())
            val body = response.bodyAsText()
            if (!checkNotNull(casVerificationSucceeded(body))) {
                val message = if (otp) Res.string.webvpn_otp_invalid else Res.string.cas_verification_invalid
                val detail = casVerificationFailureDetail(body)
                val reason = detail?.let { WebVpnMessage.Remote(it) } ?: WebVpnMessage.Local(message)
                verificationFailures++
                if (verificationFailures >= 3) fail(reason) else state.value = state.value.copy(message = reason)
                return@withLock
            }
            verifiedMethods += pending.method
            challenge = null
            val landing = follow(client.get(requestUrl(CAS_LOGIN_PATH)) {
                parameter("service", pending.service)
            })
            finishLogin(landing)
        } catch (cancelled: CancellationException) {
            abandonCancelled(); throw cancelled
        } catch (_: Exception) {
            if (challenge == null) {
                fail(WebVpnMessage.Local(Res.string.webvpn_auth_incomplete))
            } else {
                val message = if (otp) Res.string.webvpn_otp_failed else Res.string.cas_verification_failed
                state.value = state.value.copy(message = WebVpnMessage.Local(message))
            }
        }
    }

    private suspend fun verificationRequest(path: String, fields: Map<String, String>): HttpResponse {
        val referer = requestUrl(CAS_LOGIN_PATH)
        return client.post(requestUrl(path)) {
            casForm(fields, referer, router.origin)
        }
    }

    private suspend fun requestUrl(path: String) =
        router.route(Url("${casProtocol.name}://$CAS_HOST$path"), ConnectionMode.WebVpn)

    private suspend fun checkCasLogin(url: Url) {
        check(router.isGateway(url) && url.user == null && url.password == null)
        val target = router.original(url)
        check(
            target.host == CAS_HOST && target.encodedPath == CAS_LOGIN_PATH &&
                target.protocol in setOf(URLProtocol.HTTP, URLProtocol.HTTPS) &&
                target.port == target.protocol.defaultPort && target.user == null && target.password == null
        )
    }

    private suspend fun accept() {
        clearChallenge()
        state.value = state.value.copy(
            stage = WebVpnStage.Connected, message = null, captcha = null,
            revision = state.value.revision + 1,
            verificationMethod = null, verificationMethods = emptyList(),
            codeDelivery = null,
        )
        persistGatewayCookies()
    }

    suspend fun saveCookies() = mutex.withLock {
        if (state.value.stage == WebVpnStage.Connected) persistGatewayCookies()
    }

    private suspend fun persistGatewayCookies() {
        if (saveGatewayCookies) persistence.save(state.value.account, encodeCookies(cookies.snapshot()))
    }

    suspend fun expired() = mutex.withLock { expireInternal() }
    private suspend fun expireInternal() {
        persistence.forget(state.value.account.takeIf(String::isNotBlank))
        cookies.clear()
        clearChallenge()
        state.value = state.value.copy(
            stage = WebVpnStage.Expired,
            captcha = null,
            message = WebVpnMessage.Local(Res.string.webvpn_expired),
            revision = state.value.revision + 1,
            verificationMethod = null, verificationMethods = emptyList(),
            codeDelivery = null,
        )
    }

    suspend fun disconnect() = mutex.withLock {
        load()
        expireInternal()
        state.value = state.value.copy(
            stage = WebVpnStage.Disconnected, message = null,
            account = "", automaticProxyServices = emptySet(),
        )
    }

    suspend fun forgetAccount(account: String) = mutex.withLock {
        load(); persistence.forget(account, requireRemoval = true)
        if (state.value.account == account) {
            cookies.clear()
            clearChallenge()
            state.value = state.value.copy(
                stage = WebVpnStage.Disconnected,
                account = "",
                captcha = null,
                revision = state.value.revision + 1,
                verificationMethod = null, verificationMethods = emptyList(),
                codeDelivery = null,
            )
        }
    }

    internal fun releaseChallenge(revision: Long) {
        // 登录页的 scope 此时可能已取消，清理由持有 Cookie 的会话完成。
        client.launch { cancelChallenge(revision) }
    }

    suspend fun cancelChallenge(expectedRevision: Long? = null) = mutex.withLock {
        if (expectedRevision == null || state.value.revision == expectedRevision) {
            cancelChallengeInternal()
        }
    }

    private suspend fun cancelChallengeInternal() {
        if (state.value.stage in setOf(
                WebVpnStage.Verification,
                WebVpnStage.Captcha,
                WebVpnStage.Connecting
            )
        ) {
            cookies.clear()
            clearChallenge()
            state.value = state.value.copy(
                stage = WebVpnStage.Disconnected,
                message = null,
                captcha = null,
                account = "",
                revision = state.value.revision + 1,
                verificationMethod = null, verificationMethods = emptyList(),
                codeDelivery = null,
            )
        }
    }

    private fun fail(message: WebVpnMessage) {
        clearChallenge()
        state.value = state.value.copy(
            stage = WebVpnStage.Failed, message = message, captcha = null,
            verificationMethod = null, verificationMethods = emptyList(), codeDelivery = null,
        )
    }

    private suspend fun abandonCancelled() = withContext(NonCancellable) {
        cookies.clear()
        clearChallenge()
        state.value = state.value.copy(
            stage = WebVpnStage.Disconnected,
            account = "",
            captcha = null,
            revision = state.value.revision + 1,
            verificationMethod = null, verificationMethods = emptyList(),
            codeDelivery = null,
        )
    }

    private fun clearChallenge() {
        verifiedMethods.clear()
        verificationFailures = 0
        passwordReferer = null
        pendingForm = null
        challenge = null
    }

    /** 显式处理 POST 302/303 和已确认的入口跳转；不执行网页脚本。 */
    private suspend fun follow(initial: HttpResponse): HttpResponse {
        var response = initial
        repeat(10) {
            val current = response.request.url
            if (router.isGateway(current) && current.encodedPath == CAS_BRIDGE_PATH && response.status.isSuccess()) {
                val destination = current.parameters.getAll("url")?.singleOrNull()?.takeIf(String::isNotBlank)
                val login = Url(checkNotNull(destination))
                checkCasLogin(login)
                response = client.get(login)
                return@repeat
            }
            val location = response.headers[HttpHeaders.Location]
            val httpRedirect = response.status.value in setOf(301, 302, 303, 307, 308)
            val htmlRedirect =
                if (!httpRedirect && response.contentType()?.match(ContentType.Text.Html) == true) {
                    val doc = Ksoup.parse(response.bodyAsText())
                    doc.selectFirst("a#url[href]")?.attr("href")?.takeIf(String::isNotBlank)
                        ?: doc.selectFirst("meta[http-equiv=refresh]")?.attr("content")
                            ?.substringAfter("url=", "")?.trim()?.trim('\'', '"')
                            ?.takeIf(String::isNotEmpty)
                } else null
            val next = if (httpRedirect) location else htmlRedirect
            if (next.isNullOrBlank()) return response
            val url = router.redirect(current, next, ConnectionMode.WebVpn)
            check(router.isGateway(url)) { "认证跳转离开 WebVPN 网关。" }
            if (httpRedirect && response.status.value in setOf(307, 308)) {
                check(response.request.method == HttpMethod.Get) { "不能向重定向地址重复提交认证表单。" }
            }
            response = client.get(url)
        }
        error("认证跳转次数过多。")
    }

    fun close() {
        client.close()
    }
}
