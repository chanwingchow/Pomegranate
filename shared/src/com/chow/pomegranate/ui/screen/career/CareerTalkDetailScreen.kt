package com.chow.pomegranate.ui.screen.career

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.twotone.OpenInBrowser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.chow.pomegranate.Res
import com.chow.pomegranate.career_talk_brochure
import com.chow.pomegranate.career_talk_brochure_image
import com.chow.pomegranate.career_talk_details
import com.chow.pomegranate.career_talk_image_preview
import com.chow.pomegranate.close
import com.chow.pomegranate.no_details_available
import com.chow.pomegranate.open_in_browser
import com.chow.pomegranate.open_link_failed
import com.chow.pomegranate.service.career.CareerTalkBrochureBlock
import com.chow.pomegranate.service.career.CareerTalks
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.component.isStudyTwoPane
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.navigation.popDestination
import com.chow.pomegranate.ui.screen.campusmap.CampusMapLocationText
import com.chow.pomegranate.ui.screen.campusmap.campusInLocation
import de.charlex.compose.htmltext.material3.HtmlText
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun CareerTalkDetailScreen(
    route: CareerTalkDetailRoute,
    viewModel: CareerTalkDetailViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val backStack = LocalBackStack.current
    val uriHandler = LocalUriHandler.current
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val openLinkFailed = stringResource(Res.string.open_link_failed)
    val label = stringResource(Res.string.career_talk_details)
    val openLink: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }
            .onFailure { scope.launch { snackbar.showSnackbar(openLinkFailed) } }
    }
    val openWebsiteAction: @Composable () -> Unit = {
        IconButton(onClick = { openLink(CareerTalks.detailUrl(route.id)) }) {
            Icon(Icons.TwoTone.OpenInBrowser, stringResource(Res.string.open_in_browser))
        }
    }
    val content: @Composable (Modifier, PaddingValues) -> Unit = { modifier, padding ->
        CareerTalkDetailContent(
            title = route.title,
            state = state,
            listState = listState,
            onOpenLink = openLink,
            onPreviewImage = { image -> backStack.add(CareerTalkImageRoute(image.url, image.description)) },
            onRetry = { viewModel.load(route.id) },
            modifier = modifier,
            contentPadding = padding,
        )
    }

    LaunchedEffect(route.id) { viewModel.load(route.id) }

    if (isStudyTwoPane()) {
        Scaffold(topBar = {
            PomTopAppBar(
                title = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    openWebsiteAction()
                    IconButton(onClick = { backStack.popDestination() }) {
                        Icon(Icons.Rounded.Close, stringResource(Res.string.close))
                    }
                },
            )
        }) { padding ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                content(Modifier.widthIn(max = 800.dp).fillMaxSize(), padding + PaddingValues(20.dp))
            }
        }
    } else {
        val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        val maxHeight = height * if (height < 400.dp) .9f else .75f
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                openWebsiteAction()
            }
            content(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                PaddingValues(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun CareerTalkDetailContent(
    title: String,
    state: CareerTalkDetailUiState,
    listState: LazyListState,
    onOpenLink: (String) -> Unit,
    onPreviewImage: (CareerTalkBrochureBlock.Image) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
) {
    val detail = (state as? CareerTalkDetailUiState.Success)?.detail
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            val heading = detail?.title?.ifBlank { title } ?: title
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(heading, style = MaterialTheme.typography.titleLarge)
                if (detail != null) {
                    CareerTalkMetadata(
                        detail.company.takeUnless { it == heading }.orEmpty(),
                        detail.schedule.displayText(),
                    )
                    val venue = detail.venue
                    if (venue.label.isNotBlank()) CampusMapLocationText(
                        text = venue.label,
                        location = venue.campusMapLocation.orEmpty(),
                        campus = campusInLocation(venue.label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        when (state) {
            CareerTalkDetailUiState.Loading -> item {
                LoadingContent(Modifier.fillMaxWidth().height(140.dp))
            }

            CareerTalkDetailUiState.Error -> item {
                CareerTalkLoadError(onRetry, Modifier.fillMaxWidth().heightIn(min = 100.dp))
            }

            is CareerTalkDetailUiState.Success -> {
                item {
                    Text(stringResource(Res.string.career_talk_brochure), style = MaterialTheme.typography.titleMedium)
                }
                if (state.detail.brochure.isEmpty()) item {
                    Text(stringResource(Res.string.no_details_available))
                }
                items(state.detail.brochure) { block ->
                    when (block) {
                        is CareerTalkBrochureBlock.Html -> SelectionContainer {
                            HtmlText(text = block.text, onUriClick = onOpenLink, style = MaterialTheme.typography.bodyLarge)
                        }

                        is CareerTalkBrochureBlock.Image -> CareerTalkBrochureImage(block) { onPreviewImage(block) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CareerTalkBrochureImage(image: CareerTalkBrochureBlock.Image, onPreview: () -> Unit) {
    val preview = stringResource(Res.string.career_talk_image_preview)
    var failed by remember(image.url) { mutableStateOf(false) }
    if (failed) {
        TextButton(onClick = onPreview) { Text(preview) }
    } else {
        AsyncImage(
            model = image.url,
            contentDescription = image.description.ifBlank { stringResource(Res.string.career_talk_brochure_image) },
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(onClickLabel = preview, onClick = onPreview),
            onError = { failed = true },
        )
    }
}
