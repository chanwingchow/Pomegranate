package com.chow.pomegranate.repository

import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.*

class NumberedPagerTest {
    @Test
    fun appendRetryAndNewSearchUseTheRightServerPages() = runTest {
        val pager = NumberedPager<Int>(backgroundScope)
        val calls = mutableListOf<Int>()
        suspend fun load(index: Int) = withTimeout(5_000) {
            pager.load(index, index == 0, { page, _ -> page < 5 }) { page ->
                calls += page
                if (calls.size == 2) error("temporary failure")
                page
            }
        }
        assertEquals(0, load(0))
        assertFailsWith<IllegalStateException> { load(1) }
        for (i in 1..5) assertEquals(i, load(i))
        assertEquals(0, load(0))
        assertEquals(listOf(0, 1, 1, 2, 3, 4, 5, 0), calls)
        pager.reset()
    }
}
