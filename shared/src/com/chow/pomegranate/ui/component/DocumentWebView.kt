package com.chow.pomegranate.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.load_failed
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.multiplatform.webview.request.RequestInterceptor
import com.multiplatform.webview.request.WebRequest
import com.multiplatform.webview.request.WebRequestInterceptResult
import com.multiplatform.webview.web.NativeWebView
import com.multiplatform.webview.web.WebView
import com.multiplatform.webview.web.WebViewNavigator
import com.multiplatform.webview.web.rememberWebViewNavigator
import com.multiplatform.webview.web.rememberWebViewStateWithHTMLData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

private const val DocumentUrl = "https://reader.pomegranate.invalid/"
private const val DocumentImageUrl = "${DocumentUrl}image/"
private val NoticeSpacer = Regex("[\\u00a0\\u3000 ]{4,}")
private val WhiteBackground = Regex(
    """(?i)(^|;)\s*background(?:-color)?\s*:\s*(?:white|#fff(?:fff)?|rgb\(\s*255\s*,\s*255\s*,\s*255\s*\))\s*(?:!important\s*)?(?=;|$)""",
)
private val TextColor = Regex("""(?i)(^|;)\s*color\s*:\s*([^;!]+)(\s*!important\s*)?(?=;|$)""")
private val BackgroundColor = Regex("""(?i)(^|;)\s*background(?:-color)?\s*:\s*([^;!]+)\s*(?:!important\s*)?(?=;|$)""")
private val RgbColor = Regex("""(?i)rgb\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*\)""")
private val PositionedMedia = Regex("""(?i)(?:^|;)\s*position\s*:\s*(?:absolute|fixed)\b""")

internal enum class DocumentEngine { Loading, Ready, Failed }

@Composable
internal expect fun rememberDocumentEngine(): DocumentEngine

internal expect fun NativeWebView.scrollDocumentToTop()

internal expect fun NativeWebView.configureDocumentViewport()

internal expect fun NativeWebView.setDocumentViewVisible(visible: Boolean)

internal expect suspend fun NativeWebView.observeDocumentScroll(onScroll: (Int) -> Unit)

internal data class DocumentImage(val url: String, val description: String)

internal data class ReaderDocument(val html: String, val images: List<DocumentImage>)

