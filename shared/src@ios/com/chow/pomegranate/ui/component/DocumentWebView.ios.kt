package com.chow.pomegranate.ui.component

import androidx.compose.runtime.Composable
import com.multiplatform.webview.web.NativeWebView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.delay
import platform.CoreGraphics.CGPointMake
import platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever

@Composable
internal actual fun rememberDocumentEngine(): DocumentEngine = DocumentEngine.Ready

@OptIn(ExperimentalForeignApi::class)
internal actual fun NativeWebView.scrollDocumentToTop() {
    val x = scrollView.contentOffset.useContents { x }
    scrollView.setContentOffset(CGPointMake(x, 0.0), animated = true)
}

internal actual fun NativeWebView.configureDocumentViewport() {
    scrollView.showsVerticalScrollIndicator = false
    scrollView.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentNever
}

internal actual fun NativeWebView.setDocumentViewVisible(visible: Boolean) {
    hidden = !visible
}

@OptIn(ExperimentalForeignApi::class)
internal actual suspend fun NativeWebView.observeDocumentScroll(onScroll: (Int) -> Unit) {
    var previousOffset = 0
    while (true) {
        val offset = scrollView.contentOffset.useContents { y.toInt() }
        if (offset != previousOffset) {
            onScroll(offset)
            previousOffset = offset
        }
        delay(100)
    }
}
