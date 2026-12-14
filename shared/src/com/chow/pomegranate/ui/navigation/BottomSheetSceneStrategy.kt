package com.chow.pomegranate.ui.navigation

import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope

/** 将标记的导航目的地呈现为 Material3 底部弹层，保留下面的列表场景。 */
class BottomSheetSceneStrategy<T : Any>(private val listDetail: SceneStrategy<T>? = null) :
    SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val entry = entries.lastOrNull() ?: return null
        val presentation = entry.metadata[BottomSheetMetadata] as? Presentation ?: return null
        if (presentation == Presentation.ListDetail) {
            listDetail?.let { strategy ->
                with(strategy) { calculateScene(entries) }?.let { return it }
            }
        }
        return BottomSheetScene(entry, entries.dropLast(1), onBack)
    }

    private enum class Presentation { Sheet, ListDetail }

    companion object {
        private const val BottomSheetMetadata = "pomegranate.bottomSheet"

        internal const val SheetWidthMetadata = "pomegranate.sheetMaxWidth"

        fun bottomSheet(maxWidth: Dp? = null): Map<String, Any> = buildMap {
            put(BottomSheetMetadata, Presentation.Sheet)
            if (maxWidth != null) put(SheetWidthMetadata, maxWidth)
        }

        fun adaptiveDetail(): Map<String, Any> =
            mapOf(BottomSheetMetadata to Presentation.ListDetail)
    }
}

/** 弹层本身是覆盖场景，不再嵌套普通 Dialog。 */
@OptIn(ExperimentalMaterial3Api::class)
private data class BottomSheetScene<T : Any>(
    private val entry: NavEntry<T>,
    override val previousEntries: List<NavEntry<T>>,
    private val onBack: () -> Unit,
) : OverlayScene<T> {
    override val key: Any = entry.contentKey
    override val entries: List<NavEntry<T>> = listOf(entry)
    override val overlaidEntries: List<NavEntry<T>> = previousEntries
    override val content: @Composable () -> Unit = {
        val lifecycleOwner = rememberLifecycleOwner()
        ModalBottomSheet(
            onDismissRequest = onBack,
            sheetMaxWidth = entry.metadata[BottomSheetSceneStrategy.SheetWidthMetadata] as? Dp
                ?: BottomSheetDefaults.SheetMaxWidth,
            sheetState = rememberBottomSheetState(
                SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
            ),
        ) {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                entry.Content()
            }
        }
    }
}