@Composable
internal fun DocumentWebView(
    html: String,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    baseUrl: String = "",
    title: String = "",
    subtitle: String = "",
    showBackToTop: Boolean = false,
    useNoticeTypography: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onPreviewImage: ((DocumentImage) -> Unit)? = null,
    coveredByImagePreview: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val darkSurface = colors.surface.takeIf { it.luminance() < .25f }
    val body = MaterialTheme.typography.bodyLarge
    val heading = MaterialTheme.typography.titleLarge
    val subheading = MaterialTheme.typography.titleMedium
    val caption = MaterialTheme.typography.bodyMedium
    val density = LocalDensity.current
    val bodySize = with(density) { body.fontSize.toDp().value }
    val bodyLineHeight = with(density) { body.lineHeight.toDp().value }
    val headingSize = with(density) { heading.fontSize.toDp().value }
    val subheadingSize = with(density) { subheading.fontSize.toDp().value }
    val captionSize = with(density) { caption.fontSize.toDp().value }
    val direction = LocalLayoutDirection.current
    val topPadding = (contentPadding.calculateTopPadding() + 4.dp).value
    val rightPadding = (contentPadding.calculateRightPadding(direction) + 16.dp).value
    val bottomPadding = (contentPadding.calculateBottomPadding() + 32.dp).value
    val leftPadding = (contentPadding.calculateLeftPadding(direction) + 16.dp).value
    val style = """
        html { background: ${colors.surface.css()}; color: ${colors.onSurface.css()}; color-scheme: ${if (darkSurface == null) "light" else "dark"}; -webkit-text-size-adjust: 100%; text-size-adjust: 100%; scrollbar-width: none; }
        html::-webkit-scrollbar { display: none; }
        body { margin: 0; font: ${bodySize}px/${bodyLineHeight}px sans-serif; overflow-wrap: anywhere; }
        main { padding: ${topPadding}px ${rightPadding}px ${bottomPadding}px ${leftPadding}px; box-sizing: border-box; }
        .pom-heading { margin: 8px 0 16px; }
        .pom-heading h1 { font-size: ${headingSize}px; line-height: 1.3; margin: 0 0 4px; }
        .pom-heading time { font-size: ${captionSize}px; color: ${colors.onSurfaceVariant.css()}; }
        main :is(h1, h2, h3, h4, h5, h6) { line-height: 1.3; }
        main h1 { font-size: ${headingSize}px; }
        main :is(h2, h3, h4, h5, h6) { font-size: ${subheadingSize}px; }
        main :is(mark, .pom-highlight) { background: ${colors.tertiaryContainer.css()} !important; color: ${colors.onTertiaryContainer.css()} !important; }
        main .pom-alert-text { color: ${colors.error.css()} !important; }
        a { color: ${colors.primary.css()}; }
        img { max-width: 100%; height: auto; }
        table { border-collapse: collapse; overflow-wrap: normal; }
        table :is(td, th) { border: 1px solid ${colors.outlineVariant.css()}; padding: 4px 6px; }
        ${if (darkSurface != null) "table, table :is(td, th) { border-color: ${colors.outline.css()} !important; }" else ""}
        .pom-table { max-width: 100%; overflow-x: auto; }
        br + br:not(table br) { display: none; }
        .pom-notice { overflow-x: clip; }
        .pom-notice article * { font-family: inherit !important; font-size: inherit !important; line-height: inherit !important; letter-spacing: normal !important; }
        .pom-notice article :is(p, div):not(table *) {
            margin-inline: 0 !important; padding-inline: 0 !important;
            max-inline-size: 100% !important; text-indent: 0 !important;
            white-space: normal !important; overflow-wrap: anywhere !important;
        }
        .pom-notice article p:not(table *) { margin-block: 0 .65em !important; }
        .pom-notice .pom-media-block { margin: 12px 0 16px; text-align: center; }
        .pom-notice .pom-positioned-media {
            position: static !important; display: inline-block !important;
            margin: 0 !important; max-inline-size: 100% !important; height: auto !important;
        }
    """.trimIndent()
    val previewImages = onPreviewImage != null
    val document by produceState<ReaderDocument?>(
        null, html, baseUrl, title, subtitle, style, useNoticeTypography, darkSurface, previewImages,
    ) {
        value = withContext(Dispatchers.Default) {
            readerHtml(html, baseUrl, title, subtitle, style, useNoticeTypography, darkSurface, previewImages)
        }
    }
    val engine = rememberDocumentEngine()

    Box(modifier) {
        val reader = document
        when {
            engine == DocumentEngine.Failed -> Text(
                text = stringResource(Res.string.load_failed),
                modifier = Modifier.align(Alignment.Center),
            )

            engine == DocumentEngine.Loading || reader == null -> LoadingContent(
                Modifier.fillMaxSize(), contentPadding = contentPadding,
            )

            else -> {
                val state = rememberWebViewStateWithHTMLData(reader.html, baseUrl = DocumentUrl, historyUrl = DocumentUrl)
                state.webSettings.apply {
                    isJavaScriptEnabled = false
                    backgroundColor = colors.surface
                    androidWebSettings.useWideViewPort = true
                    desktopWebSettings.disablePopupWindows = true
                }
                val openLink by rememberUpdatedState<(String) -> Unit> { url ->
                    if (url.startsWith(DocumentImageUrl)) {
                        val index = url.removePrefix(DocumentImageUrl).toIntOrNull()
                        val image = index?.let { reader.images.getOrNull(it) }
                        if (image != null) onPreviewImage?.invoke(image)
                    } else {
                        onOpenLink(url)
                    }
                }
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
                            if (url.linkScheme() in setOf("http", "https", "mailto", "tel")) {
                                navigator.coroutineScope.launch { openLink(url) }
                            }
                            return WebRequestInterceptResult.Reject
                        }
                    }
                }
                val navigator = rememberWebViewNavigator(requestInterceptor = interceptor)
                var nativeView by remember { mutableStateOf<NativeWebView?>(null) }
                SideEffect { nativeView?.setDocumentViewVisible(!coveredByImagePreview) }
                var previousOffset by remember(reader.html) { mutableStateOf(0) }
                var showTopButton by remember(reader.html) { mutableStateOf(false) }
                LaunchedEffect(nativeView, reader.html, showBackToTop) {
                    if (showBackToTop) nativeView?.observeDocumentScroll { offset ->
                        showTopButton = offset > 0 && offset < previousOffset
                        previousOffset = offset
                    }
                }
                WebView(
                    state = state,
                    modifier = Modifier.fillMaxSize(),
                    captureBackPresses = false,
                    navigator = navigator,
                    onCreated = { view ->
                        view.configureDocumentViewport()
                        nativeView = view
                    },
                    onDispose = { _: NativeWebView -> nativeView = null },
                )
                if (showBackToTop) {
                    Box(Modifier.align(Alignment.BottomEnd).padding(contentPadding).padding(16.dp)) {
                        BackToTopButton(showTopButton) { nativeView?.scrollDocumentToTop() }
                    }
                }
            }
        }
    }
}

