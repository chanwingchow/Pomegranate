package com.chow.pomegranate.ui.component

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnimatedCollectionsTest {
    @Test
    fun gridKeepsColumnWidthsContinuousAndWithinTheViewport() {
        for (minimum in listOf(148, 160, 300, 320, 332, 340, 510, 680)) {
            for (limit in listOf(1, 2, 3, Int.MAX_VALUE)) {
                var last = 0
                for (available in 0..1600) {
                    val cells = cardWidths(available, gap = 12, minimum, limit)
                    assertTrue(cells.size in 1..limit)
                    assertTrue(cells.sum() + (cells.size - 1) * 12 <= available)
                    assertTrue(cells.all { it >= minOf(available, minimum) })
                    assertTrue(abs(cells.first() - last) <= 1)
                    last = cells.first()
                }
            }
        }
    }

    @Test
    fun duplicateRowsStayDistinctWhenOtherRowsAreFilteredOut() {
        val rows = listOf("A", "B", "A", "C")
        val keys = rows.occurrenceKeys { it }
        assertEquals(rows.size, keys.distinct().size)
        assertEquals(listOf(keys[0], keys[2]), rows.filter { it == "A" }.occurrenceKeys { it })
    }
}
