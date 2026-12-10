package com.chow.pomegranate.session

import com.chow.pomegranate.Res
import com.chow.pomegranate.data.local.ExtracurricularSessionDao
import com.chow.pomegranate.data.local.UserDao
import com.chow.pomegranate.data.local.UserEntity
import com.chow.pomegranate.login_captcha_invalid
import com.chow.pomegranate.login_captcha_manual_entry_required
import com.chow.pomegranate.network.ConnectionChangedException
import com.chow.pomegranate.network.WebVpnAccountMismatchException
import com.chow.pomegranate.network.WebVpnLoginRequiredException
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.password_required
import com.chow.pomegranate.please_retry
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.internal.decodeCookies
import com.chow.pomegranate.service.academic.affairs.internal.encodeCookies
import com.chow.pomegranate.service.academic.affairs.model.LoginParam
import com.chow.pomegranate.service.academic.affairs.model.LoginResult
import com.chow.pomegranate.service.extracurricular.api.ExtracurricularActivity
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.tool.ocr.OcrEngine
import com.chow.pomegranate.tool.ocr.OcrUnavailableException
import com.chow.pomegranate.username_required
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.Single
import kotlin.time.Clock

/**
 * 会话管理器实现。
 *
 * @param auth 教务系统认证模块
 * @param extracurricularActivity 第二课堂
 * @param sessionApiClient 原始 Http 客户端，绕过会话拦截，用于登出与会话校验，避免递归重登
 * @param cookieStorage Cookie 仓库
 * @param captchaSession 手填验证码的独立会话
 * @param userDao 用户 DAO
 * @param ocrEngine 验证码识别引擎
 * @param secureStore 平台安全存储
 */
