package com.chow.pomegranate.session

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

/**
 * 登录状态。
 */
sealed interface SessionState {
    /** 未登录。 */
    data object Inactive : SessionState

    /** 会话可供请求使用，恢复的 Cookie 由首次业务响应确认。 */
    data object Active : SessionState

    /** 登录状态已过期，且自动重新登录失败。 */
    data object Expired : SessionState
}

/**
 * 已保存的账号。
 *
 * @property userId 学号
 * @property isActive 是否为当前登录账号
 */
data class Account(
    val userId: String,
    val isActive: Boolean,
    val target: LoginTarget = LoginTarget.Both,
    val isDemo: Boolean = false,
)

enum class LoginTarget(val academic: Boolean, val secondClassroom: Boolean) {
    Both(true, true), Academic(true, false), SecondClassroom(false, true),
}

/** 本机用于读取个人数据的账号，与教务会话是否有效无关。 */
data class LocalAccount(val userId: String, val isDemo: Boolean = false)

/** 仅用于本次登录；密码不写入导航或页面保存状态。 */
data class LoginRequest(
    val userId: String,
    val password: String = "",
    val secondClassroomPassword: String = "",
    val captcha: String = "",
    val target: LoginTarget = LoginTarget.Both,
    val saveAccount: Boolean = true,
)

sealed interface SignInResult {
    data object Complete : SignInResult

    /** 登录成功，凭据库不可用，本次会话保留在内存中。 */
    data object CompleteWithoutSaving : SignInResult

    /** 教务已登录，第二课堂仍需要重试。 */
    data class SecondClassroomFailed(val reason: Exception, val saveFailed: Boolean = false) : SignInResult
}

/**
 * 会话管理器。
 *
 * 统一持有登录态与本地凭据，负责：
 * - 首次登录、启动恢复本地账号、按需登录；
 * - 登录过期后的透明重新登录；
 * - 多账号的切换与删除；
 * - Cookie 的持久化与恢复。
 */
interface SessionManager {
    /** 当前账号，未选择账号时为 `null`。 */
    val userId: StateFlow<String?>

    /** 当前登录状态。 */
    val state: StateFlow<SessionState>

    /** 与教务登录状态独立，第二课堂登录不会授予教务接口访问权限。 */
    val secondClassroomState: StateFlow<SessionState>
        get() = state

    /** 全部已保存账号，当前账号优先。 */
    val accounts: StateFlow<List<Account>>

    val localAccount: Flow<LocalAccount?>
        get() = combine(userId, accounts) { id, saved ->
            id?.let { LocalAccount(it, saved.any { account -> account.isActive && account.isDemo }) }
        }

    /** 返回验证码图片。 */
    suspend fun getCaptcha(): ByteArray

    /**
     * 登录并保存为账号。
     *
     * @param userId 学号
     * @param password 教务系统密码；传入空字符串时复用本地已保存的密码
     * @param secondClassroomPassword 第二课堂密码；传入空字符串时复用本地已保存的密码
     * @param captcha 手动填写的验证码；留空时由程序自动识别
     */
    suspend fun login(
        userId: String,
        password: String,
        secondClassroomPassword: String,
        captcha: String = "",
    )

    suspend fun signIn(request: LoginRequest): SignInResult

    /** 使用本次输入或该账号已保存的教务密码连接 WebVPN。无可用凭据时返回 false。 */
    suspend fun beginWebVpnForLogin(
        userId: String, password: String, saveAccount: Boolean = true, gatewayOnly: Boolean = false,
    ): Boolean = false

    /** 仅提供当前账号已有的统一身份认证密码，供用户主动登录校内服务。 */
    suspend fun currentAcademicPassword(userId: String): String? = null

    suspend fun awaitSecondClassroomLogin(): Boolean? =
        if (secondClassroomState.value == SessionState.Active) false else null

    /** 启动只恢复本地身份，首次访问在线功能时再恢复对应服务的会话。 */
    suspend fun autoLogin()

    /**
     * 切换到 [userId]。
     *
     * 切换本地身份并清理旧会话，各服务按需恢复。
     */
    suspend fun switchAccount(userId: String)

    /** 删除 [userId]；若删除的是当前账号，则自动切换到其他账号。 */
    suspend fun deleteAccount(userId: String)

    /**
     * 重新登录以恢复登录状态。
     *
     * 凭据缺失或需人工处理时抛出 [SessionExpiredException]，网络异常保留原始原因。
     */
    suspend fun refresh()

    /** 退出后保留账号列表，直至用户主动重新选择账号或登录。 */
    suspend fun logout()

    /** 登录代次用于合并同时发现失效的请求，也用于判断是否需要重新进入选课批次。 */
    val academicRevision: Long get() = 0

    suspend fun refreshIfCurrent(owner: String, revision: Long) {
        if (owner != userId.value) throw SessionExpiredException()
        if (revision == academicRevision) refresh()
    }

    /** 恢复后仍被拒绝，停止继续用相同凭据重登。 */
    suspend fun rejectAcademicSession(owner: String, revision: Long) = Unit

    /** 主动刷新可以跳过暂时性网络故障的冷却期。 */
    suspend fun prepareLogin(secondClassroom: Boolean, manual: Boolean): Boolean? =
        if (secondClassroom) awaitSecondClassroomLogin() else awaitLogin()

    /** 已就绪返回 false，本次恢复返回 true，需要用户处理时返回 null。 */
    suspend fun awaitLogin(): Boolean?
}
