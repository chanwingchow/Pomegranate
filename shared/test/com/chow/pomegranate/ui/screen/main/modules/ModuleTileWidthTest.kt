package com.chow.pomegranate.ui.screen.main.modules

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ModuleTileWidthTest {
    @Test
    fun addingColumnsNeverShrinksExistingTiles() {
        for (scale in listOf(1f, 1.3f, 2f)) {
            for (width in 300..1200) {
                val current = moduleTileWidth(width.dp, scale)
                val next = moduleTileWidth((width + 1).dp, scale)
                assertTrue(next >= current && next - current < 1.dp)
                assertTrue(current >= 76.dp * scale)
            }
        }
    }

    @Test
    fun regularPhonesFitFourTilesAndDesktopStopsStretching() {
        assertTrue(moduleTileWidth(360.dp, 1f) * 4 + 6.dp * 3 + 12.dp * 2 <= 360.dp)
        assertEquals(96.dp, moduleTileWidth(1440.dp, 1f))
    }
}
