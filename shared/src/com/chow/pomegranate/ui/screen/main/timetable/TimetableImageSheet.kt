package com.chow.pomegranate.ui.screen.main.timetable

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.auto
import com.chow.pomegranate.cancel
import com.chow.pomegranate.copy_image
import com.chow.pomegranate.dark
import com.chow.pomegranate.export_timetable_image
import com.chow.pomegranate.follow_theme
import com.chow.pomegranate.image_copied
import com.chow.pomegranate.image_export_failed
import com.chow.pomegranate.image_saved
import com.chow.pomegranate.light
import com.chow.pomegranate.repository.TimetableCourseCustomization
import com.chow.pomegranate.save
import com.chow.pomegranate.service.ImageFile
import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.share_image
import com.chow.pomegranate.theme_mode
import com.chow.pomegranate.timetable_card_style
import com.chow.pomegranate.timetable_card_style_colorful
import com.chow.pomegranate.timetable_card_style_primary
import com.chow.pomegranate.timetable_card_style_theme
import com.chow.pomegranate.timetable_image_ratio
import com.chow.pomegranate.reserve_top_bar
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.component.InlineLoadingIndicatorSize
import com.chow.pomegranate.ui.component.CourseBadge
import com.chow.pomegranate.ui.component.LocalAppCoroutineScope
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.LocalVisibleCourseBadges
import com.chow.pomegranate.ui.component.encodePng
import com.chow.pomegranate.ui.component.rememberImageSaver
import com.chow.pomegranate.ui.component.rememberImageSharer
import com.chow.pomegranate.ui.component.shareViaClipboard
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.theme.LocalThemePrimary
import com.chow.pomegranate.ui.theme.ThemeMode
import com.materialkolor.rememberDynamicMaterialThemeState
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

@Serializable
internal data class TimetableImageRoute(
    val timetable: Timetable,
    val campus: Campus,
    val customizations: Map<String, TimetableCourseCustomization>,
    val style: TimetableCardStyle,
    val badges: Set<CourseBadge>,
    val week: Int,
    val topInset: Int = 0,
    val bottomInset: Int = 0,
) : NavKey

