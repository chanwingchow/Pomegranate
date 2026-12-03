package com.chow.pomegranate.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.ui.theme.PomegranateExpressiveTheme
import org.jetbrains.compose.resources.stringResource
import com.chow.pomegranate.Res
import com.chow.pomegranate.app_name

internal val ToolbarContentSpacing = 16.dp
internal val ToolbarShadowElevation = 1.dp

/**
 * 顶部导航。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PomTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    shadowElevation: Dp = ToolbarShadowElevation,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.surface,
    ),
    contentPadding: PaddingValues = TopAppBarDefaults.ContentPadding,
    footer: @Composable ColumnScope.() -> Unit = {},
) {
    PomToolbarSurface(
        modifier = modifier,
        containerColor = colors.containerColor,
        shadowElevation = shadowElevation,
    ) {
        Column {
            TopAppBar(
                title = title,
                navigationIcon = navigationIcon,
                actions = actions,
                colors = colors.copy(containerColor = Color.Transparent),
                contentPadding = contentPadding,
            )
            footer()
        }
    }
}

@Composable
internal fun PomToolbarSurface(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    shadowElevation: Dp = ToolbarShadowElevation,
    content: @Composable () -> Unit,
) {
    Surface(modifier.fillMaxWidth(), color = containerColor, shadowElevation = shadowElevation, content = content)
}

@Preview
@Composable
private fun PomTopAppBarPreview() {
    PomegranateExpressiveTheme {
        PomTopAppBar(
            title = {
                Text(
                    stringResource(Res.string.app_name)
                )
            },
        )
    }
}