internal fun readerHtml(
    html: String,
    baseUrl: String,
    title: String,
    subtitle: String,
    style: String,
    useNoticeTypography: Boolean = false,
    darkSurface: Color? = null,
    previewImages: Boolean = false,
): ReaderDocument {
    val document = Ksoup.parse(html, baseUri = baseUrl)
    document.outputSettings().prettyPrint(false)
    val body = document.body()
    document.select("script, iframe, frame, object, embed, base, meta, link:not([rel=stylesheet])").remove()
    document.select("[ping], [download], [target], [srcset], [action], [autofocus]").forEach {
        it.removeAttr("ping").removeAttr("download").removeAttr("target")
            .removeAttr("srcset").removeAttr("action").removeAttr("autofocus")
    }
    normalizeDocumentColors(body, darkSurface)
    document.select("a[href], img[src], link[href]").forEach { element ->
        val attribute = if (element.normalName() == "img") "src" else "href"
        val raw = element.attr(attribute).trim()
        val resolved = when {
            element.normalName() == "a" && raw.startsWith('#') -> raw
            element.normalName() == "a" && raw.linkScheme() in setOf("mailto", "tel") -> raw
            element.normalName() == "img" && raw.startsWith("data:image/", ignoreCase = true) -> raw
            else -> element.absUrl(attribute).takeIf { it.linkScheme() in setOf("http", "https") }
        }
        if (resolved == null) element.removeAttr(attribute) else element.attr(attribute, resolved)
    }
    body.select("p, div").asReversed().forEach { element ->
        if (element.closest("table") == null && element.text().all { it.isWhitespace() || it == '\u200b' || it == '\ufeff' } &&
            element.selectFirst("[id], [name], a, img, picture, table, hr, video, audio, input, select, button") == null
        ) {
            element.remove()
        }
    }
    if (useNoticeTypography) {
        removeRepeatedNoticeHeading(body, title)
        reflowPositionedNoticeImages(body)
        body.getAllElements().filter { it.closest("table, pre, code") == null }.forEach { element ->
            element.textNodes().forEach { text ->
                val original = text.getWholeText()
                val normalized = original.replace(NoticeSpacer, " ")
                if (normalized != original) text.text(normalized)
            }
        }
    }
    body.select("table").filter { it.parents().none { parent -> parent.normalName() == "table" } }
        .forEach { it.wrap("<div class=\"pom-table\"></div>") }
    val images = if (previewImages) addImagePreviewLinks(body) else emptyList()

    val heading = Element("header").addClass("pom-heading")
    if (title.isNotBlank()) heading.appendElement("h1").text(title)
    if (subtitle.isNotBlank()) heading.appendElement("time").text(subtitle)
    val head = document.head()
    head.appendElement("style").appendText(style)
    head.prependElement("meta").attr("name", "viewport").attr("content", "width=device-width, initial-scale=1")
    head.prependElement("meta").attr("http-equiv", "Content-Security-Policy").attr(
        "content",
        "default-src 'none'; img-src https: http: data:; style-src 'unsafe-inline' https: http:; " +
            "font-src https: http: data:; base-uri 'none'; form-action 'none'",
    )
    head.prependElement("meta").attr("charset", "utf-8")
    val main = Element("main")
    if (useNoticeTypography) main.addClass("pom-notice")
    if (heading.childrenSize() > 0) main.appendChild(heading)
    if (useNoticeTypography) main.appendElement("article").html(body.html()) else main.append(body.html())
    body.empty().appendChild(main)
    return ReaderDocument("<!doctype html>${document.selectFirst("html")!!.outerHtml()}", images)
}

