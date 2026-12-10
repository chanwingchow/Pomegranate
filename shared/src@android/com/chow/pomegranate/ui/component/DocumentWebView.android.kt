package com.chow.pomegranate.ui.component

import android.view.View
import com.multiplatform.webview.web.NativeWebView
import kotlinx.coroutines.awaitCancellation
import kotlin.math.roundToInt

internal actual fun NativeWebView.scrollDocumentTo(offset: Int) {
    scrollTo(scrollX, (offset * resources.displayMetrics.density).roundToInt())
}

internal actual fun NativeWebView.configureDocumentViewport() {
    isVerticalScrollBarEnabled = false
    settings.apply {
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
    }
}

internal actual fun NativeWebView.setDocumentViewVisible(visible: Boolean) {
    visibility = if (visible) View.VISIBLE else View.INVISIBLE
}

internal actual suspend fun NativeWebView.observeDocumentScroll(onScroll: (Int) -> Unit) {
    val density = resources.displayMetrics.density
    setOnScrollChangeListener { _, _, y, _, oldY -> if (y != oldY) onScroll((y / density).toInt()) }
    try {
        awaitCancellation()
    } finally {
        setOnScrollChangeListener(null)
    }
}