@Composable
internal fun TimetableImageSheet(route: TimetableImageRoute) {
    val stack = LocalBackStack.current
    val snackbar = LocalSnackbarHostState.current
    val layer = rememberGraphicsLayer()
    val capture = remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }
    val saveImage = rememberImageSaver(chooseLocation = true)
    val shareImage = rememberImageSharer()
    val scope = rememberCoroutineScope()
    val feedback = LocalAppCoroutineScope.current ?: scope
    var busy by remember { mutableStateOf(false) }
    val title = stringResource(Res.string.export_timetable_image)
    val saved = stringResource(Res.string.image_saved)
    val copied = stringResource(Res.string.image_copied)
    val failed = stringResource(Res.string.image_export_failed)
    var mode by rememberSaveable { mutableStateOf(ThemeMode.Auto) }
    var style by rememberSaveable { mutableStateOf(route.style) }
    var ratio by rememberSaveable { mutableStateOf(ImageRatio.Auto) }

    var reserveTopBar by rememberSaveable { mutableStateOf(true) }
    val density = LocalDensity.current
    val topInset = if (reserveTopBar) route.topInset else WindowInsets.systemBars.getTop(density)
    val window = LocalWindowInfo.current.containerSize
    val colors = MaterialTheme.colorScheme
    var cachedImage by remember(route, window, mode, style, ratio, colors, topInset) { mutableStateOf<ImageFile?>(null) }

    fun finish(message: String) {
        if (stack.lastOrNull() == route) stack.removeLastOrNull()
        feedback.launch { snackbar.showSnackbar(message) }
    }

    fun export(share: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val file = cachedImage ?: run {
                    // 只请求一次绘制，等预览的实际内容录制完成后再读取。
                    val ready = CompletableDeferred<Unit>()
                    capture.value = ready
                    try {
                        checkNotNull(withTimeoutOrNull(5000) { ready.await() })
                    } finally {
                        capture.value = null
                    }
                    val bitmap = layer.toImageBitmap()
                    val bytes = withContext(Dispatchers.Default) { bitmap.encodePng() }
                    ImageFile("Timetable-${route.timetable.semester}.png", "image/png", bytes)
                        .also { cachedImage = it }
                }
                if (share) {
                    shareImage(file)
                    if (shareViaClipboard) finish(copied)
                } else if (saveImage(file, title)) finish(saved)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                finish(failed)
            } finally {
                busy = false
            }
        }
    }

    val header: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Box(Modifier.size(InlineLoadingIndicatorSize)) {
                if (busy) PomLoadingIndicator(size = InlineLoadingIndicatorSize)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    val options: @Composable () -> Unit = {
        Text(stringResource(Res.string.timetable_image_ratio), style = MaterialTheme.typography.labelLarge)
        FlowRow(
            Modifier.selectableGroup().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ImageRatio.entries.forEach { option ->
                RatioButton(option, option == ratio, !busy) { ratio = option }
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(Res.string.theme_mode), style = MaterialTheme.typography.labelLarge)
            ThemeMode.entries.forEach { option ->
                val label = when (option) {
                    ThemeMode.Auto -> Res.string.follow_theme
                    ThemeMode.Light -> Res.string.light
                    ThemeMode.Dark -> Res.string.dark
                }
                ExportOptionChip(stringResource(label), mode == option, !busy) { mode = option }
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(Res.string.timetable_card_style), style = MaterialTheme.typography.labelLarge)
            listOf(
                TimetableCardStyle.Primary to Res.string.timetable_card_style_primary,
                TimetableCardStyle.Theme to Res.string.timetable_card_style_theme,
                TimetableCardStyle.Colorful to Res.string.timetable_card_style_colorful,
            ).forEach { (option, label) ->
                ExportOptionChip(stringResource(label), style == option, !busy) { style = option }
            }
        }
    }
    val preview: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            val auto = ratio == ImageRatio.Auto
            val checked = auto && reserveTopBar
            Row(
                Modifier.heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Checkbox(
                    checked = checked,
                    enabled = auto && !busy,
                    onCheckedChange = { reserveTopBar = it },
                    modifier = Modifier.size(24.dp),
                    colors = if (auto) CheckboxDefaults.colors(
                        disabledCheckedColor = MaterialTheme.colorScheme.primary,
                        disabledUncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ) else CheckboxDefaults.colors(),
                )
                Text(
                    stringResource(Res.string.reserve_top_bar),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (auto) LocalContentColor.current else MaterialTheme.colorScheme.onSurface.copy(alpha = .38f),
                )
            }
            // 预览占满剩余区域，切换比例只改变图片在区域内的缩放。
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalVisibleCourseBadges provides route.badges) {
                    TimetableImageTheme(mode) {
                        TimetableImagePreview(layer, capture, ratio, topInset, route.bottomInset) {
                            SemesterGrid(route, style)
                        }
                    }
                }
            }
        }
    }
    val actions: @Composable () -> Unit = {
        ExportActions(!busy, { stack.removeLastOrNull() }, { export(true) }, { export(false) })
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 600.dp && density.fontScale <= 1.5f) {
            Row(
                Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) { preview() }
                Column(Modifier.width(332.dp)) {
                    header()
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        options()
                    }
                    Spacer(Modifier.height(8.dp))
                    actions()
                }
            }
        } else {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp)) {
                header()
                BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                    val availableHeight = constraints.maxHeight
                    Layout(
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        content = {
                            Column { options() }
                            preview()
                        },
                    ) { children, bounds ->
                        val controls = children[0].measure(bounds)
                        // 滚动容器的高度无界。优先用视口剩余空间，仅在预览过小时允许滚动。
                        val remaining = (availableHeight - controls.height).coerceAtLeast(180.dp.roundToPx())
                        val image = children[1].measure(bounds.copy(maxHeight = remaining))
                        layout(bounds.maxWidth, controls.height + image.height) {
                            controls.placeRelative(0, 0)
                            image.placeRelative(0, controls.height)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                actions()
            }
        }
    }
}

private fun ButtonColors.stableWhileExporting() = copy(
    disabledContainerColor = containerColor,
    disabledContentColor = contentColor,
)

@Composable
internal fun ExportActions(enabled: Boolean, onCancel: () -> Unit, onShare: () -> Unit, onSave: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
        TextButton(
            enabled = enabled, onClick = onCancel,
            colors = ButtonDefaults.textButtonColors().stableWhileExporting(),
        ) { Text(stringResource(Res.string.cancel)) }
        OutlinedButton(
            enabled = enabled, onClick = onShare,
            colors = ButtonDefaults.outlinedButtonColors().stableWhileExporting(),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true),
        ) {
            Text(stringResource(if (shareViaClipboard) Res.string.copy_image else Res.string.share_image))
        }
        Button(
            enabled = enabled, onClick = onSave,
            colors = ButtonDefaults.buttonColors().stableWhileExporting(),
        ) { Text(stringResource(Res.string.save)) }
    }
}

