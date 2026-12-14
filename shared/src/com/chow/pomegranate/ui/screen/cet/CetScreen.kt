package com.chow.pomegranate.ui.screen.cet

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.afternoon
import com.chow.pomegranate.cet
import com.chow.pomegranate.cet4_speaking
import com.chow.pomegranate.cet4_written
import com.chow.pomegranate.cet6_speaking
import com.chow.pomegranate.cet6_written
import com.chow.pomegranate.cet_exam_time
import com.chow.pomegranate.exam_reminders
import com.chow.pomegranate.exam_schedule
import com.chow.pomegranate.exam_time
import com.chow.pomegranate.morning
import com.chow.pomegranate.original_notice
import com.chow.pomegranate.refresh
import com.chow.pomegranate.reload_original_notice
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.cet.model.CetExamItem
import com.chow.pomegranate.share_pdf
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.conamobile.pdfkmp.viewer.PdfSource
import com.conamobile.pdfkmp.viewer.PdfViewer
import com.conamobile.pdfkmp.viewer.rememberPdfShareAction
import kotlinx.coroutines.launch
import kotlinx.datetime.format.AmPmMarker
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object CetRoute : NavKey

@Serializable
internal data class CetNoteRoute(val note: String) : NavKey

fun EntryProviderScope<NavKey>.cetEntry() {
    entry<CetRoute> { CetScreen() }
    entry<CetNoteRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) { route ->
        CetNoteSheet(
            route.note
        )
    }
}

@Composable
private fun CetScreen(viewModel: CetViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsState()
    AcademicRefreshFeedback(viewModel.refreshFailures)
    val refreshing by viewModel.isRefreshing.collectAsState()
    val backStack = LocalBackStack.current
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val sharePdf = rememberPdfShareAction()
    // PDF 内部有同向横向滚动，将剩余位移和速度交给 Pager 的 scrollable 处理，避免中断吸附。
    val pageScrollConnection = remember { object : NestedScrollConnection {} }
    LaunchedEffect(pager.currentPage, (state as? CetUiState.Success)?.pdfUiState) {
        if (pager.currentPage == 1 && (state as? CetUiState.Success)?.pdfUiState == CetUiState.CetPdfUiState.Idle) viewModel.getCetExamPdf()
    }
    Scaffold(topBar = {
        PomTopAppBar(
            title = { Text(stringResource(Res.string.cet)) },
            navigationIcon = { BackIconButton(onClick = { backStack.removeLastOrNull() }) },
            actions = {
                (state as? CetUiState.Success)?.exam?.note?.takeIf { it.isNotBlank() }
                    ?.let { note ->
                        IconButton(onClick = { backStack.add(CetNoteRoute(note)) }) {
                            Icon(
                                Icons.Outlined.Info,
                                stringResource(Res.string.exam_reminders)
                            )
                        }
                    }
                IconButton(onClick = viewModel::getCetExam) {
                    Icon(
                        Icons.Rounded.Refresh,
                        stringResource(Res.string.refresh)
                    )
                }
            },
            footer = {
                StudyTabs(
                    listOf(
                        stringResource(Res.string.exam_schedule),
                        stringResource(Res.string.original_notice)
                    ), pager.currentPage
                ) { index -> scope.launch { pager.animateScrollToPage(index) } }
                if (pager.currentPage == 0) {
                    val current = state as? CetUiState.Success
                    CachedAcademicTimestamp(current?.cachedAtMillis, updating = current?.updating == true, manualRefresh = refreshing)
                }
            },
        )
    }, floatingActionButton = {
        if (pager.currentPage == 0) BackToTopButton(gridState)
        else (state as? CetUiState.Success)?.let { current ->
            (current.pdfUiState as? CetUiState.CetPdfUiState.Success)?.let { pdf ->
                val fileName = current.exam.name.replace(
                    stringResource(Res.string.exam_time),
                    stringResource(Res.string.cet_exam_time)
                ) + ".pdf"
                SmallFloatingActionButton(onClick = { sharePdf(pdf.pdfBytes, fileName) }) {
                    Icon(Icons.Rounded.Share, stringResource(Res.string.share_pdf))
                }
            }
        }
    }) { padding ->
        PomPullToRefreshBox(
            refreshing && state is CetUiState.Success,
            viewModel::getCetExam,
            contentPadding = padding,
            enabled = state is CetUiState.Success
        ) {
            when (val current = state) {
                CetUiState.Loading -> LoadingContent(contentPadding = padding)
                is CetUiState.Error -> Column(
                    Modifier.fillMaxSize().padding(padding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ErrorContent(
                        current.throwable,
                        Modifier.weight(1f)
                    ); TextButton(onClick = viewModel::getCetExam) { Text(stringResource(Res.string.retry)) }
                }

                is CetUiState.Success -> HorizontalPager(
                    pager,
                    Modifier.fillMaxSize().padding(padding.withoutBottom()),
                    verticalAlignment = Alignment.Top,
                    pageNestedScrollConnection = pageScrollConnection
                ) { page ->
                    if (page == 0) Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        val items = listOf(
                            stringResource(Res.string.cet4_written) to current.exam.cet4Written,
                            stringResource(Res.string.cet6_written) to current.exam.cet6Written,
                            stringResource(Res.string.cet4_speaking) to current.exam.cet4Speaking,
                            stringResource(Res.string.cet6_speaking) to current.exam.cet6Speaking
                        )
                        LazyVerticalGrid(
                            GridCells.Adaptive(
                                300.dp * LocalDensity.current.fontScale.coerceAtLeast(
                                    1f
                                )
                            ),
                            Modifier.widthIn(max = 1100.dp).fillMaxSize(),
                            state = gridState,
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = ToolbarContentSpacing,
                                bottom = 16.dp + padding.calculateBottomPadding()
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(current.exam.name, style = MaterialTheme.typography.titleMedium)
                            }
                            itemsIndexed(items) { index, (label, exam) ->
                                CetCard(
                                    label,
                                    exam,
                                    index
                                )
                            }
                        }
                    } else when (val pdf = current.pdfUiState) {
                        CetUiState.CetPdfUiState.Idle, CetUiState.CetPdfUiState.Loading -> LoadingContent()
                        is CetUiState.CetPdfUiState.Error -> Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ErrorContent(
                                pdf.throwable,
                                Modifier.weight(1f)
                            ); TextButton(onClick = viewModel::getCetExamPdf) {
                            Text(
                                stringResource(
                                    Res.string.reload_original_notice
                                )
                            )
                        }
                        }

                        is CetUiState.CetPdfUiState.Success -> {
                            val source = remember(pdf.pdfBytes) { PdfSource.of(pdf.pdfBytes) }
                            PdfViewer(
                                source,
                                showShareButton = false,
                                backgroundColor = MaterialTheme.colorScheme.background
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CetNoteSheet(note: String) {
    val backStack = LocalBackStack.current
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(stringResource(Res.string.exam_reminders), style = MaterialTheme.typography.titleLarge)
        SelectionContainer {
            Text(
                note,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CetCard(label: String, exam: CetExamItem, index: Int) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(
            .5.dp,
            MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ExpressiveIconBadge(
                if (index < 2) Icons.Rounded.Edit else Icons.Rounded.Mic,
                index,
                false,
                Modifier.size(36.dp),
                iconSize = 20.dp
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val name = exam.languages.ifBlank { label }
                Text(name, style = MaterialTheme.typography.titleMedium)
                if (name != label) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val period = exam.amPmMarker?.let {
                    if (it == AmPmMarker.AM) stringResource(Res.string.morning) else stringResource(
                        Res.string.afternoon
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        exam.date.toString(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    period?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
