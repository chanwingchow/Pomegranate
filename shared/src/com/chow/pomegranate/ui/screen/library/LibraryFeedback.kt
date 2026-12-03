package com.chow.pomegranate.ui.screen.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.connection_method
import com.chow.pomegranate.library_access_unavailable
import com.chow.pomegranate.load_failed
import com.chow.pomegranate.network.WebVpnLoginRequiredException
import com.chow.pomegranate.open_in_browser
import com.chow.pomegranate.open_link_failed
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.library.LibraryRequestException
import com.chow.pomegranate.ui.component.InlineLoadingIndicatorSize
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.ConnectionSettingsRoute
import com.chow.pomegranate.webvpn_required
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LibraryNotice(message: String) {
    Text(
        message,
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
internal fun LibraryLoading() {
    Column(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PomLoadingIndicator(size = InlineLoadingIndicatorSize)
    }
}

@Composable
internal fun LibraryLoadError(error: Throwable, onRetry: () -> Unit, onOpenWebsite: (() -> Unit)? = null) {
    val backStack = LocalBackStack.current
    val message = when {
        error is WebVpnLoginRequiredException -> Res.string.webvpn_required
        error is LibraryRequestException && error.statusCode in setOf(403, 429) -> Res.string.library_access_unavailable
        else -> Res.string.load_failed
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LibraryNotice(stringResource(message))
        FlowRow(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
            if (error is WebVpnLoginRequiredException) {
                TextButton(onClick = { backStack.add(ConnectionSettingsRoute) }) {
                    Text(stringResource(Res.string.connection_method))
                }
            }
            if (onOpenWebsite != null) {
                TextButton(onClick = onOpenWebsite) { Text(stringResource(Res.string.open_in_browser)) }
            }
        }
    }
}

@Composable
internal fun rememberLibraryLinkOpener(): (String) -> Unit {
    val uriHandler = LocalUriHandler.current
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val openLinkFailed = stringResource(Res.string.open_link_failed)
    return { url ->
        runCatching { uriHandler.openUri(url) }
            .onFailure { scope.launch { snackbar.showSnackbar(openLinkFailed) } }
    }
}