@Single(binds = [SessionManagerImpl::class])
class SessionManagerImpl(
    private val auth: AcademicAffairs.Auth,
    private val extracurricularActivity: ExtracurricularActivity,
    private val sessionApiClient: SessionApiClient,
    private val cookieStorage: CookieStorage,
    private val captchaSession: AcademicCaptchaSession,
    private val userDao: UserDao,
    private val extracurricularSessionDao: ExtracurricularSessionDao,
    private val ocrEngine: OcrEngine,
    private val secureStore: SecureStore,
    private val webVpn: WebVpnSession? = null,
) : SessionManager {
    /** 防止并发登录。 */
    private val mutex = Mutex()

    /** 账号列表使用的协程作用域。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val userId: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    private val allowSavedAccount = MutableStateFlow(true)

    override val localAccount =
        combine(userId, userDao.observeActiveUserId(), allowSavedAccount) { sessionId, savedId, allowSaved ->
            (sessionId ?: savedId.takeIf { allowSaved })?.let { LocalAccount(it) }
        }

    override val state: StateFlow<SessionState>
        field = MutableStateFlow<SessionState>(SessionState.Inactive)

    override val secondClassroomState: StateFlow<SessionState>
        field = MutableStateFlow<SessionState>(SessionState.Inactive)

    private var activeLogin: LoginRequest? = null

    override val accounts: StateFlow<List<Account>> = userDao.observeAll()
        .map { users -> users.map { Account(it.userId, it.isActive, savedTarget(it.userId)) } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    override suspend fun getCaptcha(): ByteArray = mutex.withLock { captchaSession.getCaptcha() }

    override suspend fun login(
        userId: String,
        password: String,
        secondClassroomPassword: String,
        captcha: String
    ) {
        signIn(LoginRequest(userId, password, secondClassroomPassword, captcha))
    }

    override suspend fun signIn(request: LoginRequest): SignInResult {
        if (request.userId.isBlank()) throw LoginInputException(Res.string.username_required)
        return mutex.withLock {
            webVpn?.requireAccount(request.userId, saveCookies = request.saveAccount)
            val previous = activeLogin?.takeIf { it.userId == request.userId }
            val saved = userDao.user(request.userId)
            val resolved = request.copy(
                password = if (request.target.academic) request.password.ifBlank {
                    secureStore.get(
                        request.userId
                    ).orEmpty()
                } else "",
                secondClassroomPassword = if (request.target.secondClassroom) request.secondClassroomPassword.ifBlank {
                    secondClassroomPasswordFor(
                        saved
                    )
                }.ifBlank { request.userId } else "",
            )
            if (resolved.target.academic && resolved.password.isBlank()) {
                throw LoginInputException(Res.string.password_required)
            }
            val result = establish(
                resolved.userId,
                resolved.password,
                resolved.secondClassroomPassword,
                if (resolved.target.academic) cookiesFor(saved) else "",
                resolved.captcha,
                resolved.target
            )
            val signedIn = if (result is SignInResult.SecondClassroomFailed) {
                resolved.copy(target = LoginTarget.Academic, secondClassroomPassword = "")
            } else resolved
            var saveFailed = false
            if (signedIn.saveAccount) {
                try {
                    persist(signedIn.userId, signedIn.password, signedIn.secondClassroomPassword, signedIn.target)
                } catch (_: SecureStoreUnavailableException) {
                    saveFailed = true
                }
            }
            if (!signedIn.saveAccount || saveFailed) userDao.setActive("")
            activeLogin = signedIn.copy(
                captcha = "", target = mergeTargets(previous?.target, signedIn.target),
                password = if (signedIn.target.academic) signedIn.password else previous?.password.orEmpty(),
                secondClassroomPassword = if (signedIn.target.secondClassroom) {
                    signedIn.secondClassroomPassword
                } else previous?.secondClassroomPassword.orEmpty(),
                saveAccount = signedIn.saveAccount && !saveFailed && previous?.saveAccount != false,
            )
            when {
                !saveFailed -> result
                result is SignInResult.SecondClassroomFailed -> result.copy(saveFailed = true)
                else -> SignInResult.CompleteWithoutSaving
            }
        }
    }

    override suspend fun beginWebVpnForLogin(userId: String, password: String, saveAccount: Boolean): Boolean {
        val vpn = webVpn ?: return false
        return mutex.withLock {
            val activePassword = activeLogin?.takeIf { it.userId == userId }?.password.orEmpty()
            val resolvedPassword = password.ifBlank { activePassword.ifBlank { secureStore.get(userId).orEmpty() } }
            if (resolvedPassword.isBlank()) return@withLock false
            if (this.userId.value != userId || state.value != SessionState.Active) {
                logout(requireCookieRemoval = false)
            }
            vpn.begin(userId, resolvedPassword, saveCookies = saveAccount)
            true
        }
    }

    override suspend fun autoLogin() {
        val user = userDao.activeUser() ?: return
        mutex.withLock {
            try {
                webVpn?.requireAccount(user.userId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@withLock
            }
            val credentials = credentialsFor(user)
            if (this.userId.value == user.userId &&
                (!credentials.target.academic || state.value == SessionState.Active) &&
                (!credentials.target.secondClassroom || secondClassroomState.value == SessionState.Active)
            ) return@withLock
            if (credentials.target.academic && restoreAndValidate(user)) return@withLock
            if (credentials.target.academic && credentials.password.isBlank()) return@withLock
            try {
                establish(
                    user.userId,
                    credentials.password,
                    credentials.secondClassroomPassword,
                    if (credentials.target.academic) cookiesFor(user) else "",
                    target = credentials.target
                )
                activeLogin = credentials
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (credentials.target.academic) state.value = SessionState.Inactive
                if (credentials.target.secondClassroom) secondClassroomState.value =
                    SessionState.Inactive
            }
        }
    }

    override suspend fun switchAccount(userId: String) {
        mutex.withLock {
            val user = userDao.user(userId) ?: error("账号不存在。")
            switchAccountInternal(user)
        }
    }

    override suspend fun deleteAccount(userId: String): Unit = mutex.withLock {
        val wasActive = this.userId.value == userId || userDao.user(userId)?.isActive == true

        secureStore.remove(userId)
        secureStore.remove(cookieKey(userId))
        secureStore.remove(secondClassroomPasswordKey(userId))
        secureStore.remove(loginTargetKey(userId))
        webVpn?.forgetAccount(userId)
        if (wasActive) {
            state.value = SessionState.Inactive
            secondClassroomState.value = SessionState.Inactive
            cookieStorage.clear()
            this.userId.value = null
            activeLogin = null
        }
        userDao.removeAccount(userId)
        extracurricularSessionDao.remove(userId)

        if (!wasActive) return@withLock

        // 当前账号被删除，回退到其他账号
        userDao.users().firstOrNull()?.let { next ->
            runCatching { switchAccountInternal(next) }
        }
    }

    override suspend fun refresh() {
        mutex.withLock {
            // 其他请求等到锁时，前一次自动重登可能已经失败。
            if (state.value == SessionState.Expired) throw SessionExpiredException()
            val credentials = activeLogin ?: userDao.activeUser()?.let { credentialsFor(it) }
            ?: throw SessionExpiredException()
            if (!credentials.target.academic || credentials.password.isBlank()) throw SessionExpiredException()
            try {
                val saved = userDao.user(credentials.userId)
                establish(
                    credentials.userId,
                    credentials.password,
                    credentials.secondClassroomPassword,
                    cookiesFor(saved),
                    target = credentials.target
                )
                if (credentials.saveAccount) persist(
                    credentials.userId,
                    credentials.password,
                    credentials.secondClassroomPassword,
                    credentials.target
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value = SessionState.Expired; throw SessionExpiredException()
            }
        }
    }

    override suspend fun logout() = logout(requireCookieRemoval = true)

    private suspend fun logout(requireCookieRemoval: Boolean) {
        val loggedOutUserId = userId.value

        // 服务端登出失败不应阻塞本地登出
        if (state.value == SessionState.Active) runCatching { auth.logout() }

        cookieStorage.clear()
        captchaSession.clear()
        if (requireCookieRemoval) allowSavedAccount.value = false
        userId.value = null
        state.value = SessionState.Inactive
        secondClassroomState.value = SessionState.Inactive
        activeLogin = null
        extracurricularActivity.auth.restore("", "")
        webVpn?.releaseAccount()

        // 同时清掉持久化的 Cookie：只清内存罐的话，下次启动会拿旧 Cookie
        // 直接恢复成已登录，公共设备上等于没登出。
        if (loggedOutUserId != null) {
            try {
                secureStore.remove(cookieKey(loggedOutUserId))
            } catch (failure: SecureStoreUnavailableException) {
                if (requireCookieRemoval) throw failure
            }
        }
    }

    override suspend fun awaitLogin(): Boolean? {
        // 已经登录，无需等待
        if (state.value == SessionState.Active) return false

        // 没有任何可自动登录的账号，直接返回，由调用方提示手动登录
        if (activeLogin?.target == LoginTarget.SecondClassroom) return null
        val user = userDao.activeUser() ?: return null
        if (!savedTarget(user.userId).academic || secureStore.get(user.userId)
                .isNullOrBlank()
        ) return null

        state.first { it == SessionState.Active }

        return true
    }

    override suspend fun awaitSecondClassroomLogin(): Boolean? {
        when (secondClassroomState.value) {
            SessionState.Active -> return false
            SessionState.Expired -> return null
            SessionState.Inactive -> Unit
        }
        val credentials =
            activeLogin ?: userDao.activeUser()?.let { credentialsFor(it) } ?: return null
        if (!credentials.target.secondClassroom) return null
        val completed = secondClassroomState.first { it != SessionState.Inactive }
        return if (completed == SessionState.Active) true else null
    }

    /**
     * 执行一次完整的登录流程，成功后更新登录态。
     *
     * @param userId 学号
     * @param password 教务系统密码
     * @param secondClassroomPassword 第二课堂密码
     * @param savedCookies 本地已保存的 Cookie，登录前先恢复以复用服务端会话
     * @param captcha 手动填写的验证码；留空时由程序自动识别
     */
    private suspend fun establish(
        userId: String,
        password: String,
        secondClassroomPassword: String,
        savedCookies: String,
        captcha: String = "",
        target: LoginTarget = LoginTarget.Both,
    ): SignInResult {
        val sameUser = this.userId.value == userId
        if (target == LoginTarget.SecondClassroom) {
            // 第二课堂完全独立：不获取验证码、不校验教务 Cookie、不调用教务认证。
            loginSecondClassroom(userId, secondClassroomPassword)
            if (!sameUser) {
                cookieStorage.clear(); state.value = SessionState.Inactive
            }
            this.userId.value = userId
            allowSavedAccount.value = true
            secondClassroomState.value = SessionState.Active
            userDao.setActive(userId)
            return SignInResult.Complete
        }
        // 手填验证码必须提交给取图时的直连会话。WebVPN 的 Cookie 由网关单独管理。
        if (!sameUser) state.value = SessionState.Inactive
        val captchaCookies = if (captcha.isBlank()) emptyList() else captchaSession.takeCookies()
        cookieStorage.restore(captchaCookies.ifEmpty { decodeCookies(savedCookies) })

        // 用户手填的验证码不重试，自动识别的允许重试一次
        attemptLogin(
            userId = userId,
            password = password,
            retryOnCaptchaError = captcha.isBlank(),
            captcha = captcha,
        )

        userDao.setActive(userId)

        if (!sameUser) {
            extracurricularActivity.auth.restore("", "")
            secondClassroomState.value = SessionState.Inactive
        }
        this.userId.value = userId
        allowSavedAccount.value = true
        state.value = SessionState.Active

        if (!target.secondClassroom) return SignInResult.Complete
        return try {
            loginSecondClassroom(userId, secondClassroomPassword)
            secondClassroomState.value = SessionState.Active
            SignInResult.Complete
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            secondClassroomState.value = SessionState.Expired
            SignInResult.SecondClassroomFailed(failure)
        }
    }

    /**
     * 提交一次登录请求。
     *
     * @param retryOnCaptchaError 验证码识别错误时是否重新识别并重试
     * @param captcha 手动填写的验证码；留空时由程序自动识别
     */
    private suspend fun attemptLogin(
        userId: String,
        password: String,
        retryOnCaptchaError: Boolean,
        captcha: String = "",
    ) {
        val resolvedCaptcha = resolveCaptcha(captcha)
        webVpn?.requireAccount(userId)

        when (val result = auth.login(LoginParam(userId, password, resolvedCaptcha))) {
            is LoginResult.Success -> Unit

            is LoginResult.Fail.CaptchaError -> {
                if (retryOnCaptchaError) {
                    attemptLogin(userId, password, retryOnCaptchaError = false)
                } else {
                    val message = if (captcha.isBlank()) {
                        Res.string.login_captcha_manual_entry_required
                    } else Res.string.login_captcha_invalid
                    throw LoginException(message)
                }
            }

            is LoginResult.Fail.Unknow -> when (val failure = result.throwable) {
                is WebVpnLoginRequiredException, is WebVpnAccountMismatchException,
                is ConnectionChangedException, is LoginException -> throw failure

                else -> {
                    val detail = failure.message?.takeIf { it.isNotBlank() }
                    throw if (detail == null) LoginException(Res.string.please_retry) else LoginException(detail)
                }
            }
        }
    }

    /**
     * 返回本次登录使用的验证码。
     *
     * @param captcha 用户手动填写的验证码，为空时从服务端获取并自动识别
     */
    private suspend fun resolveCaptcha(captcha: String): String {
        if (captcha.isNotBlank()) return captcha.filter { it.isLetterOrDigit() }

        if (!ocrEngine.isAvailable()) throw LoginException(Res.string.login_captcha_manual_entry_required)

        val image = auth.getCaptcha()
        val recognized = try {
            ocrEngine.recognize(image)
        } catch (failure: OcrUnavailableException) {
            throw LoginException(Res.string.login_captcha_manual_entry_required, failure)
        }

        // 验证码只包含数字与字母，过滤掉识别噪声
        return recognized.filter { it.isLetterOrDigit() }
    }

    /** 持久化账号信息。 */
    private suspend fun persist(
        userId: String,
        password: String,
        secondClassroomPassword: String,
        target: LoginTarget = LoginTarget.Both,
    ) {
        val saved = userDao.user(userId)
        secureStore.putAll(buildMap {
            put(loginTargetKey(userId), mergeTargets(saved?.let { savedTarget(userId) }, target).name)
            if (target.academic) {
                put(userId, password)
                put(cookieKey(userId), encodeCookies(cookieStorage.snapshot()))
            }
            if (secondClassroomPassword.isNotBlank()) {
                put(secondClassroomPasswordKey(userId), secondClassroomPassword)
            }
        })

        userDao.save(
            UserEntity(
                userId = userId,
                secondClassroomPassword = "",
                cookies = "",
                isActive = true,
                savedAt = saved?.savedAt ?: Clock.System.now().toEpochMilliseconds(),
            ),
        )

        // 保存 Cookie 之后再次确认当前账号唯一
        userDao.setActive(userId)
    }

    /**
     * 复用 [user] 已保存的 Cookie 并校验登录状态。
     *
     * @return 校验通过返回 `true`
     */
    private suspend fun restoreAndValidate(user: UserEntity): Boolean {
        val sameUser = userId.value == user.userId
        if (!sameUser) state.value = SessionState.Inactive
        cookieStorage.restore(decodeCookies(cookiesFor(user)))

        if (!validate()) return false

        userDao.setActive(user.userId)
        if (!sameUser) extracurricularActivity.auth.restore("", "")
        this.userId.value = user.userId
        allowSavedAccount.value = true
        state.value = SessionState.Active

        val credentials = credentialsFor(user)
        activeLogin = credentials
        secondClassroomState.value = SessionState.Inactive
        if (credentials.target.secondClassroom) {
            try {
                loginSecondClassroom(user.userId, credentials.secondClassroomPassword)
                secondClassroomState.value = SessionState.Active
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                secondClassroomState.value = SessionState.Expired
            }
        }
        return true
    }

    /**
     * 登录第二课堂并保存会话。
     *
     * 第二课堂的接口依赖登录返回的会话 ID 与 `X-token`，重启后无法从 Cookie 恢复，
     * 因此每次应用启动或切换账号都会重新登录一次。
     */
    private suspend fun loginSecondClassroom(
        userId: String,
        password: String,
    ) {
        webVpn?.requireAccount(userId)
        extracurricularActivity.auth.login(userId, password)

        // 会话 ID 只在本次进程内由客户端使用，重启后仍须重新登录；不落盘。
        extracurricularSessionDao.remove(userId)
    }

    /**
     * 校验当前 Cookie 是否仍然有效。
     *
     * 通过原始客户端访问课表接口：未登录时服务端会重定向到登录页，
     * 由 [isLoginPage] 识别后即视为失效。
     */
    private suspend fun validate(): Boolean = runCatching {
        val response = sessionApiClient.client.get("/jsxsd/xskb/xskb_list.do") {
            parameter("xnxq01id", Semester.now())
        }

        !response.isLoginPage()
    }.getOrDefault(false)

    /** 切换账号，供删除账号后回退使用。 */
    private suspend fun switchAccountInternal(user: UserEntity) {
        webVpn?.requireAccount(user.userId)
        val credentials = credentialsFor(user)
        if (credentials.target.academic && restoreAndValidate(user)) return
        if (credentials.target.academic && credentials.password.isBlank()) throw SessionExpiredException()
        establish(
            user.userId, credentials.password, credentials.secondClassroomPassword,
            if (credentials.target.academic) cookiesFor(user) else "", target = credentials.target
        )
        activeLogin = credentials
    }

    private fun savedTarget(userId: String): LoginTarget =
        secureStore.get(loginTargetKey(userId))
            ?.let { value -> LoginTarget.entries.firstOrNull { it.name == value } }
            ?: LoginTarget.Both

    private fun mergeTargets(previous: LoginTarget?, current: LoginTarget): LoginTarget = when {
        (previous?.academic == true || current.academic) && (previous?.secondClassroom == true || current.secondClassroom) -> LoginTarget.Both
        previous?.academic == true || current.academic -> LoginTarget.Academic
        else -> LoginTarget.SecondClassroom
    }

    private suspend fun credentialsFor(user: UserEntity): LoginRequest {
        val target = savedTarget(user.userId)
        return LoginRequest(
            user.userId,
            if (target.academic) secureStore.get(user.userId).orEmpty() else "",
            if (target.secondClassroom) resolvedSecondClassroomPassword(user) else "",
            target = target
        )
    }

    /** 返回账号的第二课堂密码，缺省为学号，并迁移旧版 Room 字段。 */
    private suspend fun resolvedSecondClassroomPassword(user: UserEntity): String =
        secondClassroomPasswordFor(user)

    private suspend fun secondClassroomPasswordFor(user: UserEntity?): String {
        val userId = user?.userId ?: return ""

        // 空串不是有效密码：否则缺省逻辑（默认使用学号）会被一条空记录挡住
        secureStore.get(secondClassroomPasswordKey(userId))
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        val password = user.secondClassroomPassword.ifBlank { userId }
        if (user.secondClassroomPassword.isNotBlank()) {
            try {
                secureStore.put(secondClassroomPasswordKey(userId), password)
            } catch (_: SecureStoreUnavailableException) {
                return password
            }
            userDao.save(user.copy(secondClassroomPassword = ""))
        }
        return password
    }

    /** 从安全存储读取 Cookie，并在首次访问时迁移旧版 Room 数据。 */
    private suspend fun cookiesFor(user: UserEntity?): String {
        val userId = user?.userId ?: return ""
        secureStore.get(cookieKey(userId))?.let { return it }
        if (user.cookies.isNotBlank()) {
            try {
                secureStore.put(cookieKey(userId), user.cookies)
            } catch (_: SecureStoreUnavailableException) {
                return user.cookies
            }
            userDao.save(user.copy(cookies = ""))
        }
        return user.cookies
    }

    private companion object {
        fun loginTargetKey(userId: String) = "login-target:$userId"
        fun cookieKey(userId: String) = "cookies:$userId"

        fun secondClassroomPasswordKey(userId: String) = "second-classroom-password:$userId"
    }
}
