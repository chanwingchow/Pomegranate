package com.chow.pomegranate.ui.component

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp

/** 在两种布局之间连续调整尺寸，拖动窗口时无需逐帧启动新的动画。 */
internal fun Dp.scaleBetween(start: Dp, end: Dp, compact: Dp, expanded: Dp): Dp {
    val fraction = ((this - start) / (end - start)).coerceIn(0f, 1f)
    return lerp(compact, expanded, fraction)
}

internal fun Dp.sheetInset() = scaleBetween(320.dp, 400.dp, 16.dp, 24.dp)

internal fun Dp.timetableSpacing(compact: Dp, expanded: Dp) =
    scaleBetween(600.dp, 800.dp, compact, expanded)
