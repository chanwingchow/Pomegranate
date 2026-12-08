package com.chow.pomegranate.ui.screen.career

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import coil3.compose.AsyncImage
import com.chow.pomegranate.Res
import com.chow.pomegranate.career_talk_image_preview
import com.chow.pomegranate.career_talk_image_saved
import com.chow.pomegranate.career_talk_save_image
import com.chow.pomegranate.close
import com.chow.pomegranate.save_failed
import com.chow.pomegranate.service.career.CareerTalkImageFile
import com.chow.pomegranate.service.career.CareerTalks
import com.chow.pomegranate.ui.component.InlineLoadingIndicatorSize
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.PomLoadingIndicator
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.navigation.popDestination
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Serializable
internal data class CareerTalkImageRoute(val url: String, val description: String) : NavKey

@Composable
internal expect fun rememberCareerTalkImageSaver(): suspend (CareerTalkImageFile, String) -> Boolean

@Composable
internal expect fun CareerTalkImageSystemBars()

@Composable
internal fun CareerTalkImagePreview(route: CareerTalkImageRoute) {
    val backStack = LocalBackStack.current
    val talks = koinInject<CareerTalks>()
    val saveImage = rememberCareerTalkImageSaver()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val saveLabel = stringResource(Res.string.career_talk_save_image)
    val saved = stringResource(Res.string.career_talk_image_saved)
    val saveFailed = stringResource(Res.string.save_failed)
    var saving by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val closePreview: () -> Unit = {
        if (backStack.lastOrNull() == route) backStack.popDestination()
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = backStack.lastOrNull() == route,
        onBackCompleted = closePreview,
    )

    CareerTalkImageSystemBars()
    MaterialTheme(colorScheme = darkColorScheme(primary = Color.White)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Box(Modifier.fillMaxSize()) {
                key(route.url, retry) {
                    ZoomableCareerTalkImage(
                        route, Modifier.fillMaxSize(), onDismiss = closePreview, onRetry = { retry++ },
                    )
                }
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        .windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .65f), Color.Transparent))),
                )
                val buttonBackground = Color.Black.copy(alpha = .55f)
                val buttonColors = IconButtonDefaults.iconButtonColors(
                    containerColor = buttonBackground,
                    disabledContainerColor = buttonBackground,
                )
                Row(
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = closePreview, colors = buttonColors) {
                        Icon(Icons.Rounded.Close, stringResource(Res.string.close))
                    }
                    IconButton(
                        enabled = !saving,
                        colors = buttonColors,
                        onClick = {
                            saving = true
                            scope.launch {
                                val message = try {
                                    saved.takeIf { saveImage(talks.downloadImage(route.url), saveLabel) }
                                } catch (cancellation: CancellationException) {
                                    throw cancellation
                                } catch (_: Exception) {
                                    saveFailed
                                } finally {
                                    saving = false
                                }
                                message?.let { snackbar.showSnackbar(it) }
                            }
                        },
                    ) {
                        if (saving) PomLoadingIndicator(size = InlineLoadingIndicatorSize)
                        else Icon(Icons.Rounded.Download, contentDescription = saveLabel)
                    }
                }
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .windowInsetsBottomHeight(WindowInsets.navigationBars)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .5f)))),
                )
                SnackbarHost(
                    snackbar,
                    Modifier.align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
                )
            }
        }
    }
}

@Composable
private fun ZoomableCareerTalkImage(
    route: CareerTalkImageRoute,
    modifier: Modifier,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
) {
    var intrinsicSize by remember { mutableStateOf(Size.Zero) }
    var failed by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val dismiss by rememberUpdatedState(onDismiss)
    Box(
        modifier = modifier.clipToBounds()
            .pointerInput(intrinsicSize) {
                fun hitsImage(position: Offset): Boolean {
                    val fitted = intrinsicSize.fitIn(Size(size.width.toFloat(), size.height.toFloat()))
                    val center = Offset(size.width / 2f, size.height / 2f) + offset
                    return !fitted.isEmpty() &&
                        abs(position.x - center.x) <= fitted.width * scale / 2 &&
                        abs(position.y - center.y) <= fitted.height * scale / 2
                }
                detectTapGestures(
                    onTap = { position -> if (!hitsImage(position)) dismiss() },
                    onDoubleTap = { position ->
                        if (hitsImage(position)) {
                            scale = if (scale == 1f) 2.5f else 1f
                            offset = Offset.Zero
                        } else dismiss()
                    },
                )
            }
            .pointerInput(intrinsicSize) {
                if (intrinsicSize.isEmpty()) return@pointerInput
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val viewport = Size(size.width.toFloat(), size.height.toFloat())
                    val next = (scale * zoom).coerceIn(1f, 5f)
                    val pivot = centroid - Offset(viewport.width / 2, viewport.height / 2)
                    val proposed = pivot + (offset - pivot) * (next / scale) + pan
                    val fitted = intrinsicSize.fitIn(viewport)
                    val limitX = ((fitted.width * next - viewport.width) / 2).coerceAtLeast(0f)
                    val limitY = ((fitted.height * next - viewport.height) / 2).coerceAtLeast(0f)
                    offset = Offset(proposed.x.coerceIn(-limitX, limitX), proposed.y.coerceIn(-limitY, limitY))
                    scale = next
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = route.url,
            contentDescription = route.description.ifBlank { stringResource(Res.string.career_talk_image_preview) },
            contentScale = ContentScale.Fit,
            onSuccess = { result ->
                intrinsicSize = Size(result.result.image.width.toFloat(), result.result.image.height.toFloat())
            },
            onError = { failed = true },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
        )
        if (failed) CareerTalkLoadError(onRetry)
        else if (intrinsicSize.isEmpty()) LoadingContent()
    }
}

private fun Size.fitIn(viewport: Size): Size {
    if (isEmpty() || viewport.isEmpty()) return Size.Zero
    val fit = ContentScale.Fit.computeScaleFactor(this, viewport)
    return Size(width * fit.scaleX, height * fit.scaleY)
}
