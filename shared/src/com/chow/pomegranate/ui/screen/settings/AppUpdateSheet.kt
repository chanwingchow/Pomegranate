package com.chow.pomegranate.ui.screen.settings

import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.rememberCoroutineScope
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.BuildConfig
import com.chow.pomegranate.service.update.AppRelease
import com.chow.pomegranate.service.update.PROJECT_URL
import com.chow.pomegranate.service.update.UpdateDownloadPhase
import com.chow.pomegranate.service.update.UpdateInstaller
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.markdownPadding
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt
import kotlin.time.Instant

@Serializable
internal data class AppUpdateRoute(val automatic: Boolean = false) : NavKey

@Composable
internal fun AppUpdateSheet(route: AppUpdateRoute, installer: UpdateInstaller?) {
    val viewModel = LocalAppUpdateViewModel.current ?: return
    val backStack = LocalBackStack.current
    val state by viewModel.state.collectAsState()
    val latestResolved by viewModel.latestResolved.collectAsState()
    val checkError by viewModel.checkError.collectAsState()
    val uriHandler = LocalUriHandler.current
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val browserError = "无法打开浏览器。"
    val dismiss: () -> Unit = {
        if (backStack.lastOrNull() == route) backStack.removeLastOrNull()
    }
    val openRelease: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }.onFailure { scope.launch { snackbar.showSnackbar(browserError) } }
    }
    LaunchedEffect(viewModel, installer) { viewModel.openUpdate(installer) }

    val current = state
    val errorMessage = when (current) {
        null -> checkError
        is AppUpdateState.Available -> current.error
        is AppUpdateState.Downloading -> null
        is AppUpdateState.Paused -> current.error
        is AppUpdateState.Ready -> current.error
    }
    LaunchedEffect(errorMessage) { errorMessage?.let { snackbar.showSnackbar(it, withDismissAction = true) } }
    val title = when (current) {
        null -> "检查更新"
        is AppUpdateState.Available -> "发现新版本"
        is AppUpdateState.Downloading -> "正在下载更新"
        is AppUpdateState.Paused -> if (current.error == null) "下载已暂停" else "更新下载中断"
        is AppUpdateState.Ready -> "更新已下载"
    }
    Column(Modifier.fillMaxWidth()) {
        Text(
            title,
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 4.dp),
            style = MaterialTheme.typography.titleLarge,
        )
        if (current != null) {
            UpdateSummary(current, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp))
        }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (current) {
                null -> {
                    if (latestResolved) Text(checkError ?: "当前已是最新版本。")
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                is AppUpdateState.Available -> {
                    if (installer != null) current.update.packages.drop(1).firstOrNull { it.portable }?.let { portable ->
                        TextButton(onClick = { viewModel.download(portable, installer) }) { Text("下载 Windows 免安装版") }
                    }
                }
                is AppUpdateState.Downloading -> Unit
                is AppUpdateState.Paused -> {
                    TextButton(onClick = { openRelease(current.download.asset.url) }) { Text("用浏览器下载") }
                }
                is AppUpdateState.Ready -> Unit
            }
            current?.let { ReleaseNotes(it.release.notes, openRelease) }
        }
        if (current is AppUpdateState.Ready) {
            if (current.opening) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp))
            val feedback = current.message
            if (feedback != null) Text(
                feedback,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            when (current) {
                null -> if (latestResolved && checkError != null) {
                    Button(onClick = { viewModel.openUpdate(installer) }) { Text("重试") }
                }
                is AppUpdateState.Available -> {
                    val asset = current.update.packages.firstOrNull()
                    if (route.automatic) {
                        TextButton(onClick = { viewModel.postponeStartupPrompt(skipVersion = true, onSaved = dismiss) }) {
                            Text("跳过此版本")
                        }
                        TextButton(onClick = { viewModel.postponeStartupPrompt(skipVersion = false, onSaved = dismiss) }) {
                            Text("稍后")
                        }
                    }
                    if (asset != null && installer != null) {
                        TextButton(onClick = { openRelease(asset.url) }) { Text("浏览器下载") }
                        Button(onClick = { viewModel.download(asset, installer) }) { Text("下载更新") }
                    } else {
                        Button(onClick = { openRelease(current.update.release.page) }) { Text("查看发布页") }
                    }
                }
                is AppUpdateState.Downloading -> {
                    if (installer != null) {
                        TextButton(enabled = !current.stopping, onClick = { viewModel.cancelDownload(installer) }) {
                            Text("取消下载")
                        }
                        FilledTonalButton(enabled = !current.stopping, onClick = { viewModel.pauseDownload(installer) }) {
                            Text("暂停")
                        }
                    }
                    Button(onClick = dismiss) { Text("后台下载") }
                }
                is AppUpdateState.Paused -> if (installer != null) {
                    TextButton(onClick = { viewModel.cancelDownload(installer) }) { Text("取消下载") }
                    Button(onClick = { viewModel.resumeDownload(installer) }) {
                        Text(if (current.error == null) "继续下载" else "重试")
                    }
                }
                is AppUpdateState.Ready -> if (installer != null) {
                    TextButton(onClick = { openRelease(current.update.release.page) }) { Text("查看发布页") }
                    Button(enabled = !current.opening, onClick = { viewModel.openInstaller(installer) }) {
                        Text(if (current.asset.portable) "打开免安装包" else installer.openLabel)
                    }
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun UpdateSummary(state: AppUpdateState, modifier: Modifier = Modifier) {
    when (state) {
        is AppUpdateState.Available -> {
            val asset = state.update.packages.firstOrNull()
            Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(state.update.release.version, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        listOfNotNull("当前 ${BuildConfig.versionName}", asset?.let { updateSize(it.bytes) }).joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        is AppUpdateState.Downloading -> {
            val progress = state.progress
            val status = when {
                state.stopping -> "正在保存下载进度…"
                progress.phase == UpdateDownloadPhase.Verifying -> "正在校验安装包…"
                progress.phase == UpdateDownloadPhase.Connecting -> "正在连接下载服务器…"
                progress.bytesPerSecond > 0 -> "${updateSize(progress.bytesPerSecond)}/s"
                else -> "正在测速…"
            }
            UpdateProgress(state.download.update.release.version, progress.received, state.download.asset.bytes, modifier, status)
        }
        is AppUpdateState.Paused ->
            UpdateProgress(state.download.update.release.version, state.received, state.download.asset.bytes, modifier)
        is AppUpdateState.Ready -> {
            Text("版本 ${state.update.release.version} · ${updateSize(state.asset.bytes)}", modifier)
        }
    }
}

@Composable
private fun UpdateProgress(version: String, received: Long, total: Long, modifier: Modifier, status: String? = null) {
    val progress = updateProgress(received, total)
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("版本 $version", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text("${(progress * 100).roundToInt()}%", style = MaterialTheme.typography.titleLarge)
            }
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${updateSize(received)} / ${updateSize(total)}", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
                status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

private fun updateProgress(received: Long, total: Long) = (received.toFloat() / total).coerceIn(0f, 1f)

private fun updateSize(bytes: Long): String {
    val mib = 1024L * 1024
    val unit = if (bytes >= mib) mib else 1024L
    val tenths = (bytes * 10 + unit / 2) / unit
    return "${tenths / 10}.${tenths % 10} ${if (unit == mib) "MB" else "KB"}"
}

@Composable
internal fun UpdateDownloadIndicator(viewModel: AppUpdateViewModel, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val (progress, label, description) = when (val current = state) {
        is AppUpdateState.Downloading -> Triple(updateProgress(current.progress.received, current.download.asset.bytes), "正在更新", "打开更新下载进度")
        is AppUpdateState.Paused -> Triple(updateProgress(current.received, current.download.asset.bytes), "更新已暂停", "打开已暂停的更新下载")
        else -> return
    }
    Column(
        modifier.widthIn(min = 72.dp, max = 112.dp)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.width(60.dp),
            color = if (state is AppUpdateState.Paused) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun AppRelease.publishedDate(): String? = publishedAt?.let { timestamp ->
    runCatching { Instant.parse(timestamp).toLocalDateTime(TimeZone.currentSystemDefault()).date.toString() }.getOrNull()
}

@Composable
internal fun ReleaseNotes(notes: String, openRelease: (String) -> Unit) {
    if (notes.isBlank()) {
        Text("这个版本没有发布说明。")
        return
    }

    val content = remember(notes) {
        notes.replace("\r\n", "\n")
            .replace(RELEASE_DETAILS, "")
            .replace(RELEASE_SUMMARY) { "### ${it.groupValues[1]}" }
    }
    val onOpenRelease by rememberUpdatedState(openRelease)
    val releaseLinks = remember {
        object : UriHandler {
            override fun openUri(uri: String) {
                if (uri.startsWith("$PROJECT_URL/")) onOpenRelease(uri)
            }
        }
    }
    val type = MaterialTheme.typography
    CompositionLocalProvider(LocalUriHandler provides releaseLinks) {
        Markdown(
            content = content,
            modifier = Modifier.fillMaxWidth(),
            padding = markdownPadding(block = 4.dp, list = 2.dp, listItemTop = 2.dp, listItemBottom = 2.dp),
            typography = markdownTypography(
                h1 = type.titleLarge,
                h2 = type.titleMedium,
                h3 = type.titleSmall,
                h4 = type.titleSmall,
                h5 = type.titleSmall,
                h6 = type.titleSmall,
                text = type.bodyMedium,
                paragraph = type.bodyMedium,
                ordered = type.bodyMedium,
                bullet = type.bodyMedium,
                list = type.bodyMedium,
                textLink = TextLinkStyles(style = SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)),
            ),
            error = { Text(content, modifier = it) },
        )
    }
}

private val RELEASE_DETAILS = Regex("""(?m)^[ \t]*</?details(?:[ \t]+[^>\r\n]*)?>[ \t]*$""")
private val RELEASE_SUMMARY = Regex("""(?m)^[ \t]*<summary>(.+)</summary>[ \t]*$""")
