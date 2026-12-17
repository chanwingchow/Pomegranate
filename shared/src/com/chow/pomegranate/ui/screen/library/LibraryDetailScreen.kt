package com.chow.pomegranate.ui.screen.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.twotone.OpenInBrowser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chow.pomegranate.Res
import com.chow.pomegranate.campus_canton
import com.chow.pomegranate.campus_foshan
import com.chow.pomegranate.clipboard_copy_failed
import com.chow.pomegranate.close
import com.chow.pomegranate.library_available
import com.chow.pomegranate.library_borrowed
import com.chow.pomegranate.library_call_number_copied
import com.chow.pomegranate.library_classification
import com.chow.pomegranate.library_copy_call_number
import com.chow.pomegranate.library_description
import com.chow.pomegranate.library_detail
import com.chow.pomegranate.library_due_date
import com.chow.pomegranate.library_edition
import com.chow.pomegranate.library_holdings
import com.chow.pomegranate.library_isbn
import com.chow.pomegranate.library_no_holdings
import com.chow.pomegranate.library_other_locations
import com.chow.pomegranate.library_publication
import com.chow.pomegranate.library_status_unknown
import com.chow.pomegranate.library_summary
import com.chow.pomegranate.open_in_browser
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.service.library.LibraryBookDetails
import com.chow.pomegranate.service.library.LibraryCatalog
import com.chow.pomegranate.service.library.LibraryHolding
import com.chow.pomegranate.tool.clipboard.writePlainText
import com.chow.pomegranate.ui.component.AnimatedLazyColumn
import com.chow.pomegranate.ui.component.AppSnackbarHost
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.component.isStudyTwoPane
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.navigation.popDestination
import com.chow.pomegranate.ui.screen.campusmap.CampusMapLocationText
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun LibraryDetailScreen(route: LibraryDetailRoute, viewModel: LibraryDetailViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val backStack = LocalBackStack.current
    val openLink = rememberLibraryLinkOpener()
    val clipboard = LocalClipboard.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copied = stringResource(Res.string.library_call_number_copied)
    val copyFailed = stringResource(Res.string.clipboard_copy_failed)
    val label = stringResource(Res.string.library_detail)
    val openWebsite: @Composable () -> Unit = {
        IconButton(onClick = { openLink(LibraryCatalog.detailPageUrl(route.id)) }) {
            Icon(Icons.TwoTone.OpenInBrowser, stringResource(Res.string.open_in_browser))
        }
    }
    val content: @Composable (Modifier, PaddingValues) -> Unit = { modifier, padding ->
        LibraryDetailContent(
            route = route,
            state = state,
            listState = listState,
            onRetryDetails = viewModel::retryDetails,
            onRetryHoldings = viewModel::retryHoldings,
            onCopyCallNumber = { number ->
                scope.launch {
                    val message = if (runCatching { clipboard.writePlainText(number) }.isSuccess) copied else copyFailed
                    snackbar.showSnackbar(message)
                }
            },
            modifier = modifier,
            contentPadding = padding,
        )
    }
    LaunchedEffect(route.id) { viewModel.load(route.id) }

    if (isStudyTwoPane()) {
        Scaffold(
            snackbarHost = { AppSnackbarHost(snackbar) },
            topBar = {
                PomTopAppBar(
                    title = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    actions = {
                        openWebsite()
                        IconButton(onClick = { backStack.popDestination() }) {
                            Icon(Icons.Rounded.Close, stringResource(Res.string.close))
                        }
                    },
                )
            },
        ) { padding ->
            content(Modifier.fillMaxSize(), padding + PaddingValues(16.dp))
        }
    } else {
        val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        val maxHeight = height * if (height < 400.dp) .9f else .75f
        Box(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    openWebsite()
                }
                content(
                    Modifier.fillMaxWidth().weight(1f, fill = false),
                    PaddingValues(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 24.dp),
                )
            }
            AppSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun LibraryDetailContent(
    route: LibraryDetailRoute,
    state: LibraryDetailState,
    listState: LazyListState,
    onRetryDetails: () -> Unit,
    onRetryHoldings: () -> Unit,
    onCopyCallNumber: (String) -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
) {
    val details = state.details?.getOrNull()
    val metadataError = state.details?.exceptionOrNull()
    val holdings = state.holdings?.getOrNull()
    val holdingsError = state.holdings?.exceptionOrNull()
    AnimatedLazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("title") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(details?.title ?: route.title, style = MaterialTheme.typography.headlineSmall)
                (details?.author ?: route.author)?.let { author ->
                    Text(author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        when {
            details != null -> item("metadata") { LibraryMetadata(details) }
            metadataError != null -> item("metadata-error") { LibraryLoadError(metadataError, onRetryDetails) }
        }
        item("holdings") {
            Text(stringResource(Res.string.library_holdings), style = MaterialTheme.typography.titleMedium)
        }
        when {
            holdingsError != null -> item("holdings-error") { LibraryLoadError(holdingsError, onRetryHoldings) }
            holdings == null -> item("holdings-loading") { LibraryLoading() }
            holdings.isEmpty() -> item("holdings-empty") {
                LibraryNotice(stringResource(Res.string.library_no_holdings))
            }
            else -> holdings.groupBy(LibraryHolding::campus).entries.sortedBy { it.key?.ordinal ?: Int.MAX_VALUE }
                .forEach { (campus, copies) ->
                    item("campus-$campus") { LibraryCampusHeading(campus) }
                    items(copies) { copy -> LibraryHoldingCard(copy, onCopyCallNumber) }
                }
        }
    }
}

@Composable
private fun LibraryMetadata(details: LibraryBookDetails) {
    val properties = listOf(
        Res.string.library_publication to details.publication,
        Res.string.library_isbn to details.isbn,
        Res.string.library_edition to details.edition,
        Res.string.library_description to details.description,
        Res.string.library_classification to details.classification,
        Res.string.library_summary to details.summary,
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((label, value) in properties) {
            if (value == null) continue
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(label), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(value, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun LibraryCampusHeading(campus: Campus?) {
    val label = when (campus) {
        Campus.Canton -> Res.string.campus_canton
        Campus.Foshan -> Res.string.campus_foshan
        null -> Res.string.library_other_locations
    }
    if (campus == null) {
        Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
    } else {
        CampusMapLocationText(
            text = stringResource(label),
            location = "图书馆",
            campus = campus,
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

@Composable
private fun LibraryHoldingCard(holding: LibraryHolding, onCopyCallNumber: (String) -> Unit) {
    val available = holding.status == "可借"
    val borrowed = holding.status?.let { it == "借出" || it.startsWith("借出 ") } == true
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                holding.callNumber?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                val location = listOfNotNull(holding.location, holding.shelfMark).joinToString(" · ")
                if (location.isNotEmpty()) {
                    Text(location, style = MaterialTheme.typography.bodyMedium)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val status = when {
                        available -> stringResource(Res.string.library_available)
                        borrowed -> stringResource(Res.string.library_borrowed)
                        else -> holding.status ?: stringResource(Res.string.library_status_unknown)
                    }
                    Text(
                        status, style = MaterialTheme.typography.labelMedium,
                        color = if (available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (borrowed) holding.dueDate?.let { date ->
                        Text(
                            stringResource(Res.string.library_due_date, date),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            holding.callNumber?.let { number ->
                IconButton(onClick = { onCopyCallNumber(number) }) {
                    Icon(Icons.Rounded.ContentCopy, stringResource(Res.string.library_copy_call_number))
                }
            }
        }
    }
}
