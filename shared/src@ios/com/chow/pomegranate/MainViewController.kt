package com.chow.pomegranate

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.ComposeUIViewController
import com.chow.pomegranate.ui.screen.main.LocalSideNavigation
import com.chow.pomegranate.ui.screen.main.SideNavigation

/** One bridge per window. The Compose back stack remains the source of truth. */
class MainTabs(private val onChange: (Int, List<String>) -> Unit) {
    private var vertical by mutableStateOf(false)
    private val navigation = SideNavigation(onChange)

    fun setVerticalBar(enabled: Boolean) {
        vertical = enabled
    }

    fun select(index: Int) {
        if (vertical) navigation.onSelect?.invoke(index)
    }

    fun controller() = ComposeUIViewController {
        CompositionLocalProvider(LocalSideNavigation provides navigation.takeIf { vertical }) {
            App()
        }
    }
}