private fun reflowPositionedNoticeImages(body: Element) {
    val figuresByParagraph = mutableMapOf<Element, Element>()
    for (positioned in body.select("[style]")) {
        if (!PositionedMedia.containsMatchIn(positioned.attr("style")) || positioned.closest("table") != null ||
            (positioned.normalName() != "img" && positioned.selectFirst("img") == null)
        ) continue

        val media = positioned.closest("a") ?: positioned
        val caption = media.select(".wp_normal_image_title, figcaption").text()
        if (media.hasText() && media.text() != caption) continue

        positioned.addClass("pom-positioned-media")
        val paragraph = media.closest("p") ?: continue
        if (paragraph == media) continue

        val figure = figuresByParagraph.getOrPut(paragraph) {
            Element("figure").addClass("pom-media-block").also { paragraph.after(it) }
        }
        figure.appendChild(media)
    }
}

private fun addImagePreviewLinks(body: Element): List<DocumentImage> = buildList {
    for (image in body.select("img[src]:not(.sudy-attachment-icon)")) {
        val url = image.attr("src")
        val link = image.closest("a")
        if (url.linkScheme() !in setOf("http", "https") || link?.hasAttr("href") == true) continue
        val preview = "$DocumentImageUrl$size"
        val picture = image.closest("picture") ?: image
        if (link == null) picture.wrap("<a href=\"$preview\"></a>") else link.attr("href", preview)
        add(DocumentImage(url, image.attr("alt").trim()))
    }
}

private fun removeRepeatedNoticeHeading(body: Element, title: String) {
    val expected = title.filterNot(Char::isWhitespace)
    if (expected.isEmpty()) return
    val blocks = body.select("p, h1, h2, h3, h4, h5, h6")
        .asSequence().filter { it.closest("table") == null }.take(8)
        .filter { it.selectFirst("a[href], img") == null }.toList()
    for ((index, block) in blocks.withIndex()) {
        val text = block.text().filterNot(Char::isWhitespace)
        if (text == expected) {
            block.remove()
            return
        }
        val next = blocks.getOrNull(index + 1) ?: break
        if (text.isNotEmpty() && expected.startsWith(text) && block.nextElementSibling() == next &&
            text + next.text().filterNot(Char::isWhitespace) == expected
        ) {
            block.remove()
            next.remove()
            return
        }
    }
}

