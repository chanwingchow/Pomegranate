package com.chow.pomegranate.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope

/** 保留下方场景，由目标页自行显示弹窗或全屏覆盖内容。 */
internal class AlertDialogSceneStrategy<T : Any> : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val entry = entries.lastOrNull() ?: return null
        if (entries.size < 2 || entry.metadata[AlertDialogMetadata] != true) return null
        return ContentOverlayScene(entry, entries.dropLast(1))
    }

    companion object {
        private const val AlertDialogMetadata = "pomegranate.alertDialog"

        fun alertDialog(): Map<String, Any> = contentOverlay()

        fun contentOverlay(): Map<String, Any> = mapOf(AlertDialogMetadata to true)
    }
}

private data class ContentOverlayScene<T : Any>(
    private val entry: NavEntry<T>,
    override val previousEntries: List<NavEntry<T>>,
) : OverlayScene<T> {
    override val key: Any = entry.contentKey
    override val entries: List<NavEntry<T>> = listOf(entry)
    override val overlaidEntries: List<NavEntry<T>> = previousEntries
    override val content: @Composable () -> Unit = { entry.Content() }
}
