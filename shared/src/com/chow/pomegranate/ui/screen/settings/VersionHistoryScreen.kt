package com.chow.pomegranate.ui.screen.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.BuildConfig
import com.chow.pomegranate.Res
import com.chow.pomegranate.browser_open_failed
import com.chow.pomegranate.can_update
import com.chow.pomegranate.currently_installed
import com.chow.pomegranate.download_installer_in_browser
import com.chow.pomegranate.download_update
import com.chow.pomegranate.install_update
import com.chow.pomegranate.installed_version_value
import com.chow.pomegranate.no_public_releases
import com.chow.pomegranate.prerelease
import com.chow.pomegranate.published_date
import com.chow.pomegranate.release_notes_unavailable
import com.chow.pomegranate.resume_download
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.update.AppRelease
import com.chow.pomegranate.service.update.RELEASES_URL
import com.chow.pomegranate.service.update.UpdateTarget
import com.chow.pomegranate.ui.component.AnimatedLazyColumn
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.version_details
import com.chow.pomegranate.version_history
import com.chow.pomegranate.view_download
import com.chow.pomegranate.view_github_releases
import com.chow.pomegranate.view_release_page
import com.chow.pomegranate.view_update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

internal val LocalAppUpdateViewModel = staticCompositionLocalOf<AppUpdateViewModel?> { null }

@Serializable
internal data object VersionHistoryRoute : NavKey

@Serializable
internal data class VersionDetailsRoute(val tag: String) : NavKey

@Composable
internal fun VersionHistoryScreen(target: UpdateTarget?) {
    val viewModel = LocalAppUpdateViewModel.current ?: return
    val state by viewModel.history.collectAsState()
    val updateAction = versionUpdateAction(viewModel)
    val backStack = LocalBackStack.current
    LaunchedEffect(viewModel, target) { viewModel.loadHistory(target) }

    VersionPage(stringResource(Res.string.version_history)) {
        when (val history = state) {
            ReleaseHistoryState.Loading -> HistoryLoading()
            is ReleaseHistoryState.Failed -> HistoryError(stringResource(history.message)) {
                viewModel.loadHistory(
                    target
                )
            }

            is ReleaseHistoryState.Loaded -> AnimatedLazyColumn(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text(
                        stringResource(Res.string.installed_version_value, BuildConfig.versionName),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                    )
                }
                if (history.releases.isEmpty()) {
                    item { Text(stringResource(Res.string.no_public_releases)) }
                }
                items(history.releases, key = AppRelease::tag) { release ->
                    VersionRow(release, canUpdate = updateAction?.tag == release.tag) {
                        backStack.add(VersionDetailsRoute(release.tag))
                    }
                }
            }
        }
    }
}

@Composable
private fun VersionRow(release: AppRelease, canUpdate: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(release.tag, style = MaterialTheme.typography.titleMedium)
                    val label = when {
                        release.version == BuildConfig.versionName.removePrefix("v") -> stringResource(
                            Res.string.currently_installed
                        )

                        canUpdate -> stringResource(Res.string.can_update)
                        release.prerelease -> stringResource(Res.string.prerelease)
                        else -> null
                    }
                    label?.let {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) { Text(it, modifier = Modifier.padding(horizontal = 4.dp)) }
                    }
                }
                release.publishedDate()?.let { date ->
                    Text(date, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null)
        }
    }
}

@Composable
internal fun VersionDetailsScreen(tag: String, target: UpdateTarget?) {
    val viewModel = LocalAppUpdateViewModel.current ?: return
    val state by viewModel.history.collectAsState()
    val updateLabel = versionUpdateAction(viewModel)?.takeIf { it.tag == tag }?.label
    val backStack = LocalBackStack.current
    LaunchedEffect(viewModel, target) { viewModel.loadHistory(target) }

    VersionPage(stringResource(Res.string.version_details)) {
        when (val history = state) {
            ReleaseHistoryState.Loading -> HistoryLoading()
            is ReleaseHistoryState.Failed -> HistoryError(stringResource(history.message)) {
                viewModel.loadHistory(
                    target
                )
            }

            is ReleaseHistoryState.Loaded -> {
                val release = history.releases.firstOrNull { it.tag == tag }
                if (release != null) VersionDetails(release, updateLabel) {
                    if (backStack.lastOrNull() !is AppUpdateRoute) backStack.add(AppUpdateRoute())
                }
                else Text(
                    stringResource(Res.string.release_notes_unavailable),
                    Modifier.padding(16.dp)
                )
            }
        }
    }
}

@Composable
private fun VersionDetails(release: AppRelease, updateLabel: String?, onUpdate: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val browserError = stringResource(Res.string.browser_open_failed)
    val openRelease: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }.onFailure {
            scope.launch {
                snackbar.showSnackbar(
                    browserError
                )
            }
        }
    }
    Column(
        modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(release.tag, style = MaterialTheme.typography.headlineMedium)
        release.publishedDate()?.let { date ->
            Text(
                stringResource(Res.string.published_date, date),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (updateLabel != null) Button(onClick = onUpdate) { Text(updateLabel) }
        else release.downloadUrl?.let { url ->
            Button(onClick = { openRelease(url) }) {
                Text(
                    stringResource(Res.string.download_installer_in_browser)
                )
            }
        }
        ReleaseNotes(release.notes, openRelease)
        TextButton(onClick = { openRelease(release.page) }) { Text(stringResource(Res.string.view_release_page)) }
    }
}

private data class VersionUpdateAction(val tag: String, val label: String)

@Composable
private fun versionUpdateAction(viewModel: AppUpdateViewModel): VersionUpdateAction? {
    val state by viewModel.state.collectAsState()
    val latest by viewModel.latest.collectAsState()
    val current = state
    val tag = current?.release?.tag ?: latest?.release?.tag ?: return null
    val label = when (current) {
        is AppUpdateState.Downloading -> stringResource(Res.string.view_download)
        is AppUpdateState.Paused -> stringResource(Res.string.resume_download)
        is AppUpdateState.Ready -> stringResource(Res.string.install_update)
        is AppUpdateState.Available -> if (current.update.packages.isEmpty()) stringResource(Res.string.view_update) else stringResource(
            Res.string.download_update
        )

        null -> if (latest?.packages.orEmpty()
                .isEmpty()
        ) stringResource(Res.string.view_update) else stringResource(Res.string.download_update)
    }
    return VersionUpdateAction(tag, label)
}

@Composable
private fun VersionPage(title: String, content: @Composable () -> Unit) {
    val backStack = LocalBackStack.current
    Scaffold(topBar = {
        PomTopAppBar(
            title = { Text(title) },
            navigationIcon = { BackIconButton(onClick = { backStack.removeLastOrNull() }) },
        )
    }) { innerPadding ->
        Box(
            modifier = Modifier.padding(innerPadding).fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) { content() }
    }
}

@Composable
private fun HistoryLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun HistoryError(message: String, retry: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = retry) { Text(stringResource(Res.string.retry)) }
            TextButton(onClick = { runCatching { uriHandler.openUri(RELEASES_URL) } }) {
                Text(
                    stringResource(Res.string.view_github_releases)
                )
            }
        }
    }
}
