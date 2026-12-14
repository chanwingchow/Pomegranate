package com.chow.pomegranate.ui.screen.main.timetable

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.use
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.SceneStrategyScope
import com.chow.pomegranate.i18n.AppLanguage
import com.chow.pomegranate.i18n.ProvideAppLanguage
import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.encodePng
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.screen.main.MainRoute
import com.chow.pomegranate.ui.screen.main.mainEntry
import com.chow.pomegranate.ui.theme.ThemeMode
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DayOfWeek
import kotlinx.serialization.json.Json

class TimetableImageTest {
    private val first = TimetableCourse("高等数学", "张老师", "1-16周(单)", "A101", DayOfWeek.MONDAY, setOf(1, 2))
    private val timetable = Timetable("", Semester(2026, Semester.Term.First), listOf(
        first,
        first.copy(name = "大学物理实验", weeksString = "2-16周(双)", classroom = "B201"),
        first.copy(name = "计算机网络", dayOfWeek = DayOfWeek.WEDNESDAY, sections = setOf(3, 4, 5, 6)),
        first.copy(name = "软件工程", dayOfWeek = DayOfWeek.SUNDAY, sections = setOf(12), weeksString = "17-18周"),
    ), null)

    private val route = TimetableImageRoute(
        timetable, Campus.Canton, emptyMap(), TimetableCardStyle.Colorful, emptySet(),
        week = 8, topInset = 64, bottomInset = 24,
    )

    @Test
    fun exportIsABottomSheetAboveTheMainDestination() {
        val provider = entryProvider<NavKey> { mainEntry {} }
        val main = provider(MainRoute)
        val image = provider(route)
        val scene = with(BottomSheetSceneStrategy<NavKey>()) {
            SceneStrategyScope<NavKey>().calculateScene(listOf(main, image))
        }
        assertIs<OverlayScene<NavKey>>(scene)
        assertEquals(listOf(main), scene.previousEntries)
        assertEquals(listOf(main), scene.overlaidEntries)
        assertEquals(listOf(image), scene.entries)
    }

    @Test
    fun restoresSemesterImageDestination() {
        assertEquals(route, Json.decodeFromString<TimetableImageRoute>(Json.encodeToString(route)))
    }

    @Test
    fun generatingImageKeepsChipAndActionButtonColors() {
        fun render(enabled: Boolean) = ImageComposeScene(400, 180) {
            MaterialTheme {
                Column {
                    ExportOptionChip("App theme", selected = true, enabled = enabled) {}
                    ExportOptionChip("Dark", selected = false, enabled = enabled) {}
                    ExportActions(enabled, {}, {}, {})
                }
            }
        }.use { scene ->
            scene.render().use { image -> checkNotNull(image.encodeToData()).use { it.bytes } }
        }
        assertContentEquals(render(true), render(false))
    }

    @Test
    fun sheetRendersInAllLanguagesAcrossWindowSizes() {
        val sizes = listOf(320 to 640, 720 to 360, 1280 to 820)
        for (language in AppLanguage.entries) for ((width, height) in sizes) {
            ImageComposeScene(width, height) {
                ProvideAppLanguage(language) {
                    CompositionLocalProvider(LocalSnackbarHostState provides SnackbarHostState()) {
                        MaterialTheme { TimetableImageSheet(route) }
                    }
                }
            }.use { scene ->
                scene.render().use { image ->
                    assertEquals(width, image.width)
                    assertEquals(height, image.height)
                }
            }
        }
    }

    @Test
    fun fullSemesterPngFitsEveryRatioIndependentlyOfPreviewWidth() {
        for (ratio in ImageRatio.entries) {
            val capture = mutableStateOf<CompletableDeferred<Unit>?>(null)
            lateinit var expected: Set<Int>
            var hiddenColor = 0
            lateinit var layer: GraphicsLayer
            val mode = when (ratio) {
                ImageRatio.Phone -> ThemeMode.Dark
                ImageRatio.Landscape -> ThemeMode.Light
                else -> ThemeMode.Auto
            }
            val width = if (ratio == ImageRatio.Landscape) 840 else 320
            ImageComposeScene(width, 640) {
                TimetableImageTheme(mode) {
                    val colors = TimetableCardStyle.Colorful.courseColors(timetable.courses, MaterialTheme.colorScheme)
                    // 周一单双周重叠，第 8 周的双周课在前。非本周课程采用页面的虚线样式。
                    hiddenColor = colors.getValue(first.name).toArgb()
                    expected = setOf(
                        colors.getValue("大学物理实验").toArgb(),
                        MaterialTheme.colorScheme.surfaceContainerLow.toArgb(),
                    )
                    Column {
                        layer = rememberGraphicsLayer()
                        TimetableImagePreview(layer, capture, ratio, route.topInset, route.bottomInset) {
                            SemesterGrid(route, route.style)
                        }
                    }
                }
            }.use { scene ->
                scene.render().close()
                val ready = CompletableDeferred<Unit>()
                capture.value = ready
                scene.render().close()
                assertTrue(ready.isCompleted)
                val bytes = runBlocking { layer.toImageBitmap().encodePng() }
                val png = ImageIO.read(bytes.inputStream())
                assertEquals(ratio.size?.width ?: width, png.width)
                assertEquals(ratio.size?.height ?: 640, png.height)
                for (x in listOf(0, png.width - 1)) for (y in listOf(0, png.height - 1)) {
                    assertEquals(255, png.getRGB(x, y) ushr 24, "Preview clipping leaked into $ratio")
                }
                assertEquals(255, png.getRGB(32, 0) ushr 24)
                val brightness = png.getRGB(32, 0) and 255
                if (mode != ThemeMode.Auto) assertEquals(mode == ThemeMode.Light, brightness > 128)
                // 最后一张卡应紧靠右下角，避免把原图等比缩放后留出大片空白。
                val found = mutableSetOf<Int>()
                val top = if (ratio == ImageRatio.Auto) route.topInset else 0
                val bottom = if (ratio == ImageRatio.Auto) route.bottomInset else 0
                val background = png.getRGB(0, 0)
                var lastX = 0
                var lastY = 0
                for (y in 0 until png.height step 8) for (x in 0 until png.width step 8) {
                    val pixel = png.getRGB(x, y)
                    if (y < top || y >= png.height - bottom) assertEquals(background, pixel)
                    if (pixel == hiddenColor) found += pixel
                    if (pixel in expected) {
                        found += pixel
                        lastX = maxOf(lastX, x)
                        lastY = maxOf(lastY, y)
                    }
                }
                assertEquals(expected, found, "Missing course cards in $ratio")
                assertTrue(lastX > png.width * .97 && lastY > (png.height - bottom) * .97, "Unused space in $ratio")
            }
        }
    }
}
