package com.chow.pomegranate.ui.screen.campuscard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.Res
import com.chow.pomegranate.campus_card_auth_response_failed
import com.chow.pomegranate.campus_card_credentials_rejected
import com.chow.pomegranate.campus_card_login_failed
import com.chow.pomegranate.campus_card_query_failed
import com.chow.pomegranate.campus_card_session_expired
import com.chow.pomegranate.campus_card_ticket_exchange_failed
import com.chow.pomegranate.campus_card_verification_failed
import com.chow.pomegranate.campus_card_verification_loop
import com.chow.pomegranate.captcha_load_failed
import com.chow.pomegranate.cas_code_delivery_failed
import com.chow.pomegranate.cas_verification_failed
import com.chow.pomegranate.cas_verification_unsupported
import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.login_captcha_invalid
import com.chow.pomegranate.network.WebVpnAccountMismatchException
import com.chow.pomegranate.network.CasCodeDelivery
import com.chow.pomegranate.network.CasVerificationMethod
import com.chow.pomegranate.network.NetworkService
import com.chow.pomegranate.network.WebVpnLoginRequiredException
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.network.reusableAccount
import com.chow.pomegranate.password_required
import com.chow.pomegranate.repository.AppPreferenceRepository
import com.chow.pomegranate.repository.DemoModeRepository
import com.chow.pomegranate.save_failed
import com.chow.pomegranate.service.campuscard.CampusCardClient
import com.chow.pomegranate.service.campuscard.CampusCardException
import com.chow.pomegranate.service.campuscard.CampusCardFailure
import com.chow.pomegranate.service.campuscard.CampusCardLogin
import com.chow.pomegranate.service.campuscard.CampusCardQueries
import com.chow.pomegranate.service.campuscard.CampusFee
import com.chow.pomegranate.service.campuscard.CampusFeeBalance
import com.chow.pomegranate.service.campuscard.DemoCampusCard
import com.chow.pomegranate.service.campuscard.DormAddress
import com.chow.pomegranate.service.campuscard.DormChoice
import com.chow.pomegranate.service.campuscard.DormLevel
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.session.Account
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.ui.component.CasFeedback
import com.chow.pomegranate.utils.runSuspendCatching
import com.chow.pomegranate.webvpn_required
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import org.jetbrains.compose.resources.StringResource
import org.koin.core.annotation.KoinViewModel

internal data class CampusFeeResult(
    val dorm: DormSelection, val balance: CampusFeeBalance, val cachedAtMillis: Long? = null,
)

@Serializable
private data class SavedFeeBalance(val amount: String, val timestamp: Long)

internal data class CampusCardState(
    val demo: Boolean = false,
    val login: CampusCardLogin? = null,
    val fee: CampusFee = CampusFee.Electricity,
    val dorm: DormSelection? = null,
    val feeResults: Map<CampusFee, CampusFeeResult> = emptyMap(),
    val busy: Boolean = false,
    val refreshing: Boolean = false,
    val error: StringResource? = null,
    val needsWebVpn: Boolean = false,
    val gatewayAccount: String? = null,
    val codeDelivery: CasCodeDelivery? = null,
) {
    val balance: CampusFeeBalance? get() = feeResults[fee]?.balance

    val canRefresh: Boolean
        get() = login == CampusCardLogin.Ready && (selected(DormLevel.Room) != null || error != null)

    val choices: Map<DormLevel, List<DormChoice>> get() = dorm?.choices.orEmpty()
    val selection: Map<DormLevel, String> get() = dorm?.selection.orEmpty()

    fun selected(level: DormLevel): DormChoice? = dorm?.selected(level)
}

