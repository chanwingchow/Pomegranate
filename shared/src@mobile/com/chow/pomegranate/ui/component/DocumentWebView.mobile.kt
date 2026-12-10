package com.chow.pomegranate.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.multiplatform.webview.request.RequestInterceptor
import com.multiplatform.webview.request.WebRequest
import com.multiplatform.webview.request.WebRequestInterceptResult
import com.multiplatform.webview.web.NativeWebView
import com.multiplatform.webview.web.WebView
import com.multiplatform.webview.web.WebViewNavigator
import com.multiplatform.webview.web.rememberWebViewNavigator
import com.multiplatform.webview.web.rememberWebViewStateWithHTMLData
import kotlinx.coroutines.launch

internal actual val documentViewAppliesContentPadding: Boolean = false

internal expect fun NativeWebView.scrollDocumentTo(offset: Int)

internal expect fun NativeWebView.configureDocumentViewport()

internal expect fun NativeWebView.setDocumentViewVisible(visible: Boolean)

internal expect suspend fun NativeWebView.observeDocumentScroll(onScroll: (Int) -> Unit)

@Composable
internal actual fun PlatformDocumentWebView(
    html: String,
    onOpenLink: (String) -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
    backgroundColor: Color,
    showBackToTop: Boolean,
    coveredByImagePreview: Boolean,
    scrollPosition: ReaderScrollPosition,
    onScroll: ((Int) -> Unit)?,
) = key(html) {
    Box(modifier) {
        val state = rememberWebViewStateWithHTMLData(html, baseUrl = DocumentUrl, historyUrl = DocumentUrl)
        var restored by remember(scrollPosition) { mutableStateOf(scrollPosition.offset == 0) }
        val pageLoading = state.isLoading || !restored
        val showNativeView = !coveredByImagePreview && !pageLoading
        state.webSettings.backgroundColor = backgroundColor
        state.webSettings.apply {
            isJavaScriptEnabled = false
            androidWebSettings.useWideViewPort = true
        }
        val openLink by rememberUpdatedState(onOpenLink)
        val interceptor = remember {
            object : RequestInterceptor {
                override fun onInterceptUrlRequest(
                    request: WebRequest,
                    navigator: WebViewNavigator,
                ): WebRequestInterceptResult {
                    val url = request.url
                    if (url == DocumentUrl || url.startsWith("$DocumentUrl#") ||
                        url == "about:blank" || url.startsWith("about:blank#") ||
                        url.startsWith("data:text/html", ignoreCase = true)
                    ) {
                        return WebRequestInterceptResult.Allow
                    }
                    if (isExternalDocumentLink(url)) {
                        navigator.coroutineScope.launch { openLink(url) }
                    }
                    return WebRequestInterceptResult.Reject
                }
            }
        }
        val navigator = rememberWebViewNavigator(requestInterceptor = interceptor)
        val scrollCallback by rememberUpdatedState(onScroll)
        var nativeView by remember { mutableStateOf<NativeWebView?>(null) }
        SideEffect { nativeView?.setDocumentViewVisible(showNativeView) }
        var showTopButton by remember { mutableStateOf(false) }
        LaunchedEffect(nativeView, state.isLoading, scrollPosition) {
            val view = nativeView ?: return@LaunchedEffect
            if (!restored && !state.isLoading) {
                view.scrollDocumentTo(scrollPosition.offset)
                scrollCallback?.invoke(scrollPosition.offset)
                restored = true
            }
        }
        LaunchedEffect(nativeView, restored, showBackToTop, scrollPosition) {
            if (!restored) return@LaunchedEffect
            var previousOffset = scrollPosition.offset
            nativeView?.observeDocumentScroll { offset ->
                if (showBackToTop) showTopButton = offset > 0 && offset < previousOffset
                previousOffset = offset
                scrollPosition.offset = offset.coerceAtLeast(0)
                scrollCallback?.invoke(offset)
            }
        }
        WebView(
            state = state,
            modifier = Modifier.fillMaxSize(),
            captureBackPresses = false,
            navigator = navigator,
            onCreated = { view ->
                view.configureDocumentViewport()
                view.setDocumentViewVisible(showNativeView)
                nativeView = view
            },
            onDispose = { _: NativeWebView -> nativeView = null },
        )
        if (pageLoading) {
            LoadingContent(Modifier.matchParentSize(), contentPadding = contentPadding)
        } else if (showBackToTop) {
            Box(Modifier.align(Alignment.BottomEnd).padding(contentPadding).padding(16.dp)) {
                BackToTopButton(showTopButton) { nativeView?.scrollDocumentTo(0) }
            }
        }
    }
}
