package com.chow.pomegranate.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.data.local.OtpAccountLabel
import com.chow.pomegranate.load_failed
import com.chow.pomegranate.repository.OtpAccountRepository
import com.chow.pomegranate.retry
import com.chow.pomegranate.utils.runSuspendCatching
import com.chow.pomegranate.webvpn_choose_otp
import com.chow.pomegranate.webvpn_otp_empty
import com.chow.pomegranate.webvpn_otp_fill
import com.chow.pomegranate.webvpn_otp_picker_instruction
import com.chow.pomegranate.webvpn_otp_picker_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
internal fun ChooseSavedOtpButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val focus = LocalFocusManager.current
    TextButton(
        onClick = {
            focus.clearFocus()
            onClick()
        },
        modifier = modifier,
        enabled = enabled,
    ) {
        Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.webvpn_choose_otp))
    }
}

@Composable
internal fun SavedOtpPickerContent(
    onSelect: (Long) -> Unit,
    repository: OtpAccountRepository = koinInject(),
) {
    var attempt by remember(repository) { mutableIntStateOf(0) }
    val labels by produceState<Result<List<OtpAccountLabel>>?>(null, repository, attempt) {
        value = null
        runSuspendCatching {
            repository.observeSixDigitLabels().collect { value = Result.success(it) }
        }.onFailure { value = Result.failure(it) }
    }
    val accounts = labels?.getOrNull()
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
        if (labels?.isFailure == true) {
            item {
                Text(stringResource(Res.string.load_failed))
                TextButton(onClick = { attempt++ }) {
                    Text(stringResource(Res.string.retry))
                }
            }
        } else if (accounts == null) {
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
                    onClick = { onSelect(account.id) },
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
