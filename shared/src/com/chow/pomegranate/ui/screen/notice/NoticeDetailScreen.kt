package com.chow.pomegranate.ui.screen.notice

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.OpenInBrowser
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_notice
import com.chow.pomegranate.open_in_browser
import com.chow.pomegranate.open_link_failed
import com.chow.pomegranate.open_notice_pdf
import com.chow.pomegranate.repository.NoticeDetail
import com.chow.pomegranate.repository.NoticeRepository
import com.chow.pomegranate.service.academic.notice.model.BasicNotice
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.DocumentWebView
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.component.isStudyTwoPane
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.career.CareerTalkImageRoute
import com.chow.pomegranate.ui.theme.PomegranateExpressiveTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.annotation.KoinViewModel

/**
 * 通知详情页路由。
 *
 * 带上列表里已有的字段，进入页面直接用它们取详情。
 */
@Serializable
data class NoticeDetailRoute(
    val title: String = "",
    val date: String = "",
    val urlString: String = "",
) : NavKey

/** 通知详情页 UI 状态。 */
sealed interface NoticeDetailUiState {
    /** 加载中。 */
    data object Loading : NoticeDetailUiState

    /** 加载成功。 */
    data class Success(val detail: NoticeDetail) : NoticeDetailUiState

    /** 加载失败。 */
    data class Error(val throwable: Throwable) : NoticeDetailUiState
}

/** 通知详情页 ViewModel。 */
@KoinViewModel
class NoticeDetailViewModel(
    private val repository: NoticeRepository,
) : ViewModel() {
    /** 当前 UI 状态。 */
    val uiState: StateFlow<NoticeDetailUiState>
        field = MutableStateFlow<NoticeDetailUiState>(NoticeDetailUiState.Loading)

    /** 已加载的通知链接，避免重复请求。 */
    private var loadedUrl: String? = null
    private var request: Job? = null

    /** 加载 [notice] 的详情。 */
    fun load(notice: BasicNotice) {
        if (loadedUrl == notice.urlString && (uiState.value is NoticeDetailUiState.Success || request?.isActive == true)) return
        request?.cancel()

        loadedUrl = notice.urlString

        request = viewModelScope.launch {
            uiState.value = NoticeDetailUiState.Loading
            uiState.value = runCatching { repository.getNotice(notice) }
                .fold(
                    onSuccess = NoticeDetailUiState::Success,
                    onFailure = {
                        if (it is CancellationException) throw it else NoticeDetailUiState.Error(
                            it
                        )
                    },
                )
        }
    }
}

/**
 * 注册通知详情页导航入口。
 *
 * 标记为详情面板，宽屏时与列表并排展示。
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
fun EntryProviderScope<NavKey>.noticeDetailEntry() {
    entry<NoticeDetailRoute>(
        metadata = ListDetailSceneStrategy.detailPane(),
    ) { route ->
        NoticeDetailScreen(
            notice = BasicNotice(
                title = route.title,
                date = route.date,
                urlString = route.urlString,
            ),
        )
    }
}

/**
 * 通知详情页。
 */
@Composable
private fun NoticeDetailScreen(
    notice: BasicNotice,
    modifier: Modifier = Modifier,
    viewModel: NoticeDetailViewModel = koinViewModel(),
) {
    val backStack = LocalBackStack.current
    val uriHandler = LocalUriHandler.current
    val snackbarHostState = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val openLinkFailedMessage = stringResource(Res.string.open_link_failed)
    val openLink: (String) -> Unit = { url ->
        try {
            uriHandler.openUri(url)
        } catch (_: Exception) {
            scope.launch { snackbarHostState.showSnackbar(openLinkFailedMessage) }
        }
    }

    val twoPane = isStudyTwoPane()
    // UI 状态
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(notice.urlString) {
        viewModel.load(notice)
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            PomTopAppBar(
                title = {
                    Text(
                        stringResource(Res.string.academic_notice),
                        maxLines = 1,
                    )
                },
                navigationIcon = {
                    if (!twoPane) BackIconButton(onClick = { backStack.removeLastOrNull() })
                },
                actions = {
                    // 在浏览器打开
                    IconButton(
                        onClick = { openLink(notice.urlString) },
                    ) {
                        Icon(
                            Icons.TwoTone.OpenInBrowser,
                            contentDescription = stringResource(Res.string.open_in_browser),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        val contentPadding = innerPadding + PaddingValues(16.dp)

        when (val state = uiState) {
            is NoticeDetailUiState.Loading -> LoadingContent(contentPadding = contentPadding)

            is NoticeDetailUiState.Error -> ErrorContent(
                throwable = state.throwable,
                contentPadding = contentPadding,
            )

            is NoticeDetailUiState.Success -> NoticeDetailContent(
                detail = state.detail,
                onOpenInBrowser = openLink,
                onPreviewImage = { url, description -> backStack.add(CareerTalkImageRoute(url, description)) },
                contentPadding = innerPadding,
                coveredByImagePreview = backStack.lastOrNull() is CareerTalkImageRoute,
            )
        }
    }
}

/**
 * 通知详情内容。
 */
@Composable
private fun NoticeDetailContent(
    detail: NoticeDetail,
    onOpenInBrowser: (String) -> Unit,
    contentPadding: PaddingValues,
    onPreviewImage: (String, String) -> Unit,
    coveredByImagePreview: Boolean = false,
) {
    if (detail.html.isNotBlank()) {
        DocumentWebView(
            html = detail.html,
            onOpenLink = onOpenInBrowser,
            modifier = Modifier.fillMaxSize(),
            baseUrl = detail.urlString,
            title = detail.title,
            subtitle = detail.date,
            showBackToTop = true,
            useNoticeTypography = true,
            contentPadding = contentPadding,
            onPreviewImage = { image -> onPreviewImage(image.url, image.description) },
            coveredByImagePreview = coveredByImagePreview,
        )
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(contentPadding + PaddingValues(16.dp)),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(detail.title, style = MaterialTheme.typography.titleLarge)
            Text(
                detail.date,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        detail.pdfUrlString?.let { pdfUrl ->
            Text(
                text = stringResource(Res.string.open_notice_pdf),
                modifier = Modifier.clickable { onOpenInBrowser(pdfUrl) },
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Preview
@Composable
private fun NoticeDetailContentPreview() {
    PomegranateExpressiveTheme {
        NoticeDetailContent(
            detail = NoticeDetail(
                title = "关于 2026 年端午节放假的通知",
                date = "2026-06-01",
                urlString = "https://jwc.gdufe.edu.cn/example",
                html = "<p>各教学单位：</p><p>根据学校安排，放假三天。</p>",
            ),
            onOpenInBrowser = {},
            contentPadding = PaddingValues(16.dp),
            onPreviewImage = { _, _ -> },
        )
    }
}
