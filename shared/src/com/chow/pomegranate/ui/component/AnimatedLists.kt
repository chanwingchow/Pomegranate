package com.chow.pomegranate.ui.component

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

@Composable
internal fun AnimatedLazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues.Zero,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        modifier, state, contentPadding,
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
    ) {
        AnimatedListScope(this, horizontal = false).content()
    }
}

@Composable
internal fun AnimatedLazyRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues.Zero,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: LazyListScope.() -> Unit,
) {
    LazyRow(
        modifier, state, contentPadding,
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = verticalAlignment,
    ) {
        AnimatedListScope(this, horizontal = true).content()
    }
}

// 保留 LazyList 的键、复用类型和吸顶标题。一个 item 内的多个控件应一起移动。
private class AnimatedListScope(
    private val list: LazyListScope,
    private val horizontal: Boolean,
) : LazyListScope by list {
    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) {
        list.item(key, contentType) { MovingItem(this@AnimatedListScope.horizontal, content) }
    }

    override fun items(
        count: Int,
        key: ((Int) -> Any)?,
        contentType: (Int) -> Any?,
        itemContent: @Composable LazyItemScope.(Int) -> Unit,
    ) {
        list.items(count, key, contentType) { index ->
            MovingItem(this@AnimatedListScope.horizontal) { itemContent(index) }
        }
    }
}

@Composable
private fun LazyItemScope.MovingItem(horizontal: Boolean, content: @Composable LazyItemScope.() -> Unit) {
    val motion = Modifier.animateItem(
        fadeInSpec = tween(120), placementSpec = tween(150), fadeOutSpec = tween(90),
    )
    if (horizontal) Row(motion) { this@MovingItem.content() }
    else Column(motion) { this@MovingItem.content() }
}

// 部分教务记录没有服务端 ID，甚至有完全重复的行。只在同一标识内计数，筛选其他行时键不变。
internal fun <T> List<T>.occurrenceKeys(identity: (T) -> String): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return map { item ->
        val id = identity(item)
        val occurrence = occurrences[id] ?: 0
        occurrences[id] = occurrence + 1
        "$occurrence:$id"
    }
}
