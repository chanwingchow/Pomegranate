package com.chow.pomegranate.ui.screen.campuscard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.Res
import com.chow.pomegranate.campus_card_login_failed
import com.chow.pomegranate.campus_card_query_failed
import com.chow.pomegranate.campus_card_session_expired
import com.chow.pomegranate.campus_card_verification_failed
import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.network.WebVpnLoginRequiredException
import com.chow.pomegranate.network.WebVpnSession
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
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.utils.runSuspendCatching
import com.chow.pomegranate.webvpn_required
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import org.jetbrains.compose.resources.StringResource
import org.koin.core.annotation.KoinViewModel

internal data class DormSelection(
    val fee: CampusFee,
    val choices: Map<DormLevel, List<DormChoice>> = emptyMap(),
    val selection: Map<DormLevel, String> = emptyMap(),
) {
    fun selected(level: DormLevel): DormChoice? = choices[level]?.find { it.id == selection[level] }

    fun selectedChoices(): Map<DormLevel, DormChoice> = selection.keys.mapNotNull { level ->
        selected(level)?.let { level to it }
    }.toMap()
}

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
    val accounts = session.accounts
    val vpnState = vpn.state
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
                if (!demo) vpn.initialize()
                state.value = CampusCardState(demo = demo, fee = state.value.fee)
                if (demo) {
                    launchRequest { onLogin(CampusCardLogin.Ready) }
                } else {
                    combine(session.userId, vpn.state) { userId, connection ->
                        Triple(userId, connection.policy, connection.account)
                    }.distinctUntilChanged().drop(1).collect {
                        request?.cancelAndJoin()
                        campusOverride = null
                        if (liveCard.isInitialized()) card.reset()
                        state.value = CampusCardState(fee = state.value.fee)
                    }
                }
            }
        }
    }

    fun connect() = launchRequest(signingIn = true) { onLogin(card.authorize()) }

    fun signIn(userId: String, password: String) = launchRequest(signingIn = true) {
        state.value = state.value.copy(login = CampusCardLogin.Credentials)
        onLogin(card.signIn(userId.trim(), password))
    }

    fun refreshCaptcha() = launchRequest(signingIn = true) { onLogin(card.captcha()) }

    fun submitCaptcha(code: String) = launchRequest(signingIn = true) {
        state.value = state.value.copy(login = CampusCardLogin.Credentials)
        onLogin(card.submitPassword(code.trim()))
    }

    fun submitOtp(code: String) = launchRequest(signingIn = true) { onLogin(card.submitOtp(code.trim())) }

    fun cancelLogin() = launchRequest(signingIn = true) {
        card.reset()
        state.value = CampusCardState(fee = state.value.fee, busy = true)
    }

    private suspend fun onLogin(login: CampusCardLogin) {
        state.value = state.value.copy(login = login)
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
            state.value = state.value.copy(fee = fee)
            loadFee(previousDorm = current.dorm)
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
            if (level == DormLevel.Campus) campusOverride = choice.campus
            val updated = dorm.copy(
                choices = dorm.choices.filterKeys { it <= level },
                selection = dorm.selection.filterKeys { it < level } + (level to choice.id),
            )
            state.value = state.value.copy(dorm = updated, feeResults = emptyMap())
            if (level == DormLevel.Room) saveDorm(updated)
            loadBalance(loadDorm(updated))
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
                loadFee(previousDorm = dorm)
            } else {
                val selectedChoices = dorm.choices.filterKeys { it in dorm.selection }
                loadBalance(loadDorm(dorm.copy(choices = selectedChoices)))
            }
        }
    }

    private suspend fun loadFee(previousDorm: DormSelection? = null) {
        val current = state.value
        val dorm = DormSelection(current.fee)
        val preferredChoices = previousDorm?.selectedChoices()?.takeIf { it.isNotEmpty() }
            ?: readSavedDorm()
        if (preferredChoices.isNotEmpty()) {
            loadBalance(loadDorm(dorm, preferredChoices = preferredChoices))
            return
        }
        val campus = campusOverride
            ?: preferences.get(PreferenceKeys.CAMPUS)?.toIntOrNull()?.let(Campus.entries::getOrNull)
            ?: Campus.Canton
        val bound = try {
            if (current.demo) DemoCampusCard.roomFor(campus) else queries.boundRoom(current.fee)
        } catch (error: CampusCardException) {
            if (error.failure != CampusCardFailure.Response) throw error
            null
        }
        val campuses = queries.choices(current.fee, DormLevel.Campus, emptyMap())
        val chosen = campuses.firstOrNull { it.campus == campus }
            ?: campuses.firstOrNull { it.id == bound?.campusId }
            ?: campuses.singleOrNull()
        val preferred = if (chosen?.id == bound?.campusId && bound != null) bound.ids
        else chosen?.let { mapOf(DormLevel.Campus to it.id) }.orEmpty()
        loadBalance(loadDorm(dorm.copy(choices = mapOf(DormLevel.Campus to campuses)), preferred))
    }

    private suspend fun loadDorm(
        initial: DormSelection,
        preferred: Map<DormLevel, String> = emptyMap(),
        preferredChoices: Map<DormLevel, DormChoice> = emptyMap(),
    ): DormSelection {
        var dorm = initial
        for (level in DormLevel.entries) {
            val options = dorm.choices[level] ?: queries.choices(dorm.fee, level, dorm.selection)
            val priorChoice = preferredChoices[level]
            val selected = dorm.selection[level]
                ?: preferred[level]?.takeIf { id -> options.any { it.id == id } }
                ?: priorChoice?.let { previous ->
                    options.firstOrNull { it == previous }?.id
                        ?: options.singleOrNull { candidate ->
                            candidate.name == previous.name || level == DormLevel.Campus &&
                                previous.campus != null && candidate.campus == previous.campus
                        }?.id
                }
            dorm = dorm.copy(
                choices = dorm.choices + (level to options),
                selection = if (selected == null) dorm.selection else dorm.selection + (level to selected),
            )
            if (selected == null) break
        }
        return dorm
    }

    private suspend fun loadBalance(dorm: DormSelection) {
        state.value = state.value.copy(dorm = dorm)
        val room = DormAddress.from(dorm.selection) ?: return
        val key = savedDormKey()?.let {
            "fee_balance:" + Json.encodeToString(listOf(it, dorm.fee.name, room.campusId, room.buildingId, room.roomId))
        }
        if (key != null) {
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

    private fun savedDormKey(): String? =
        if (state.value.demo) "${PreferenceKeys.CAMPUS_DORM}:demo"
        else card.authenticatedAccount?.let { "${PreferenceKeys.CAMPUS_DORM}:account:$it" }

    private suspend fun readSavedDorm(): Map<DormLevel, DormChoice> {
        val key = savedDormKey() ?: return emptyMap()
        val value = preferences.get(key) ?: return emptyMap()
        return runCatching { Json.decodeFromString<Map<DormLevel, DormChoice>>(value) }.getOrNull()
            ?.takeIf { choices ->
                choices.keys.containsAll(DormLevel.entries) &&
                    choices.values.all { it.id.isNotBlank() && it.name.isNotBlank() }
            }.orEmpty()
    }

    private suspend fun saveDorm(dorm: DormSelection) {
        val key = savedDormKey() ?: return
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
        block: suspend () -> Unit,
    ) {
        val current = state.value
        if (current.busy || demoMode.enabled.value != current.demo || (current.demo && signingIn)) return
        state.value = current.copy(busy = true, refreshing = refreshing, error = null, needsWebVpn = false)
        request = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: WebVpnLoginRequiredException) {
                card.reset()
                state.value = CampusCardState(
                    fee = state.value.fee, busy = true, error = Res.string.webvpn_required, needsWebVpn = true,
                )
            } catch (error: Exception) {
                val failure = (error as? CampusCardException)?.failure
                val message = when {
                    failure == CampusCardFailure.SessionExpired -> Res.string.campus_card_session_expired
                    failure == CampusCardFailure.Verification -> Res.string.campus_card_verification_failed
                    failure == CampusCardFailure.Login || signingIn && state.value.login != CampusCardLogin.Ready ->
                        Res.string.campus_card_login_failed
                    else -> Res.string.campus_card_query_failed
                }
                if (failure == CampusCardFailure.SessionExpired || failure == CampusCardFailure.ConnectionChanged) {
                    if (failure == CampusCardFailure.ConnectionChanged) card.reset()
                    state.value = CampusCardState(fee = state.value.fee, busy = true, error = message)
                } else if (refreshing && state.value.balance != null) {
                    refreshFailureEvents.trySend(Unit)
                } else {
                    state.value = state.value.copy(error = message)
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
