package com.chow.pomegranate.ui.component

import android.view.View
import androidx.compose.runtime.Composable
import com.multiplatform.webview.web.NativeWebView
import kotlinx.coroutines.awaitCancellation

@Composable
internal actual fun rememberDocumentEngine(): DocumentEngine = DocumentEngine.Ready

internal actual fun NativeWebView.scrollDocumentToTop() {
    scrollTo(scrollX, 0)
}

internal actual fun NativeWebView.configureDocumentViewport() {
    isVerticalScrollBarEnabled = false
}

internal actual fun NativeWebView.setDocumentViewVisible(visible: Boolean) {
    visibility = if (visible) View.VISIBLE else View.INVISIBLE
}

internal actual suspend fun NativeWebView.observeDocumentScroll(onScroll: (Int) -> Unit) {
    setOnScrollChangeListener { _, _, y, _, oldY -> if (y != oldY) onScroll(y) }
    try {
        awaitCancellation()
    } finally {
        setOnScrollChangeListener(null)
    }
}
