package com.chow.pomegranate.ui.screen.career

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.twotone.OpenInBrowser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chow.pomegranate.Res
import com.chow.pomegranate.career_talk_brochure
import com.chow.pomegranate.career_talk_details
import com.chow.pomegranate.close
import com.chow.pomegranate.no_details_available
import com.chow.pomegranate.open_in_browser
import com.chow.pomegranate.open_link_failed
import com.chow.pomegranate.service.career.BrochureImageLink
import com.chow.pomegranate.service.career.CareerTalkVenue
import com.chow.pomegranate.service.career.CareerTalks
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.DocumentWebView
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.component.isStudyTwoPane
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.navigation.popDestination
import com.chow.pomegranate.ui.screen.campusmap.CampusMapRoute
import com.chow.pomegranate.ui.screen.campusmap.campusInLocation
import com.fleeksoft.ksoup.nodes.Element
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private const val VenueLink = "https://reader.pomegranate.invalid/career-venue"

@Composable
internal fun CareerTalkDetailScreen(
    route: CareerTalkDetailRoute,
    viewModel: CareerTalkDetailViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backStack = LocalBackStack.current
    val uriHandler = LocalUriHandler.current
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val openLinkFailed = stringResource(Res.string.open_link_failed)
    val twoPane = isStudyTwoPane()
    val openLink: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }
            .onFailure { scope.launch { snackbar.showSnackbar(openLinkFailed) } }
    }

    LaunchedEffect(route.id) { viewModel.load(route.id) }

    Scaffold(topBar = {
        PomTopAppBar(
            title = {
                Text(stringResource(Res.string.career_talk_details), maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            navigationIcon = {
                if (!twoPane) BackIconButton(onClick = { backStack.popDestination() })
            },
            actions = {
                IconButton(onClick = { openLink(CareerTalks.detailUrl(route.id)) }) {
                    Icon(Icons.TwoTone.OpenInBrowser, stringResource(Res.string.open_in_browser))
                }
                if (twoPane) IconButton(onClick = { backStack.popDestination() }) {
                    Icon(Icons.Rounded.Close, stringResource(Res.string.close))
                }
            },
        )
    }) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val modifier = Modifier.widthIn(max = 800.dp).fillMaxSize()
            when (val state = uiState) {
                CareerTalkDetailUiState.Loading -> LoadingContent(modifier, contentPadding = padding)
                CareerTalkDetailUiState.Error -> Column(
                    modifier.padding(padding).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(route.title, style = MaterialTheme.typography.titleLarge)
                    CareerTalkLoadError({ viewModel.load(route.id) }, Modifier.fillMaxWidth())
                }

                is CareerTalkDetailUiState.Success -> {
                    val detail = state.detail
                    val title = detail.title.ifBlank { route.title }
                    val subtitle = listOf(detail.company.takeUnless { it == title }.orEmpty(), detail.schedule.displayText())
                        .filter(String::isNotBlank).joinToString(" · ")
                    val brochureLabel = stringResource(Res.string.career_talk_brochure)
                    val emptyLabel = stringResource(Res.string.no_details_available)
                    val html = remember(detail, brochureLabel, emptyLabel) {
                        careerDocument(detail.venue, detail.brochure.html, brochureLabel, emptyLabel)
                    }
                    DocumentWebView(
                        html = html,
                        onOpenLink = { url ->
                            when {
                                url == VenueLink -> detail.venue.campusMapLocation?.let { location ->
                                    backStack.add(CampusMapRoute(location, campusInLocation(detail.venue.label)))
                                }

                                url.startsWith(BrochureImageLink) -> {
                                    val index = url.removePrefix(BrochureImageLink).toIntOrNull()
                                    val image = index?.let { detail.brochure.previewImages.getOrNull(it) }
                                    if (image != null) backStack.add(CareerTalkImageRoute(image.url, image.description))
                                }

                                else -> openLink(url)
                            }
                        },
                        modifier = modifier,
                        title = title,
                        subtitle = subtitle,
                        showBackToTop = true,
                        contentPadding = padding,
                        coveredByImagePreview = backStack.lastOrNull() is CareerTalkImageRoute,
                    )
                }
            }
        }
    }
}

private fun careerDocument(venue: CareerTalkVenue, brochure: String, brochureLabel: String, emptyLabel: String): String {
    return buildString {
        if (venue.label.isNotBlank()) {
            val paragraph = Element("p")
            if (venue.campusMapLocation.isNullOrBlank()) {
                paragraph.text(venue.label)
            } else {
                paragraph.appendElement("a").attr("href", VenueLink).text(venue.label)
            }
            append(paragraph.outerHtml())
        }
        append(Element("h2").text(brochureLabel).outerHtml())
        append(brochure.ifBlank { Element("p").text(emptyLabel).outerHtml() })
    }
}
