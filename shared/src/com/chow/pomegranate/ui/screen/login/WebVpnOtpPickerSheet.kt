package com.chow.pomegranate.ui.screen.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.LocalResultEventBus
import com.chow.pomegranate.network.CasVerificationMethod
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.network.WebVpnStage
import com.chow.pomegranate.ui.component.SavedOtpPickerContent
import com.chow.pomegranate.ui.navigation.LocalBackStack
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
internal data class WebVpnOtpPickerRoute(val challengeRevision: Long) : NavKey

internal data class WebVpnOtpSelection(val id: Long, val challengeRevision: Long)

@Composable
internal fun WebVpnOtpPickerSheet(
    route: WebVpnOtpPickerRoute,
    webVpn: WebVpnSession = koinInject(),
) {
    val backStack = LocalBackStack.current
    val resultBus = LocalResultEventBus.current
    val state by webVpn.state.collectAsState()
    val active = state.stage == WebVpnStage.Verification && state.verificationMethod == CasVerificationMethod.Otp &&
        state.revision == route.challengeRevision
    LaunchedEffect(active) {
        if (!active && backStack.lastOrNull() == route) backStack.removeLastOrNull()
    }
    if (!active) return

    SavedOtpPickerContent(onSelect = { id ->
        val current = webVpn.state.value
        if (backStack.lastOrNull() == route && current.stage == WebVpnStage.Verification &&
            current.verificationMethod == CasVerificationMethod.Otp &&
            current.revision == route.challengeRevision
        ) {
            resultBus.sendResult(WebVpnOtpSelection(id, route.challengeRevision))
            backStack.removeLastOrNull()
        }
    })
}
