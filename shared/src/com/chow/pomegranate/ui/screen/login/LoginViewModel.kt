package com.chow.pomegranate.ui.screen.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.Res
import com.chow.pomegranate.captcha
import com.chow.pomegranate.login_failed
import com.chow.pomegranate.network.WebVpnAccountMismatchException
import com.chow.pomegranate.network.WebVpnLoginRequiredException
import com.chow.pomegranate.network.WebVpnMessage
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.network.WebVpnStage
import com.chow.pomegranate.password_required
import com.chow.pomegranate.session.LoginRequest
import com.chow.pomegranate.session.LoginTarget
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.username_required
import com.chow.pomegranate.utils.runSuspendCatching
import com.chow.pomegranate.webvpn_auth_failed
import com.chow.pomegranate.webvpn_credentials_required
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.koin.core.annotation.KoinViewModel

data class LoginError(val message: StringResource, val detail: String? = null)

/** 登录页 ViewModel。 */
@KoinViewModel
class LoginViewModel(
    private val sessionManager: SessionManager,
    private val webVpn: WebVpnSession,
) : ViewModel() {
    val isLoggingIn: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val isVerifyingWebVpn: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val errorEvents = Channel<LoginError>(Channel.BUFFERED)
    val errors = errorEvents.receiveAsFlow()

    /** 验证码图片，为空表示未获取。 */
    val captcha: StateFlow<ByteArray?>
        field = MutableStateFlow<ByteArray?>(null)

    /** 用户手动填写的验证码；留空时由程序自动识别。 */
    val captchaText: StateFlow<String>
        field = MutableStateFlow("")

    val isLoadingCaptcha: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val accounts = sessionManager.accounts
    val connectionState = webVpn.state
    private var target = LoginTarget.Both
    private var captchaJob: Job? = null
    private var captchaVersion = 0
    private var pendingLogin: PendingWebVpnLogin? = null

    fun connectionChanged(target: LoginTarget = this.target) {
        this.target = target
        clearCaptcha()
        refreshCaptcha()
    }

    fun selectTarget(target: LoginTarget) {
        this.target = target
        if (!target.academic) clearCaptcha()
        else if (captcha.value == null) refreshCaptcha()
    }

    private fun clearCaptcha() {
        captchaVersion++
        captchaJob?.cancel()
        isLoadingCaptcha.value = false
        captcha.value = null
        captchaText.value = ""
    }

    /** 刷新教务验证码，WebVPN 验证期间不发起教务请求。 */
    fun refreshCaptcha() {
        if (!target.academic || isLoadingCaptcha.value || isLoggingIn.value || pendingLogin != null) return
        isLoadingCaptcha.value = true
        val version = ++captchaVersion
        captchaJob = viewModelScope.launch {
            captcha.value = null
            captchaText.value = ""
            try {
                runSuspendCatching { sessionManager.getCaptcha() }
                    .onSuccess { if (version == captchaVersion) captcha.value = it }
                    .onFailure { failure ->
                        if (version == captchaVersion &&
                            failure !is WebVpnLoginRequiredException && failure !is WebVpnAccountMismatchException
                        ) {
                            errorEvents.trySend(LoginError(Res.string.captcha, failure.message))
                        }
                    }
            } finally {
                if (version == captchaVersion) isLoadingCaptcha.value = false
            }
        }
    }

    /** WebVPN 与教务使用同一次输入。仅登录第二课堂时另收集统一身份认证密码。 */
    fun login(
        userId: String,
        password: String,
        secondClassroomPassword: String,
        captcha: String,
        target: LoginTarget = this.target,
        saveAccount: Boolean = true,
        onSuccess: () -> Unit,
    ) {
        if (isLoggingIn.value || pendingLogin != null) return
        this.target = target
        val account = userId.trim()
        when {
            account.isBlank() -> {
                errorEvents.trySend(LoginError(Res.string.username_required))
                return
            }

            target.academic && password.isBlank() && accounts.value.none {
                it.userId == account && it.target.academic
            } -> {
                errorEvents.trySend(LoginError(Res.string.password_required))
                return
            }
        }

        val request = LoginRequest(
            userId = account,
            password = if (target.academic) password else "",
            secondClassroomPassword = secondClassroomPassword,
            captcha = captcha,
            target = target,
            saveAccount = saveAccount,
        )
        runLogin(onSuccess) {
            try {
                sessionManager.signIn(request)
                true
            } catch (_: WebVpnLoginRequiredException) {
                beginWebVpn(request, password)
            } catch (_: WebVpnAccountMismatchException) {
                beginWebVpn(request, password)
            }
        }
    }

    private suspend fun beginWebVpn(request: LoginRequest, password: String): Boolean {
        if (!sessionManager.beginWebVpnForLogin(request.userId, password, request.saveAccount)) {
            errorEvents.trySend(LoginError(Res.string.webvpn_credentials_required))
            return false
        }
        // 切换网关后，原教务会话的验证码已失效。
        return continueAfterWebVpn(request.copy(captcha = ""))
    }

    fun submitWebVpnVerification(code: String, onSuccess: () -> Unit) {
        val pending = pendingLogin ?: return
        runLogin(onSuccess) {
            val state = webVpn.state.value
            if (state.revision != pending.revision || state.account != pending.request.userId) {
                discardPendingWebVpnLogin()
                errorEvents.trySend(LoginError(Res.string.webvpn_auth_failed))
                return@runLogin false
            }

            when (state.stage) {
                WebVpnStage.Otp -> webVpn.submitOtp(code.trim())
                WebVpnStage.Captcha -> webVpn.submitCaptcha(code)
                else -> {
                    discardPendingWebVpnLogin()
                    errorEvents.trySend(LoginError(Res.string.webvpn_auth_failed))
                    return@runLogin false
                }
            }
            continueAfterWebVpn(pending.request)
        }
    }

    private suspend fun continueAfterWebVpn(request: LoginRequest): Boolean {
        val state = webVpn.state.value
        if (state.account == request.userId) {
            when (state.stage) {
                WebVpnStage.Connected -> {
                    discardPendingWebVpnLogin()
                    sessionManager.signIn(request)
                    return true
                }

                WebVpnStage.Captcha, WebVpnStage.Otp -> {
                    pendingLogin = PendingWebVpnLogin(request, state.revision)
                    isVerifyingWebVpn.value = true
                    state.message?.let { errorEvents.trySend(it.toLoginError()) }
                    return false
                }

                else -> Unit
            }
        }
        discardPendingWebVpnLogin()
        errorEvents.trySend(state.message?.toLoginError() ?: LoginError(Res.string.webvpn_auth_failed))
        return false
    }

    fun cancelWebVpnVerification() {
        if (isLoggingIn.value) return
        val revision = discardPendingWebVpnLogin() ?: return
        viewModelScope.launch { cancelWebVpnChallenge(revision) }
    }

    internal suspend fun cancelWebVpnChallenge(revision: Long) {
        webVpn.cancelChallenge(revision)
    }

    /** 返回本页所发起的挑战标识，供页面离开时清理。 */
    internal fun discardPendingWebVpnLogin(): Long? {
        val revision = pendingLogin?.revision
        pendingLogin = null
        isVerifyingWebVpn.value = false
        return revision
    }

    private fun runLogin(onSuccess: () -> Unit, block: suspend () -> Boolean) {
        if (isLoggingIn.value) return
        isLoggingIn.value = true
        clearCaptcha()
        viewModelScope.launch {
            var refreshAfterFailure = false
            try {
                runSuspendCatching { block() }.onSuccess { signedIn ->
                    if (signedIn) onSuccess()
                }.onFailure { failure ->
                    val revision = discardPendingWebVpnLogin()
                    if (revision != null) webVpn.cancelChallenge(revision)
                    errorEvents.trySend(LoginError(Res.string.login_failed, failure.message))
                    refreshAfterFailure = true
                }
            } finally {
                isLoggingIn.value = false
            }
            if (refreshAfterFailure) refreshCaptcha()
        }
    }

    private fun WebVpnMessage.toLoginError(): LoginError = when (this) {
        is WebVpnMessage.Local -> LoginError(resource)
        is WebVpnMessage.Remote -> LoginError(Res.string.webvpn_auth_failed, text)
    }

    private class PendingWebVpnLogin(val request: LoginRequest, val revision: Long)
}
