package com.chow.pomegranate.ui.component

import com.multiplatform.webview.web.NativeWebView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.delay
import platform.CoreGraphics.CGPointMake
import platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever

@OptIn(ExperimentalForeignApi::class)
internal actual fun NativeWebView.scrollDocumentTo(offset: Int) {
    val x = scrollView.contentOffset.useContents { x }
    scrollView.setContentOffset(CGPointMake(x, offset.toDouble()), animated = offset == 0)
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
