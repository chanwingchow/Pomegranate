package com.chow.pomegranate.ui.screen.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.LocalResultEventBus
import com.chow.pomegranate.Res
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.network.WebVpnStage
import com.chow.pomegranate.repository.OtpAccountRepository
import com.chow.pomegranate.ui.component.InlineLoadingIndicatorSize
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.webvpn_otp_empty
import com.chow.pomegranate.webvpn_otp_fill
import com.chow.pomegranate.webvpn_otp_picker_instruction
import com.chow.pomegranate.webvpn_otp_picker_title
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Serializable
internal data class WebVpnOtpPickerRoute(val challengeRevision: Long) : NavKey

internal data class WebVpnOtpSelection(val id: Long, val challengeRevision: Long)

@Composable
internal fun WebVpnOtpPickerSheet(
    route: WebVpnOtpPickerRoute,
    repository: OtpAccountRepository = koinInject(),
    webVpn: WebVpnSession = koinInject(),
) {
    val backStack = LocalBackStack.current
    val resultBus = LocalResultEventBus.current
    val state by webVpn.state.collectAsState()
    val active = state.stage == WebVpnStage.Otp && state.revision == route.challengeRevision
    LaunchedEffect(active) {
        if (!active && backStack.lastOrNull() == route) backStack.removeLastOrNull()
    }
    if (!active) return

    val labels by remember(repository) { repository.observeSixDigitLabels() }.collectAsState(initial = null)
    val accounts = labels
    val maxHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * .8f }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(
                modifier = Modifier.padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    stringResource(Res.string.webvpn_otp_picker_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
                if (accounts != null) {
                    Text(
                        stringResource(
                            if (accounts.isEmpty()) Res.string.webvpn_otp_empty
                            else Res.string.webvpn_otp_picker_instruction
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        if (accounts == null) {
            item {
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    PomLoadingIndicator(size = InlineLoadingIndicatorSize)
                }
            }
        } else {
            items(accounts, key = { it.id }) { account ->
                Surface(
                    onClick = {
                        val current = webVpn.state.value
                        if (backStack.lastOrNull() == route && current.stage == WebVpnStage.Otp &&
                            current.revision == route.challengeRevision
                        ) {
                            resultBus.sendResult(WebVpnOtpSelection(account.id, route.challengeRevision))
                            backStack.removeLastOrNull()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.VpnKey,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(account.issuer, style = MaterialTheme.typography.titleMedium)
                            Text(
                                account.accountName,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Text(
                            stringResource(Res.string.webvpn_otp_fill),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}
