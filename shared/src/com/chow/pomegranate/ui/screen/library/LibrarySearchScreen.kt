package com.chow.pomegranate.ui.screen.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.library
import com.chow.pomegranate.library_author
import com.chow.pomegranate.library_available_count
import com.chow.pomegranate.library_isbn
import com.chow.pomegranate.library_keyword
import com.chow.pomegranate.library_load_more
import com.chow.pomegranate.library_no_results
import com.chow.pomegranate.library_search_hint
import com.chow.pomegranate.library_search_intro
import com.chow.pomegranate.library_title
import com.chow.pomegranate.service.library.LibraryBook
import com.chow.pomegranate.service.library.LibraryCatalog
import com.chow.pomegranate.service.library.LibrarySearchField
import com.chow.pomegranate.ui.component.AnimatedLazyColumn
import com.chow.pomegranate.ui.component.AnimatedLazyRow
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.BackToTopButton
import com.chow.pomegranate.ui.component.ExpressiveActionCard
import com.chow.pomegranate.ui.component.ExpressiveIconBadge
import com.chow.pomegranate.ui.component.PomSearchBar
import com.chow.pomegranate.ui.component.PomSearchTopBar
import com.chow.pomegranate.ui.component.StudyDetailPlaceholder
import com.chow.pomegranate.ui.component.isStudyTwoPane
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.navigation.popDestination
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
internal data object LibraryRoute : NavKey

@Serializable
internal data class LibraryDetailRoute(val id: String, val title: String, val author: String?) : NavKey

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun EntryProviderScope<NavKey>.libraryEntries() {
    entry<LibraryRoute>(
        metadata = ListDetailSceneStrategy.listPane(
            sceneKey = "library",
            detailPlaceholder = { StudyDetailPlaceholder() },
        ),
    ) { LibrarySearchScreen() }
    entry<LibraryDetailRoute>(
        metadata = ListDetailSceneStrategy.detailPane(sceneKey = "library") +
            BottomSheetSceneStrategy.adaptiveDetail(),
    ) { LibraryDetailScreen(it) }
}

@Composable
private fun LibrarySearchScreen(viewModel: LibrarySearchViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val backStack = LocalBackStack.current
    val focusManager = LocalFocusManager.current
    val openLink = rememberLibraryLinkOpener()
    val listState = rememberLazyListState()
    val detail = backStack.lastOrNull() as? LibraryDetailRoute
    val selectedId = if (isStudyTwoPane()) detail?.id else null
    val showIntro = state.query == null && state.draft.isBlank()

    fun submit() {
        focusManager.clearFocus()
        listState.requestScrollToItem(0)
        viewModel.search()
    }

    LaunchedEffect(state.books.size, state.hasMore, state.loading, state.error) {
        if (state.books.isEmpty() || !state.hasMore || state.loading || state.error != null) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: return@snapshotFlow false
            lastVisible >= layout.totalItemsCount - 3
        }.collect { if (it) viewModel.loadMore() }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val shortWindow = maxHeight < 400.dp
        val filters: @Composable () -> Unit = {
            LibrarySearchFilters(state.field) { field ->
                if (state.field != field && state.query != null) listState.requestScrollToItem(0)
                viewModel.selectField(field)
            }
        }
        Scaffold(
            topBar = {
                PomSearchTopBar(
                    title = { Text(stringResource(Res.string.library)) },
                    navigationIcon = { BackIconButton(onClick = { backStack.popDestination() }) },
                    searchBar = {
                        PomSearchBar(
                            query = state.draft,
                            onQueryChange = viewModel::edit,
                            placeholder = stringResource(Res.string.library_search_hint),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            showSearchButton = true,
                            onSearch = { submit() },
                        )
                    },
                    footer = filters.takeUnless { shortWindow },
                )
            },
            floatingActionButton = { if (!showIntro) BackToTopButton(listState) },
        ) { padding ->
            if (showIntro) {
                Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    if (shortWindow) filters()
                    LibrarySearchIntro(Modifier.fillMaxWidth().weight(1f))
                }
                return@Scaffold
            }
            AnimatedLazyColumn(
                modifier = Modifier.fillMaxSize().consumeWindowInsets(padding),
                state = listState,
                contentPadding = padding + PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (shortWindow) item("filters") { filters() }
                items(state.books, key = LibraryBook::id) { book ->
                    LibraryBookCard(book, selectedId == book.id) {
                        if (detail?.id == book.id) return@LibraryBookCard
                        if (detail != null) backStack.popDestination()
                        backStack.add(LibraryDetailRoute(book.id, book.title, book.author))
                    }
                }
                val error = state.error
                when {
                    error != null -> item("error") {
                        LibraryLoadError(
                            error = error,
                            onRetry = viewModel::retry,
                            onOpenWebsite = state.query?.let { query ->
                                { openLink(LibraryCatalog.searchPageUrl(query.text, query.field)) }
                            },
                        )
                    }
                    state.loading -> item("loading") { LibraryLoading() }
                    state.query != null && state.books.isEmpty() -> item("empty") {
                        LibraryNotice(stringResource(Res.string.library_no_results))
                    }
                    state.books.isNotEmpty() && state.hasMore -> item("more") {
                        TextButton(onClick = viewModel::loadMore) {
                            Text(stringResource(Res.string.library_load_more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibrarySearchIntro(modifier: Modifier = Modifier) {
    Box(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 360.dp).padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Outlined.LocalLibrary,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(Res.string.library_search_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun LibrarySearchFilters(selected: LibrarySearchField, onSelect: (LibrarySearchField) -> Unit) {
    AnimatedLazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(LibrarySearchField.entries, key = { it.name }) { field ->
            val label = when (field) {
                LibrarySearchField.Keyword -> Res.string.library_keyword
                LibrarySearchField.Title -> Res.string.library_title
                LibrarySearchField.Author -> Res.string.library_author
                LibrarySearchField.Isbn -> Res.string.library_isbn
            }
            FilterChip(
                selected = selected == field,
                onClick = { onSelect(field) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
private fun LibraryBookCard(book: LibraryBook, selected: Boolean, onClick: () -> Unit) {
    ExpressiveActionCard(onClick = onClick, selected = selected) { pressed ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpressiveIconBadge(
                Icons.Outlined.LocalLibrary, book.id.hashCode().and(Int.MAX_VALUE), pressed, Modifier.size(40.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val metadata = listOfNotNull(book.author, book.publisher, book.year).joinToString(" · ")
                if (metadata.isNotEmpty()) {
                    Text(
                        metadata, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
                book.available?.let { count ->
                    Text(
                        stringResource(Res.string.library_available_count, count),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (count > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
