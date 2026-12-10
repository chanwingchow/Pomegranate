package com.chow.pomegranate.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import ca.weblite.webview.WebViewPopupEvent
import ca.weblite.webview.WebViewPopupHandler
import ca.weblite.webview.swing.WebViewComponent
import com.chow.pomegranate.Res
import com.chow.pomegranate.career_talk_image_preview
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import de.charlex.compose.htmltext.material3.HtmlText
import java.awt.Color as AwtColor
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource

internal actual val documentViewAppliesContentPadding: Boolean = true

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
) {
    key(html) {
        var webView by remember { mutableStateOf<WebViewComponent?>(null) }
        var nativeLoadFailed by remember { mutableStateOf(false) }
        LaunchedEffect(webView) {
            val view = webView ?: return@LaunchedEffect
            // Check for the local document without waiting for its remote images.
            val loaded = withTimeoutOrNull(5_000) {
                var rendered = false
                while (!rendered) {
                    // A navigation may discard a script queued against the initial blank page.
                    rendered = withTimeoutOrNull(250) {
                        val ready = runCatching {
                            view.evalAsync("return document.querySelector('main') !== null;").await() == "true"
                        }.getOrDefault(false)
                        currentCoroutineContext().ensureActive()
                        ready
                    } == true
                    if (!rendered) delay(50)
                }
                true
            }
            if (loaded != true) {
                nativeLoadFailed = true
            } else {
                view.evalAsync("""
                    window.scrollTo(0, ${scrollPosition.offset});
                    let pending = false;
                    window.addEventListener('scroll', () => {
                        if (pending) return;
                        pending = true;
                        setTimeout(() => {
                            pending = false;
                            window.pomegranateReaderScroll(Math.round(window.scrollY));
                        }, 100);
                    }, { passive: true });
                """.trimIndent())
            }
        }
        val document by produceState<Result<Path>?>(null) {
            var createdFile: Path? = null
            try {
                value = Result.success(withContext(Dispatchers.IO) {
                    check(WebViewComponent.isNavigationHandlerSupported())
                    Files.createTempFile("pomegranate-reader-", ".html").also { file ->
                        createdFile = file
                        Files.writeString(file, html)
                    }.toRealPath()
                })
                awaitCancellation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                value = Result.failure(failure)
            } catch (failure: LinkageError) {
                value = Result.failure(failure)
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    createdFile?.let { runCatching { Files.deleteIfExists(it) } }
                }
            }
        }
        val result = document
        val path = result?.getOrNull()
        when {
            result == null -> LoadingContent(modifier, contentPadding = contentPadding)
            path == null || nativeLoadFailed -> FallbackDocument(html, onOpenLink, modifier, contentPadding)
            else -> {
                val openLink by rememberUpdatedState(onOpenLink)
                val scrollCallback by rememberUpdatedState(onScroll)
                val scope = rememberCoroutineScope()
                val panelSize = if (coveredByImagePreview) {
                    // Keep the loaded page while removing the SwingPanel's cutout from the preview.
                    Modifier.wrapContentSize(Alignment.TopStart).size(0.dp)
                } else {
                    Modifier
                }
                SwingPanel(
                    factory = {
                        WebViewComponent.create().apply {
                            background = AwtColor(backgroundColor.toArgb(), true)
                            setNavigationHandler { request ->
                                val url = request.url()
                                if (isReaderPage(url, path)) {
                                    true
                                } else {
                                    if (isExternalDocumentLink(url)) {
                                        scope.launch { openLink(url) }
                                    }
                                    false
                                }
                            }
                            setPopupHandler(BlockDocumentPopups)
                            setPermissionHandler { it.deny() }
                            setDefaultContextMenuEnabled(false)
                            addJavascriptCallback("pomegranateReaderScroll") { argument ->
                                val offset = argument.trim(' ', '[', ']', '"').toIntOrNull()?.coerceAtLeast(0)
                                if (offset != null) scope.launch {
                                    scrollPosition.offset = offset
                                    scrollCallback?.invoke(offset)
                                }
                            }
                            setUrl(path.toUri().toASCIIString())
                        }
                    },
                    // A native desktop view is above Compose content in the window.
                    modifier = modifier.fillMaxSize().padding(contentPadding).then(panelSize),
                    update = {
                        it.isVisible = !coveredByImagePreview
                        webView = it
                    },
                )
            }
        }
    }
}

@Composable
private fun FallbackDocument(
    html: String,
    onOpenLink: (String) -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
) {
    val previewLabel = stringResource(Res.string.career_talk_image_preview)
    val body = remember(html, previewLabel) { fallbackDocumentHtml(html, previewLabel) }
    Column(
        modifier.padding(contentPadding).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        HtmlText(text = body, onUriClick = onOpenLink, style = MaterialTheme.typography.bodyLarge)
    }
}

internal fun fallbackDocumentHtml(html: String, previewLabel: String): String {
    val body = Ksoup.parse(html).body()
    body.select("br + br").filter { it.closest("table") == null }.forEach(Element::remove)
    body.select("a[href] > img").forEach { image ->
        // HtmlText cannot draw the WebView's clickable image. Keep its preview link readable.
        val label = image.attr("alt").ifBlank { previewLabel }
        image.replaceWith(Element("span").text(label))
    }
    return body.html()
}

private object BlockDocumentPopups : WebViewPopupHandler {
    override fun popupRequested(event: WebViewPopupEvent): Boolean = false
}

private fun isReaderPage(url: String, path: Path): Boolean {
    val address = url.substringBefore('#')
    if (address == "about:blank") return true
    if (!address.startsWith("file:", ignoreCase = true)) return false
    return runCatching { Path.of(URI(address)) == path }.getOrDefault(false)
}
