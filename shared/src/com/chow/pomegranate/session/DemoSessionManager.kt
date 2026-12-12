package com.chow.pomegranate.session

import com.chow.pomegranate.repository.DemoModeRepository
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn

/** 演示会话仅存在于内存中，不读写真实账号、密码或 Cookie。 */
class DemoSessionManager(
    private val real: SessionManager,
    private val demo: MockAcademicAffairs,
    private val mode: DemoModeRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) : SessionManager {
    private val demoUserId = MutableStateFlow(MockAcademicAffairs.USER_ID)
    private val demoAccounts = List(12) { index ->
        Account(
            if (index == 0) MockAcademicAffairs.USER_ID else "demo-${
                index.toString().padStart(2, '0')
            }",
            false, LoginTarget.entries[index % LoginTarget.entries.size], isDemo = true
        )
    }
    override val userId =
        combine(mode.enabled, real.userId, demoUserId) { enabled, userId, demoId ->
            when (enabled) {
                true -> demoId
                false -> userId
                null -> null
            }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    override val state = combine(mode.enabled, real.state) { enabled, state ->
        when (enabled) {
            true -> SessionState.Active
            false -> state
            null -> SessionState.Inactive
        }
    }.stateIn(scope, SharingStarted.Eagerly, SessionState.Inactive)

    override val accounts =
        combine(mode.enabled, real.accounts, demoUserId) { enabled, accounts, demoId ->
            if (enabled == true) demoAccounts.map { it.copy(isActive = it.userId == demoId) }
                .sortedByDescending { it.isActive } else accounts
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val localAccount = combine(mode.enabled, real.localAccount, demoUserId) { enabled, account, demoId ->
        when (enabled) {
            true -> LocalAccount(demoId, isDemo = true)
            false -> account
            null -> null
        }
    }

    override val secondClassroomState =
        combine(mode.enabled, real.secondClassroomState) { enabled, state ->
            if (enabled == true) SessionState.Active else if (enabled == false) state else SessionState.Inactive
        }.stateIn(scope, SharingStarted.Eagerly, SessionState.Inactive)

    override suspend fun signIn(request: LoginRequest): SignInResult =
        if (mode.isEnabled()) SignInResult.Complete else real.signIn(request)

    override suspend fun beginWebVpnForLogin(
        userId: String, password: String, saveAccount: Boolean, gatewayOnly: Boolean,
    ): Boolean =
        !mode.isEnabled() && real.beginWebVpnForLogin(userId, password, saveAccount, gatewayOnly)

    override suspend fun currentAcademicPassword(userId: String): String? =
        if (mode.isEnabled()) null else real.currentAcademicPassword(userId)

    override suspend fun awaitSecondClassroomLogin(): Boolean? =
        prepareLogin(secondClassroom = true, manual = false)

    override suspend fun getCaptcha(): ByteArray =
        if (mode.isEnabled()) demo.auth.getCaptcha() else real.getCaptcha()

    override suspend fun login(
        userId: String,
        password: String,
        secondClassroomPassword: String,
        captcha: String
    ) {
        if (!mode.isEnabled()) real.login(userId, password, secondClassroomPassword, captcha)
    }

    override suspend fun autoLogin() {
        if (!mode.isEnabled()) real.autoLogin()
    }

    override suspend fun switchAccount(userId: String) {
        if (mode.isEnabled()) {
            check(demoAccounts.any { it.userId == userId }) { "请先关闭演示模式再切换真实账号。" }
            demoUserId.value = userId
        } else real.switchAccount(userId)
    }

    override suspend fun deleteAccount(userId: String) {
        check(demoAccounts.none { it.userId == userId }) { "演示账号不能删除。" }
        check(!mode.isEnabled()) { "请先关闭演示模式再管理真实账号。" }
        real.deleteAccount(userId)
    }

    override val academicRevision get() = real.academicRevision

    override suspend fun refreshIfCurrent(owner: String, revision: Long) {
        if (!mode.isEnabled()) real.refreshIfCurrent(owner, revision)
    }

    override suspend fun rejectAcademicSession(owner: String, revision: Long) {
        if (!mode.isEnabled()) real.rejectAcademicSession(owner, revision)
    }

    override suspend fun prepareLogin(secondClassroom: Boolean, manual: Boolean): Boolean? {
        if (mode.isEnabled()) return false
        val result = real.prepareLogin(secondClassroom, manual) ?: return null
        // 等待镜像状态发布，避免首次按需登录成功后立即被 canSync 判为未登录。
        val owner = real.userId.value ?: return null
        val service = if (secondClassroom) secondClassroomState else state
        combine(userId, service) { id, status -> id == owner && status == SessionState.Active }.first { it }
        return result
    }

    override suspend fun refresh() {
        if (!mode.isEnabled()) real.refresh()
    }

    override suspend fun logout() {
        if (mode.isEnabled()) mode.setEnabled(false) else real.logout()
    }

    override suspend fun awaitLogin(): Boolean? =
        prepareLogin(secondClassroom = false, manual = false)
}
