package com.chow.pomegranate.ui.screen.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.Res
import com.chow.pomegranate.i18n.loginMessageResource
import com.chow.pomegranate.captcha
import com.chow.pomegranate.login_account_not_saved
import com.chow.pomegranate.login_failed
import com.chow.pomegranate.network.CasVerificationMethod
import com.chow.pomegranate.network.WebVpnAccountMismatchException
import com.chow.pomegranate.network.WebVpnLoginRequiredException
import com.chow.pomegranate.network.WebVpnMessage
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.network.WebVpnStage
import com.chow.pomegranate.password_required
import com.chow.pomegranate.second_classroom_sign_in_partial
import com.chow.pomegranate.session.LoginRequest
import com.chow.pomegranate.session.LoginTarget
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SignInResult
import com.chow.pomegranate.ui.component.CasFeedback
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

data class LoginError(
    val message: StringResource,
    val detail: String? = null,
    val detailResource: StringResource? = null,
)

internal data class SecondClassroomRetry(val userId: String, val error: LoginError)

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

    internal val secondClassroomRetry: StateFlow<SecondClassroomRetry?>
        field = MutableStateFlow(null)

    internal val verificationFeedback = CasFeedback()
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
    val currentUserId = sessionManager.userId
    private var target = LoginTarget.Both
    private var gatewayOnly = false
    private var captchaJob: Job? = null
    private var captchaVersion = 0
    private var pendingLogin: PendingWebVpnLogin? = null

    fun connectionChanged(target: LoginTarget = this.target, gatewayOnly: Boolean = false) {
        this.gatewayOnly = gatewayOnly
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
        if (gatewayOnly || !target.academic || isLoadingCaptcha.value || isLoggingIn.value || pendingLogin != null) return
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
                            errorEvents.trySend(failure.toLoginError(Res.string.captcha))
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
        onSuccess: (saveFailed: Boolean) -> Unit,
    ) {
        if (isLoggingIn.value || pendingLogin != null) return
        val retry = secondClassroomRetry.value
        val loginTarget = if (retry == null) target else LoginTarget.SecondClassroom
        this.target = loginTarget
        val account = retry?.userId ?: userId.trim()
        when {
            account.isBlank() -> {
                errorEvents.trySend(LoginError(Res.string.username_required))
                return
            }

            loginTarget.academic && password.isBlank() && accounts.value.none {
                it.userId == account && it.target.academic
            } -> {
                errorEvents.trySend(LoginError(Res.string.password_required))
                return
            }
        }

        val request = LoginRequest(
            userId = account,
            password = if (loginTarget.academic) password else "",
            secondClassroomPassword = secondClassroomPassword,
            captcha = if (loginTarget.academic) captcha else "",
            target = loginTarget,
            saveAccount = saveAccount,
        )
        runLogin(onSuccess) {
            if (gatewayOnly) return@runLogin beginWebVpn(request, password)
            try {
                signIn(request)
            } catch (_: WebVpnLoginRequiredException) {
                beginWebVpn(request, password)
            } catch (_: WebVpnAccountMismatchException) {
                beginWebVpn(request, password)
            }
        }
    }

    private suspend fun signIn(request: LoginRequest): SignInResult {
        val result = sessionManager.signIn(request)
        if (result is SignInResult.SecondClassroomFailed) {
            selectTarget(LoginTarget.SecondClassroom)
            secondClassroomRetry.value = SecondClassroomRetry(
                request.userId,
                result.reason.toLoginError(Res.string.second_classroom_sign_in_partial),
            )
        }
        return result
    }

    private suspend fun beginWebVpn(request: LoginRequest, password: String): SignInResult? {
        if (!sessionManager.beginWebVpnForLogin(request.userId, password, request.saveAccount, gatewayOnly)) {
            errorEvents.trySend(LoginError(Res.string.webvpn_credentials_required))
            return null
        }
        // 切换网关后，原教务会话的验证码已失效。
        return continueAfterWebVpn(request.copy(captcha = ""))
    }

    fun submitWebVpnVerification(code: String, onSuccess: (saveFailed: Boolean) -> Unit) {
        val pending = pendingLogin ?: return
        runLogin(onSuccess) {
            val state = webVpn.state.value
            if (state.revision != pending.revision || state.account != pending.request.userId) {
                discardPendingWebVpnLogin()
                errorEvents.trySend(LoginError(Res.string.webvpn_auth_failed))
                return@runLogin null
            }

            when (state.stage) {
                WebVpnStage.Verification -> webVpn.submitVerification(code.trim(), pending.revision)
                WebVpnStage.Captcha -> webVpn.submitCaptcha(code)
                else -> {
                    discardPendingWebVpnLogin()
                    errorEvents.trySend(LoginError(Res.string.webvpn_auth_failed))
                    return@runLogin null
                }
            }
            continueAfterWebVpn(pending.request)
        }
    }

    fun selectWebVpnVerification(method: CasVerificationMethod) {
        val pending = pendingLogin ?: return
        if (!isLoggingIn.value) viewModelScope.launch { webVpn.selectVerification(method, pending.revision) }
    }

    fun refreshWebVpnCaptcha() {
        val pending = pendingLogin ?: return
        runLogin(onSuccess = {}) {
            webVpn.refreshCaptcha(pending.revision)
            continueAfterWebVpn(pending.request)
        }
    }

    fun sendWebVpnVerificationCode() {
        val pending = pendingLogin ?: return
        runLogin(onSuccess = {}) {
            webVpn.sendVerificationCode(pending.revision)?.let(verificationFeedback::show)
            continueAfterWebVpn(pending.request)
        }
    }

    private suspend fun continueAfterWebVpn(request: LoginRequest): SignInResult? {
        val state = webVpn.state.value
        if (state.account == request.userId) {
            when (state.stage) {
                WebVpnStage.Connected -> {
                    discardPendingWebVpnLogin()
                    return if (gatewayOnly) SignInResult.Complete else signIn(request)
                }

                WebVpnStage.Captcha, WebVpnStage.Verification -> {
                    pendingLogin = PendingWebVpnLogin(request, state.revision)
                    isVerifyingWebVpn.value = true
                    state.message?.let { errorEvents.trySend(it.toLoginError()) }
                    return null
                }

                else -> Unit
            }
        }
        discardPendingWebVpnLogin()
        errorEvents.trySend(state.message?.toLoginError() ?: LoginError(Res.string.webvpn_auth_failed))
        return null
    }

    fun cancelWebVpnVerification() {
        if (isLoggingIn.value) return
        val revision = discardPendingWebVpnLogin() ?: return
        viewModelScope.launch { webVpn.cancelChallenge(revision) }
    }

    // 窗口变化和旋转会重建组合，只有导航条目真正移除时才结束这次认证。
    override fun onCleared() {
        discardPendingWebVpnLogin()?.let(webVpn::releaseChallenge)
        super.onCleared()
    }

    private fun discardPendingWebVpnLogin(): Long? {
        val revision = pendingLogin?.revision
        pendingLogin = null
        isVerifyingWebVpn.value = false
        return revision
    }

    private fun runLogin(onSuccess: (saveFailed: Boolean) -> Unit, block: suspend () -> SignInResult?) {
        if (isLoggingIn.value) return
        isLoggingIn.value = true
        clearCaptcha()
        viewModelScope.launch {
            var refreshAfterFailure = false
            try {
                runSuspendCatching { block() }.onSuccess { result ->
                    if (result == SignInResult.Complete || result == SignInResult.CompleteWithoutSaving) {
                        secondClassroomRetry.value = null
                        onSuccess(result == SignInResult.CompleteWithoutSaving)
                    } else if (result is SignInResult.SecondClassroomFailed && result.saveFailed) {
                        errorEvents.trySend(LoginError(Res.string.login_account_not_saved))
                    }
                }.onFailure { failure ->
                    val revision = discardPendingWebVpnLogin()
                    if (revision != null) webVpn.cancelChallenge(revision)
                    val retry = secondClassroomRetry.value
                    if (retry == null) {
                        errorEvents.trySend(failure.toLoginError(Res.string.login_failed))
                        refreshAfterFailure = true
                    } else {
                        secondClassroomRetry.value = retry.copy(
                            error = failure.toLoginError(Res.string.second_classroom_sign_in_partial)
                        )
                    }
                }
            } finally {
                isLoggingIn.value = false
            }
            if (refreshAfterFailure) refreshCaptcha()
        }
    }

    private fun Throwable.toLoginError(title: StringResource): LoginError {
        val resource = loginMessageResource
        return if (resource == null) LoginError(title, message) else LoginError(title, detailResource = resource)
    }

    private fun WebVpnMessage.toLoginError(): LoginError = when (this) {
        is WebVpnMessage.Local -> LoginError(resource)
        is WebVpnMessage.Remote -> LoginError(Res.string.webvpn_auth_failed, text)
    }

    private class PendingWebVpnLogin(val request: LoginRequest, val revision: Long)
}