internal enum class ImageRatio(val label: String?, val size: IntSize?, val gridWidth: Int) {
    Auto(null, null, 600),
    Phone("9:16", IntSize(1800, 3200), 504),
    Portrait("3:4", IntSize(1800, 2400), 624),
    Square("1:1", IntSize(2160, 2160), 816),
    Landscape("16:9", IntSize(3200, 1800), 1344),
}

@Composable
internal fun TimetableImageTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val colors = if (mode == ThemeMode.Auto) MaterialTheme.colorScheme else {
        rememberDynamicMaterialThemeState(
            primary = LocalThemePrimary.current, isDark = mode == ThemeMode.Dark, isAmoled = true,
        ).colorScheme
    }
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface, content = content)
    }
}

// 生成时仍阻止操作，但不让选项在可用色和禁用色之间闪动。
@Composable
internal fun ExportOptionChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = FilterChipDefaults.filterChipColors()
    FilterChip(
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        label = { Text(label) },
        colors = colors.copy(
            disabledContainerColor = colors.containerColor,
            disabledSelectedContainerColor = colors.selectedContainerColor,
            disabledLabelColor = if (selected) colors.selectedLabelColor else colors.labelColor,
        ),
        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selected),
    )
}

@Composable
private fun RatioButton(option: ImageRatio, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.secondaryContainer else colors.surface,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        border = if (selected) BorderStroke(1.dp, colors.primary) else null,
    ) {
        Column(
            Modifier.widthIn(min = 49.dp).padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            val size = option.size
            if (size == null) {
                Icon(Icons.Rounded.AspectRatio, null, Modifier.size(20.dp))
            } else {
                val tint = LocalContentColor.current
                Canvas(Modifier.size(20.dp)) {
                    val scale = 17.dp.toPx() / maxOf(size.width, size.height)
                    val box = Size(size.width * scale, size.height * scale)
                    drawRoundRect(
                        tint, Offset(center.x - box.width / 2, center.y - box.height / 2),
                        box, CornerRadius(2.dp.toPx()), style = Stroke(1.6.dp.toPx()),
                    )
                }
            }
            Text(option.label ?: stringResource(Res.string.auto), style = MaterialTheme.typography.labelMedium)
        }
    }
}

// 自动模式按窗口原生像素排版，固定比例则根据目标画布重排七列和六个时段。
@Composable
internal fun TimetableImagePreview(
    layer: GraphicsLayer,
    capture: State<CompletableDeferred<Unit>?>,
    ratio: ImageRatio,
    topInset: Int,
    bottomInset: Int,
    content: @Composable () -> Unit,
) {
    val window = LocalWindowInfo.current.containerSize
    val output = ratio.size ?: window
    if (output.width <= 0 || output.height <= 0) return
    val auto = ratio == ImageRatio.Auto
    val top = if (auto) topInset.coerceIn(0, output.height / 3) else 0
    val bottom = if (auto) bottomInset.coerceIn(0, output.height / 3) else 0
    val density = if (auto) {
        // 横屏和分屏时压缩整张课表的逻辑尺寸，保证第 12 节仍在画面内。
        val screen = LocalDensity.current
        val fit = (output.height - top - bottom) / 600f
        Density(minOf(screen.density, fit, output.width / 320f))
    } else Density(output.width.toFloat() / ratio.gridWidth)
    val previewRadius = with(LocalDensity.current) { 8.dp.toPx() }
    CompositionLocalProvider(LocalDensity provides density) {
        Box(
            Modifier.fillMaxWidth().clearAndSetSemantics { }
                .layout { measurable, constraints ->
                    val page = measurable.measure(Constraints.fixed(output.width, output.height))
                    val scale = minOf(
                        constraints.maxWidth.toFloat() / page.width,
                        constraints.maxHeight.toFloat() / page.height,
                    )
                    layout(constraints.maxWidth, (page.height * scale).roundToInt()) {
                        val x = ((constraints.maxWidth - page.width * scale) / 2).roundToInt()
                        page.placeWithLayer(x, 0) {
                            // 圆角只裁剪预览图层，内部记录的 PNG 仍是完整直角。
                            clip = true
                            shape = RoundedCornerShape(previewRadius / scale.coerceAtLeast(.01f))
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = scale
                            scaleY = scale
                        }
                    }
                }.drawWithContent {
                    val request = capture.value
                    if (request == null || request.isCompleted) {
                        drawContent()
                    } else {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                        request.complete(Unit)
                    }
                }.background(MaterialTheme.colorScheme.surface)
                .padding(top = with(density) { top.toDp() }, bottom = with(density) { bottom.toDp() }),
        ) { content() }
    }
}
