package com.chow.pomegranate.ui.component

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AdaptiveSpacingTest {
    @Test
    fun sheetContentKeepsGrowingAcrossTheOldBreakpoint() {
        assertEquals(16.dp, 280.dp.sheetInset())
        assertEquals(20.dp, 360.dp.sheetInset())
        assertEquals(24.dp, 600.dp.sheetInset())
        fun content(width: Int) = width.dp - width.dp.sheetInset() * 2
        for (width in 300..440) assertTrue(content(width + 1) > content(width))
    }

    @Test
    fun timetableInsetsAndToolbarReserveChangeTogether() {
        for (width in 560..840) {
            val side = width.dp.timetableSpacing(4.dp, 16.dp)
            val bottom = width.dp.timetableSpacing(80.dp, 16.dp)
            assertTrue(side in 4.dp..16.dp)
            assertTrue(bottom in 16.dp..80.dp)
            assertTrue((width + 1).dp.timetableSpacing(80.dp, 16.dp) <= bottom)
        }
        assertEquals(10.dp, 700.dp.timetableSpacing(4.dp, 16.dp))
        assertEquals(48.dp, 700.dp.timetableSpacing(80.dp, 16.dp))
    }
}
