package com.chow.pomegranate.ui.screen.career

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
import kotlinx.coroutines.awaitCancellation

@Composable
internal actual fun CareerTalkImageSystemBars() {
    val window = LocalActivity.current?.window ?: return
    val uiMode = LocalConfiguration.current.uiMode
    LaunchedEffect(window, uiMode) {
        // Wait for the activity's restored theme to set the initial window appearance.
        withFrameNanos { }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val lightStatus = controller.isAppearanceLightStatusBars
        val lightNavigation = controller.isAppearanceLightNavigationBars
        val navigationContrast = window.isNavigationBarContrastEnforced
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        window.isNavigationBarContrastEnforced = false
        try {
            awaitCancellation()
        } finally {
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNavigation
            window.isNavigationBarContrastEnforced = navigationContrast
        }
    }
}
