package com.chow.pomegranate.ui.component

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridItemScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// 保持原最小列宽。在增列之前逐步留出下一列的位置，避免跨过临界点时卡片宽度减半。
internal fun cardWidths(available: Int, gap: Int, minimum: Int, limit: Int = Int.MAX_VALUE): IntArray {
    val count = ((available + gap) / (minimum + gap)).coerceIn(1, limit)
    val width = (available - gap * (count - 1)) / count
    if (count == limit || width <= minimum) return IntArray(count) { width }
    val remaining = (count + 1) * minimum + count * gap - available
    val cell = minOf(width, minimum + remaining / (2 * count))
    return IntArray(count) { cell }
}

private data class CardColumns(val minimum: Dp) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int) =
        cardWidths(availableSize, spacing, minimum.roundToPx().coerceAtLeast(1)).asList()
}

private data class StaggeredCardColumns(val minimum: Dp, val limit: Int) : StaggeredGridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int) =
        cardWidths(availableSize, spacing, minimum.roundToPx().coerceAtLeast(1), limit)
}

@Composable
internal fun AnimatedCardGrid(
    minWidth: Dp,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues.Zero,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    gap: Dp = 12.dp,
    content: AnimatedGridScope.() -> Unit,
) {
    LazyVerticalGrid(
        columns = CardColumns(minWidth),
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        verticalArrangement = verticalArrangement,
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
    ) {
        AnimatedGridScope(this).content()
    }
}

@Composable
internal fun AnimatedStaggeredCardGrid(
    minWidth: Dp,
    modifier: Modifier = Modifier,
    state: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    contentPadding: PaddingValues = PaddingValues.Zero,
    verticalItemSpacing: Dp = 12.dp,
    gap: Dp = 12.dp,
    maxColumns: Int = Int.MAX_VALUE,
    content: AnimatedStaggeredScope.() -> Unit,
) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredCardColumns(minWidth, maxColumns),
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        verticalItemSpacing = verticalItemSpacing,
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
    ) {
        AnimatedStaggeredScope(this).content()
    }
}

internal class AnimatedGridScope(private val grid: LazyGridScope) {
    fun item(
        key: Any? = null,
        span: (LazyGridItemSpanScope.() -> GridItemSpan)? = null,
        content: @Composable () -> Unit,
    ) {
        grid.item(key = key, span = span) { MovingCard(content) }
    }

    fun <T> items(
        items: List<T>,
        key: ((T) -> Any)? = null,
        content: @Composable (T) -> Unit,
    ) {
        grid.items(items, key = key) { item -> MovingCard { content(item) } }
    }

    fun <T> itemsIndexed(
        items: List<T>,
        key: ((Int, T) -> Any)? = null,
        span: (LazyGridItemSpanScope.(Int, T) -> GridItemSpan)? = null,
        content: @Composable (Int, T) -> Unit,
    ) {
        grid.itemsIndexed(items, key = key, span = span) { index, item ->
            MovingCard { content(index, item) }
        }
    }

    fun items(count: Int, key: (Int) -> Any, content: @Composable (Int) -> Unit) {
        grid.items(count, key = key) { index -> MovingCard { content(index) } }
    }
}

@Composable
private fun LazyGridItemScope.MovingCard(content: @Composable () -> Unit) {
    Column(Modifier.animateItem(placementSpec = tween(150))) { content() }
}

internal class AnimatedStaggeredScope(private val grid: LazyStaggeredGridScope) {
    fun item(
        key: Any? = null,
        span: StaggeredGridItemSpan? = null,
        content: @Composable () -> Unit,
    ) {
        grid.item(key = key, span = span) { MovingCard(content) }
    }

    fun <T> items(
        items: List<T>,
        key: ((T) -> Any)? = null,
        content: @Composable (T) -> Unit,
    ) {
        grid.items(items, key = key) { item -> MovingCard { content(item) } }
    }

    fun <T> itemsIndexed(
        items: List<T>,
        key: ((Int, T) -> Any)? = null,
        span: ((Int, T) -> StaggeredGridItemSpan)? = null,
        content: @Composable (Int, T) -> Unit,
    ) {
        grid.itemsIndexed(items, key = key, span = span) { index, item ->
            MovingCard { content(index, item) }
        }
    }
}

@Composable
private fun LazyStaggeredGridItemScope.MovingCard(content: @Composable () -> Unit) {
    Column(Modifier.animateItem(placementSpec = tween(150))) { content() }
}
