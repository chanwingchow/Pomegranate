package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_program
import com.chow.pomegranate.no_degree_plan
import com.chow.pomegranate.refresh
import com.chow.pomegranate.ui.component.AcademicRefreshFeedback
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.DocumentWebView
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.NotLoggedInContent
import com.chow.pomegranate.ui.component.PomPullToRefreshBox
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.LoginRoute
import com.chow.pomegranate.ui.theme.PomegranateExpressiveTheme
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * 培养方案页路由。
 */
@Serializable
data object AcademicProgramRoute : NavKey

/**
 * 注册培养方案页导航入口。
 */
fun EntryProviderScope<NavKey>.academicProgramEntry() {
    entry<AcademicProgramRoute> {
        AcademicProgramScreen()
    }
}

/**
 * 培养方案页。
 */
@Composable
private fun AcademicProgramScreen(
    modifier: Modifier = Modifier,
    viewModel: AcademicProgramViewModel = koinViewModel(),
) {
    AcademicProgramContent(
        viewModel = viewModel,
        modifier = modifier,
    )
}

@Preview
@Composable
private fun AcademicProgramContentPreview() {
    PomegranateExpressiveTheme {
        AcademicProgramContent()
    }
}

/**
 * 培养方案页内容。
 */
@Composable
private fun AcademicProgramContent(
    modifier: Modifier = Modifier,
    viewModel: AcademicProgramViewModel? = null,
) {
    val backStack = LocalBackStack.current
    // 打开培养方案中的链接
    val uriHandler = LocalUriHandler.current

    // UI 状态
    viewModel?.let { AcademicRefreshFeedback(it.refreshFailures) }
    val refreshing = viewModel?.isRefreshing?.collectAsState()?.value == true
    val uiState = viewModel?.uiState?.collectAsState()?.value

    Scaffold(
        modifier = modifier,
        topBar = {
            PomTopAppBar(
                title = {
                    Text(
                        stringResource(Res.string.academic_program),
                    )
                },
                navigationIcon = {
                    // 返回按钮
                    BackIconButton(
                        onClick = { backStack.removeLastOrNull() },
                    )
                },
                actions = {
                    // 刷新
                    IconButton(
                        onClick = { viewModel?.refresh() },
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = stringResource(Res.string.refresh),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        val contentPadding = innerPadding + PaddingValues(16.dp)

        PomPullToRefreshBox(
            refreshing && uiState is AcademicProgramUiState.Success, { viewModel?.refresh() },
            contentPadding = innerPadding, enabled = uiState is AcademicProgramUiState.Success
        ) {
            when (uiState) {
                is AcademicProgramUiState.NotLoggedIn -> {
                    // 未登录，不请求受保护接口，直接引导登录
                    NotLoggedInContent(
                        onLogin = { backStack.add(LoginRoute) },
                        contentPadding = contentPadding,
                    )
                }

                is AcademicProgramUiState.Error -> {
                    // 加载失败
                    ErrorContent(
                        throwable = uiState.throwable,
                        contentPadding = contentPadding,
                    )
                }

                is AcademicProgramUiState.Success -> {
                    // 培养方案内容
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        if (uiState.html.isBlank()) EmptyContent(
                            contentPadding = contentPadding,
                            message = stringResource(Res.string.no_degree_plan)
                        )
                        else DocumentWebView(
                            html = uiState.html,
                            onOpenLink = { runCatching { uriHandler.openUri(it) } },
                            modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
                            showBackToTop = true,
                            contentPadding = innerPadding,
                        )
                    }
                }

                else -> {
                    // 加载中
                    LoadingContent(
                        contentPadding = contentPadding,
                    )
                }
            }
        }
    }
}