private fun normalizeDocumentColors(body: Element, darkSurface: Color?) {
    val styled = body.select("[style], [bgcolor], font[color]")
    for (element in styled) {
        val style = element.attr("style")
        val fill = BackgroundColor.findAll(style).lastOrNull()?.groupValues?.get(2)?.readerColor()
            ?: element.attr("bgcolor").readerColor()
        if (fill != null && fill.red >= .9f && fill.green >= .78f && fill.blue <= .35f) {
            element.addClass("pom-highlight")
            element.removeAttr("bgcolor").removeAttr("color")
            val withoutBackground = BackgroundColor.replace(style) { it.groupValues[1] }
            val cleaned = TextColor.replace(withoutBackground) { it.groupValues[1] }.trim(';', ' ')
            if (cleaned.isBlank()) element.removeAttr("style") else element.attr("style", cleaned)
            continue
        }
        val inlineText = element.normalName() in setOf("span", "font", "strong", "b", "em", "i")
        val foreground = TextColor.findAll(style).lastOrNull()?.groupValues?.get(2)?.readerColor()
            ?: element.attr("color").readerColor()
        val useAlertColor = foreground != null && foreground.red >= .58f &&
            foreground.red - foreground.green >= .42f && foreground.red - foreground.blue >= .38f
        if (useAlertColor || inlineText || darkSurface != null) {
            var cleaned = style
            if (useAlertColor) {
                element.addClass("pom-alert-text").removeAttr("color")
                cleaned = TextColor.replace(cleaned) { it.groupValues[1] }
            }
            if (inlineText || darkSurface != null) cleaned = WhiteBackground.replace(cleaned) { it.groupValues[1] }
            cleaned = cleaned.trim(';', ' ')
            if (cleaned.isBlank()) element.removeAttr("style") else element.attr("style", cleaned)
            if (element.attr("bgcolor").readerColor() == Color.White) element.removeAttr("bgcolor")
        }
    }
    if (darkSurface == null) return
    for (element in styled) {
        val style = element.attr("style")
        if (generateSequence(element) { it.parent() }.any {
                it.hasClass("pom-highlight") || it.hasClass("pom-alert-text")
            }
        ) continue
        val fill = BackgroundColor.findAll(style).lastOrNull()?.groupValues?.get(2)?.readerColor()
            ?: element.attr("bgcolor").readerColor()
        if (fill != null && fill.luminance() > .30f) {
            val foreground = TextColor.findAll(style).lastOrNull()?.groupValues?.get(2)?.readerColor()
                ?: element.attr("color").readerColor()
            if (foreground == null || (fill.luminance() + .05f) / (foreground.luminance() + .05f) < 4.5f) {
                element.attr("style", "${style.trimEnd(';')};color: #000000 !important")
            }
            continue
        }
        if (generateSequence(element) { it.parent() }.any {
                it.hasAttr("bgcolor") || BackgroundColor.findAll(it.attr("style"))
                    .any { background -> !background.groupValues[2].trim().equals("transparent", ignoreCase = true) }
            }
        ) continue

        val colors = TextColor.replace(style) { match ->
            val accessibleColor = match.groupValues[2].readerColor()?.readableText(darkSurface)
            if (accessibleColor == null) match.value
            else "${match.groupValues[1]}color: $accessibleColor${match.groupValues[3]}"
        }
        if (colors != style) element.attr("style", colors)
        if (element.normalName() == "font") {
            val color = element.attr("color").readerColor()?.readableText(darkSurface)
            if (color == "inherit") element.removeAttr("color")
            else if (color != null) element.attr("color", color)
        }
    }
}

private fun String.readerColor(): Color? {
    val value = trim().lowercase()
    return when (value) {
        "black" -> Color.Black
        "white" -> Color.White
        "red" -> Color.Red
        "blue" -> Color.Blue
        else -> {
            val hex = value.removePrefix("#")
            if (value.startsWith('#') && hex.length in setOf(3, 6)) {
                val expanded = if (hex.length == 3) hex.map { "$it$it" }.joinToString("") else hex
                expanded.toIntOrNull(16)?.let { Color(it or 0xff000000.toInt()) }
            } else {
                val rgb = RgbColor.matchEntire(value)?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: -1 }
                if (rgb != null && rgb.all { it in 0..255 }) Color(rgb[0], rgb[1], rgb[2]) else null
            }
        }
    }
}

private fun Color.readableText(background: Color): String? {
    val minimumLuminance = (background.luminance() + .05f) * 4.5f - .05f
    if (luminance() >= minimumLuminance) return null
    if (red == green && green == blue) return "inherit"
    return (1..20).asSequence().map { lerp(this, Color.White, it / 20f) }
        .firstOrNull { it.luminance() >= minimumLuminance }?.css() ?: Color.White.css()
}

private fun Color.css(): String = "#${(toArgb() and 0xffffff).toString(16).padStart(6, '0')}"

private fun String.linkScheme(): String = substringBefore(':', "").lowercase()
