package com.chow.pomegranate.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.multiplatform.webview.web.NativeWebView
import dev.datlag.kcef.KCEF
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val engineInitialization = Mutex()
private var engineReady = false

@Composable
internal actual fun rememberDocumentEngine(): DocumentEngine {
    val state by produceState(DocumentEngine.Loading) {
        value = withContext(Dispatchers.IO) {
            engineInitialization.withLock {
                if (!engineReady) withContext(NonCancellable) {
                    var failed = false
                    val directory = File(System.getProperty("user.home"), ".pomegranate/webview")
                    KCEF.init(
                        builder = {
                            installDir(directory.resolve("engine"))
                            settings { cachePath = directory.resolve("cache").absolutePath }
                        },
                        onError = {
                            failed = true
                            it?.printStackTrace()
                        },
                        onRestartRequired = { failed = true },
                    )
                    engineReady = !failed
                }
                if (engineReady) DocumentEngine.Ready else DocumentEngine.Failed
            }
        }
    }
    return state
}

internal actual fun NativeWebView.scrollDocumentToTop() = Unit

internal actual fun NativeWebView.configureDocumentViewport() = Unit

internal actual fun NativeWebView.setDocumentViewVisible(visible: Boolean) {
    uiComponent.isVisible = visible
}

internal actual suspend fun NativeWebView.observeDocumentScroll(onScroll: (Int) -> Unit) = Unit
