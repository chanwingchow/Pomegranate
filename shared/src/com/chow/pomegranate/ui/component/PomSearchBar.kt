package com.chow.pomegranate.ui.component

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.notice_search
import com.chow.pomegranate.search
import com.chow.pomegranate.search_clear
import com.chow.pomegranate.ui.theme.PomegranateExpressiveTheme
import org.jetbrains.compose.resources.stringResource

/**
 * 顶部导航里的搜索栏。
 *
 * @param query 当前关键词
 * @param onQueryChange 关键词变化
 * @param placeholder 占位文案
 * @param showSearchButton 是否在输入框右侧显示搜索按钮
 * @param onSearch 搜索提交回调
 * @param modifier 修饰符
 */
@Composable
fun PomSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    showSearchButton: Boolean = false,
    onSearch: (String) -> Unit = {},
) {
    PomTextField(
        query, onQueryChange, modifier.fillMaxWidth(),
        placeholder = placeholder ?: stringResource(Res.string.notice_search),
        leadingIcon = if (showSearchButton) null else { { Icon(Icons.Rounded.Search, null) } },
        trailingIcon = {
            Row {
                if (query.isNotEmpty()) IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, stringResource(Res.string.search_clear))
                }
                if (showSearchButton) IconButton(onClick = { onSearch(query) }, enabled = query.isNotBlank()) {
                    Icon(Icons.Rounded.Search, stringResource(Res.string.search))
                }
            }
        }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch(query) })
    )
}

@Preview
@Composable
private fun PomSearchBarPreview() {
    PomegranateExpressiveTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            PomSearchBar(
                query = "教学通知",
                onQueryChange = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