@KoinViewModel
internal class CampusCardViewModel(
    private val vpn: WebVpnSession,
    private val session: SessionManager,
    private val demoMode: DemoModeRepository,
    private val preferences: AppPreferenceRepository,
) : ViewModel() {
    private val liveCard = lazy { CampusCardClient(vpn) }
    private val card by liveCard
    private val queries: CampusCardQueries get() = if (state.value.demo) DemoCampusCard else card
    private val state = MutableStateFlow(CampusCardState(demo = demoMode.enabled.value == true, busy = true))
    val uiState = state.asStateFlow()
    val currentAccount = combine(session.userId, session.accounts, ::currentAccountId).stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        currentAccountId(session.userId.value, session.accounts.value),
    )
    val loginFeedback = CasFeedback()
    private val refreshFailureEvents = Channel<Unit>(Channel.CONFLATED)
    val refreshFailures = refreshFailureEvents.receiveAsFlow()
    private var request: Job? = null
    private var campusOverride: Campus? = null

    init {
        viewModelScope.launch {
            demoMode.isEnabled()
            demoMode.enabled.filterNotNull().collectLatest { demo ->
                request?.cancelAndJoin()
                campusOverride = null
                if (liveCard.isInitialized()) card.reset()
                if (demo) {
                    state.value = CampusCardState(demo = true, fee = state.value.fee)
                    launchRequest { onLogin(CampusCardLogin.Ready) }
                } else {
                    var initializationFailed = runSuspendCatching { vpn.initialize() }.isFailure
                    combine(currentAccount, vpn.state) { account, connection ->
                        Triple(account, connection.policy, connection.reusableAccount)
                    }.distinctUntilChanged().collect { (userId, _, gatewayAccount) ->
                        request?.cancelAndJoin()
                        campusOverride = null
                        if (liveCard.isInitialized()) card.reset()
                        val connection = vpn.state.value
                        val resumeLogin = state.value.needsWebVpn && userId == null
                        val viaGateway = connection.usesProxy(NetworkService.CampusCard)
                        val needsWebVpn = viaGateway && (gatewayAccount == null || userId != null && gatewayAccount != userId)
                        state.value = CampusCardState(
                            fee = state.value.fee,
                            error = when {
                                initializationFailed -> Res.string.campus_card_login_failed
                                needsWebVpn -> Res.string.webvpn_required
                                else -> null
                            },
                            needsWebVpn = needsWebVpn,
                        )
                        initializationFailed = false
                        if (gatewayAccount != null && (gatewayAccount == userId || resumeLogin && viaGateway)) {
                            connect()
                        }
                    }
                }
            }
        }
    }

    fun connect() = launchRequest(signingIn = true) {
        onLogin(card.authorize(currentAccount.value))
    }

    fun signIn(userId: String, password: String) = launchRequest(signingIn = true) {
        state.value = state.value.copy(login = CampusCardLogin.Credentials)
        val account = userId.trim()
        val resolvedPassword = password.takeIf(String::isNotBlank) ?: session.currentAcademicPassword(account)
        if (resolvedPassword == null) {
            loginFeedback.show(Res.string.password_required)
            return@launchRequest
        }
        onLogin(card.signIn(account, resolvedPassword))
    }

    fun refreshCaptcha() = launchRequest(signingIn = true, signInFailure = Res.string.captcha_load_failed) {
        onLogin(card.captcha())
    }

    fun submitCaptcha(code: String) = launchRequest(signingIn = true) {
        try {
            onLogin(card.submitPassword(code.trim()))
        } catch (error: Exception) {
            // 提交后原表单已用完，只有登录未完成才回到账号输入步骤。
            if (state.value.login is CampusCardLogin.Captcha) {
                state.value = state.value.copy(login = CampusCardLogin.Credentials)
            }
            throw error
        }
    }

    fun selectVerification(method: CasVerificationMethod) = launchRequest(signingIn = true) {
        onLogin(card.selectVerification(method))
    }

    fun sendVerificationCode() = launchRequest(signingIn = true, signInFailure = Res.string.cas_code_delivery_failed) {
        state.value = state.value.copy(codeDelivery = null)
        val delivery = card.sendVerificationCode()
        state.value = state.value.copy(codeDelivery = delivery)
        loginFeedback.show(delivery)
    }

    fun submitVerification(code: String) = launchRequest(signingIn = true, signInFailure = Res.string.cas_verification_failed) {
        state.value = state.value.copy(codeDelivery = null)
        onLogin(card.submitVerification(code.trim()))
    }

    fun cancelLogin() = launchRequest(signingIn = true) {
        card.reset()
        state.value = CampusCardState(fee = state.value.fee, busy = true)
    }

    private suspend fun onLogin(login: CampusCardLogin) {
        state.value = state.value.copy(
            login = login,
            gatewayAccount = if (state.value.demo) null else card.gatewayAccount,
            codeDelivery = null,
        )
        if (login == CampusCardLogin.Ready) loadFee()
    }

    fun selectFee(fee: CampusFee) {
        val current = state.value
        if (current.fee == fee || current.login != CampusCardLogin.Ready || current.busy ||
            demoMode.enabled.value != current.demo
        ) return
        current.feeResults[fee]?.let { result ->
            state.value = current.copy(fee = fee, dorm = result.dorm, error = null)
            return
        }
        launchRequest {
            state.value = state.value.copy(fee = fee, dorm = current.dorm.takeIf { current.demo })
            loadFee()
        }
    }

    fun select(level: DormLevel, choice: DormChoice) {
        val current = state.value
        val dorm = current.dorm ?: return
        if (dorm.fee != current.fee || choice !in dorm.choices[level].orEmpty()) return
        if (dorm.selection[level] == choice.id) {
            if (level == DormLevel.Room) launchRequest { saveDorm(dorm) }
            return
        }
        launchRequest {
            if (current.demo && level == DormLevel.Campus) campusOverride = choice.campus
            val updated = dorm.copy(
                choices = dorm.choices.filterKeys { it <= level },
                selection = dorm.selection.filterKeys { it < level } + (level to choice.id),
            )
            val remaining = if (current.demo) emptyMap() else current.feeResults - current.fee
            state.value = state.value.copy(dorm = updated, feeResults = remaining)
            if (level == DormLevel.Room) saveDorm(updated)
            loadBalance(queries.loadDorm(updated))
        }
    }

    fun refresh() {
        if (!state.value.canRefresh) return
        launchRequest(refreshing = true) {
            val current = state.value
            // 本地演示数据立即返回，给刷新指示器留出显示时间。
            if (current.demo) delay(500)
            val dorm = current.dorm
            if (dorm == null || dorm.fee != current.fee) {
                loadFee()
            } else {
                val selectedChoices = dorm.choices.filterKeys { it in dorm.selection }
                loadBalance(queries.loadDorm(dorm.copy(choices = selectedChoices)))
            }
        }
    }

    private suspend fun loadFee() {
        val current = state.value
        if (!current.demo) {
            loadBalance(queries.initialDorm(current.fee) { readSavedDorm(current.fee) })
            return
        }

        // 演示数据两项使用同一房间，切换时保留用户未完成的选择。
        val selected = current.selection.ifEmpty { readSavedDorm(current.fee) }.ifEmpty {
            val campus = campusOverride
                ?: preferences.get(PreferenceKeys.CAMPUS)?.toIntOrNull()?.let(Campus.entries::getOrNull)
                ?: Campus.Canton
            DemoCampusCard.roomFor(campus).ids
        }
        loadBalance(queries.loadDorm(DormSelection(current.fee), selected))
    }

    private suspend fun loadBalance(dorm: DormSelection) {
        state.value = state.value.copy(dorm = dorm)
        val room = DormAddress.from(dorm.selection) ?: return
        val key = dormAccountKey()?.let {
            "fee_balance:" + Json.encodeToString(listOf(it, dorm.fee.name, room.campusId, room.buildingId, room.roomId))
        }
        // 刷新时保留页面上较新的余额，避免磁盘旧值覆盖刚查到的结果。
        if (key != null && state.value.feeResults[dorm.fee]?.dorm?.selection != dorm.selection) {
            runSuspendCatching {
                preferences.get(key)?.let { Json.decodeFromString<SavedFeeBalance>(it) }
            }.getOrNull()?.let { saved ->
                val cached = CampusFeeResult(dorm, CampusFeeBalance(dorm.fee, saved.amount), saved.timestamp)
                state.value = state.value.copy(feeResults = state.value.feeResults + (dorm.fee to cached))
            }
        }
        val balance = queries.balance(dorm.fee, room)
        val current = state.value
        state.value = current.copy(feeResults = current.feeResults + (dorm.fee to CampusFeeResult(dorm, balance)))
        if (key != null) runSuspendCatching {
            val saved = SavedFeeBalance(balance.amount, Clock.System.now().toEpochMilliseconds())
            preferences.set(key, Json.encodeToString(saved))
        }
    }

    private fun dormAccountKey(): String? =
        if (state.value.demo) "${PreferenceKeys.CAMPUS_DORM}:demo"
        else card.authenticatedAccount?.let { "${PreferenceKeys.CAMPUS_DORM}:account:$it" }

    private fun savedDormKey(fee: CampusFee): String? = dormAccountKey()?.let { key ->
        if (state.value.demo) key else "$key:fee:${fee.id}"
    }

    private suspend fun readSavedDorm(fee: CampusFee): Map<DormLevel, String> {
        val key = savedDormKey(fee) ?: return emptyMap()
        val value = preferences.get(key) ?: return emptyMap()
        return runCatching { Json.decodeFromString<Map<DormLevel, DormChoice>>(value) }.getOrNull()
            ?.takeIf { choices ->
                choices.keys.containsAll(DormLevel.entries) &&
                    choices.values.all { it.id.isNotBlank() && it.name.isNotBlank() }
            }.orEmpty().mapValues { it.value.id }
    }

    private suspend fun saveDorm(dorm: DormSelection) {
        val key = savedDormKey(dorm.fee) ?: return
        val choices = dorm.selectedChoices()
        if (choices.size != DormLevel.entries.size) return
        try {
            preferences.set(key, Json.encodeToString(choices))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state.value = state.value.copy(error = Res.string.save_failed)
        }
    }

    private fun launchRequest(
        signingIn: Boolean = false,
        refreshing: Boolean = false,
        signInFailure: StringResource = Res.string.campus_card_login_failed,
        block: suspend () -> Unit,
    ) {
        val current = state.value
        if (current.busy || demoMode.enabled.value != current.demo || (current.demo && signingIn)) return
        state.value = current.copy(busy = true, refreshing = refreshing, error = null, needsWebVpn = false)
        request = viewModelScope.launch {
            try {
                runSuspendCatching { block() }.onFailure { error ->
                    if (error is WebVpnLoginRequiredException || error is WebVpnAccountMismatchException) {
                        card.reset()
                        state.value = CampusCardState(
                            fee = state.value.fee, busy = true, error = Res.string.webvpn_required, needsWebVpn = true,
                        )
                        return@onFailure
                    }
                    val cardError = error as? CampusCardException
                    val failure = cardError?.failure
                    val authenticating = signingIn && state.value.login != CampusCardLogin.Ready
                    val message = when (failure) {
                        CampusCardFailure.SessionExpired -> Res.string.campus_card_session_expired
                        CampusCardFailure.Captcha -> Res.string.captcha_load_failed
                        CampusCardFailure.CaptchaRejected -> Res.string.login_captcha_invalid
                        CampusCardFailure.CredentialsRejected -> Res.string.campus_card_credentials_rejected
                        CampusCardFailure.TicketExchange -> Res.string.campus_card_ticket_exchange_failed
                        CampusCardFailure.VerificationLoop -> Res.string.campus_card_verification_loop
                        CampusCardFailure.Verification -> Res.string.campus_card_verification_failed
                        CampusCardFailure.CodeDelivery -> Res.string.cas_code_delivery_failed
                        CampusCardFailure.UnsupportedVerification -> Res.string.cas_verification_unsupported
                        CampusCardFailure.Login -> Res.string.campus_card_login_failed
                        CampusCardFailure.Response -> if (authenticating) Res.string.campus_card_auth_response_failed
                        else Res.string.campus_card_query_failed
                        else -> if (authenticating) signInFailure else Res.string.campus_card_query_failed
                    }
                    val challengeEnded = state.value.login is CampusCardLogin.Verification && !card.hasPendingVerification
                    if (failure == CampusCardFailure.SessionExpired || failure == CampusCardFailure.ConnectionChanged ||
                        challengeEnded
                    ) {
                        if (failure == CampusCardFailure.ConnectionChanged) card.reset()
                        state.value = CampusCardState(fee = state.value.fee, busy = true, error = message)
                    } else if (refreshing && state.value.balance != null) {
                        refreshFailureEvents.trySend(Unit)
                    } else {
                        state.value = state.value.copy(error = message)
                        if (authenticating && state.value.login != null &&
                            failure != CampusCardFailure.UnsupportedVerification
                        ) {
                            loginFeedback.show(message, cardError?.detail)
                        }
                    }
                }
            } finally {
                state.value = state.value.copy(busy = false, refreshing = false)
            }
        }
    }

    override fun onCleared() {
        if (liveCard.isInitialized()) card.close()
        super.onCleared()
    }
}

private fun currentAccountId(userId: String?, savedAccounts: List<Account>): String? =
    userId ?: savedAccounts.firstOrNull { it.isActive && !it.isDemo }?.userId
