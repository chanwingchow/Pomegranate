package com.chow.pomegranate.ui.screen.transcript

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.all_semesters
import com.chow.pomegranate.course_overview
import com.chow.pomegranate.course_transcript
import com.chow.pomegranate.credit_count
import com.chow.pomegranate.level_transcript
import com.chow.pomegranate.no_matching_course_grades
import com.chow.pomegranate.no_matching_exam_results
import com.chow.pomegranate.not_passed
import com.chow.pomegranate.refresh
import com.chow.pomegranate.repository.credit
import com.chow.pomegranate.retry
import com.chow.pomegranate.score
import com.chow.pomegranate.search_course_or_course_code
import com.chow.pomegranate.search_exam_name
import com.chow.pomegranate.service.academic.affairs.model.LevelGrade
import com.chow.pomegranate.transcript_switch_to_compact_layout
import com.chow.pomegranate.transcript_switch_to_full_layout
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.LoginRoute
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object TranscriptRoute : NavKey

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
fun EntryProviderScope<NavKey>.transcriptEntry() {
    entry<TranscriptRoute>(
        metadata = ListDetailSceneStrategy.listPane(
            sceneKey = "transcript",
            detailPlaceholder = { StudyDetailPlaceholder() })
    ) { TranscriptScreen() }
    transcriptDetailEntries()
}

@Composable
private fun TranscriptScreen(viewModel: TranscriptViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsState()
    AcademicRefreshFeedback(viewModel.refreshFailures)
    val refreshing by viewModel.isRefreshing.collectAsState()
    val filters by viewModel.filters.collectAsState()
    val backStack = LocalBackStack.current
    val selectedDetailId = if (isStudyTwoPane()) {
        (backStack.lastOrNull() as? TranscriptDetailRoute)?.detail?.id
    } else null
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    var termMenu by remember { mutableStateOf(false) }
    val compactCourseGrades by viewModel.compactCourseGrades.collectAsState()
    val courseGrid = rememberLazyGridState()
    val levelGrid = rememberLazyGridState()
    val grid = if (pager.currentPage == 0) courseGrid else levelGrid
    val content = state as? TranscriptUiState.Content
    val visibleResult = if (pager.currentPage == 0) content?.course else content?.level
    val overview = content?.course?.getOrNull()?.overview
    val courseItems = content?.course?.getOrNull()?.items.orEmpty()
    fun dismissDetail() {
        if (backStack.lastOrNull() is TranscriptDetailRoute) backStack.removeLastOrNull()
    }

    var settledTab by rememberSaveable { mutableIntStateOf(pager.settledPage) }
    LaunchedEffect(pager.settledPage) {
        if (settledTab != pager.settledPage) dismissDetail()
        settledTab = pager.settledPage
    }
    Scaffold(topBar = {
        PomTopAppBar(
            title = { Text(stringResource(Res.string.score)) },
            navigationIcon = { BackIconButton(onClick = { dismissDetail(); backStack.removeLastOrNull() }) },
            actions = {
                if (pager.currentPage == 0 && overview != null) IconButton(
                    onClick = { backStack.add(TranscriptOverviewRoute(overview)) }
                ) { Icon(Icons.Outlined.Info, stringResource(Res.string.course_overview)) }
                if (pager.currentPage == 0 && visibleResult?.isSuccess == true) {
                    val label = stringResource(
                        if (compactCourseGrades == true) Res.string.transcript_switch_to_full_layout
                        else Res.string.transcript_switch_to_compact_layout
                    )
                    PomTooltipBox(tooltip = { PlainTooltip { Text(label) } }) {
                        IconButton(onClick = viewModel::toggleCourseGradeLayout, enabled = compactCourseGrades != null) {
                            Icon(
                                if (compactCourseGrades == true) Icons.Rounded.ViewAgenda else Icons.Rounded.DensitySmall,
                                contentDescription = label,
                            )
                        }
                    }
                }
                IconButton(onClick = viewModel::refresh) {
                    Icon(
                        Icons.Rounded.Refresh,
                        stringResource(Res.string.refresh)
                    )
                }
            },
            footer = {
                StudyTabs(
                    listOf(
                        stringResource(Res.string.course_transcript),
                        stringResource(Res.string.level_transcript)
                    ),
                    pager.currentPage,
                    showDivider = visibleResult?.isSuccess == true,
                ) { index ->
                    dismissDetail()
                    scope.launch { pager.animateScrollToPage(index) }
                }
                if (visibleResult?.isSuccess == true) key(pager.currentPage) {
                    val page = pager.currentPage
                    Column(
                        Modifier.padding(
                            start = 16.dp, end = 16.dp, top = 8.dp,
                            bottom = if (page == 0) 0.dp else 8.dp,
                        ),
                    ) {
                        StudySearch(
                            if (page == 0) filters.courseKeyword else filters.levelKeyword,
                            {
                                if (page == 0) {
                                    viewModel.submitCourseKeyword(it); courseGrid.requestScrollToItem(
                                        0
                                    ); dismissDetail()
                                } else {
                                    viewModel.submitLevelKeyword(it); levelGrid.requestScrollToItem(
                                        0
                                    ); dismissDetail()
                                }
                            },
                            if (page == 0) stringResource(Res.string.search_course_or_course_code) else stringResource(
                                Res.string.search_exam_name
                            )
                        )
                        if (page == 0) FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                AssistChip(
                                    onClick = { termMenu = true },
                                    label = {
                                        Text(
                                            filters.semester
                                                ?: stringResource(Res.string.all_semesters)
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Rounded.ExpandMore,
                                            null,
                                            Modifier.size(18.dp)
                                        )
                                    })
                                DropdownMenu(
                                    termMenu,
                                    onDismissRequest = { termMenu = false }) {
                                    val select: (String?) -> Unit = { term ->
                                        viewModel.selectSemester(term); termMenu =
                                        false; courseGrid.requestScrollToItem(0); dismissDetail()
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(Res.string.all_semesters)) },
                                        onClick = { select(null) })
                                    courseItems.map { it.semester }
                                        .distinct().sortedDescending().forEach { term ->
                                            DropdownMenuItem(
                                                text = { Text(term.toString()) },
                                                onClick = { select(term.toString()) })
                                        }
                                }
                            }
                            FilterChip(
                                selected = filters.failedOnly,
                                onClick = {
                                    viewModel.showFailedOnly(!filters.failedOnly); courseGrid.requestScrollToItem(
                                    0
                                ); dismissDetail()
                                },
                                label = { Text(stringResource(Res.string.not_passed)) },
                                leadingIcon = {
                                    Icon(
                                        if (filters.failedOnly) Icons.Rounded.Check else Icons.Rounded.FilterAlt,
                                        null,
                                        Modifier.size(18.dp)
                                    )
                                })
                        }
                    }
                    CachedAcademicTimestamp(
                        if (page == 0) content?.courseCachedAt else content?.levelCachedAt,
                        updating = (if (page == 0) content?.courseUpdating else content?.levelUpdating) == true,
                        manualRefresh = refreshing,
                    )
                }
            },
        )
    }, floatingActionButton = {
        if (visibleResult?.isSuccess == true) BackToTopButton(grid)
    }) { padding ->
        PomPullToRefreshBox(
            refreshing && visibleResult?.isSuccess == true,
            viewModel::refresh,
            contentPadding = padding,
            enabled = visibleResult?.isSuccess == true
        ) {
            when (val current = state) {
                TranscriptUiState.Loading -> LoadingContent(contentPadding = padding)
                TranscriptUiState.NotLoggedIn -> NotLoggedInContent(onLogin = {
                    backStack.add(
                        LoginRoute
                    )
                }, contentPadding = padding)

                is TranscriptUiState.Content -> {
                    val levelItems = current.level?.getOrNull()?.items.orEmpty()
                    val groups = remember(
                        courseItems,
                        filters.courseKeyword,
                        filters.semester,
                        filters.failedOnly
                    ) {
                        courseItems.courseGradeGroups(
                            filters.courseKeyword,
                            filters.semester,
                            filters.failedOnly
                        )
                    }
                    val levelGrades =
                        remember(levelItems, filters.levelKeyword) {
                            levelItems.filterLevelGradesByKeyword(filters.levelKeyword)
                        }
                    HorizontalPager(
                        pager,
                        Modifier.fillMaxSize().padding(padding.withoutBottom()),
                        verticalAlignment = Alignment.Top
                    ) { page ->
                        val tab = TranscriptTab.entries[page]
                        val result = if (tab == TranscriptTab.Course) current.course else current.level
                        if (result == null) {
                            LoadingContent()
                            return@HorizontalPager
                        }
                        val failure = result.exceptionOrNull()
                        if (failure != null) {
                            Column(
                                Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                ErrorContent(failure, Modifier.weight(1f))
                                TextButton(onClick = { viewModel.retry(tab) }, enabled = !refreshing) {
                                    Text(stringResource(Res.string.retry))
                                }
                            }
                            return@HorizontalPager
                        }
                        if (tab == TranscriptTab.Course && compactCourseGrades == null) {
                            LoadingContent()
                            return@HorizontalPager
                        }
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                if (if (page == 0) groups.isEmpty() else levelGrades.isEmpty()) EmptyContent(
                                    message = if (page == 0) stringResource(Res.string.no_matching_course_grades) else stringResource(
                                        Res.string.no_matching_exam_results
                                    )
                                )
                                else LazyVerticalGrid(
                                    GridCells.Adaptive(
                                        300.dp * LocalDensity.current.fontScale.coerceAtLeast(
                                            1f
                                        )
                                    ),
                                    Modifier.widthIn(max = 1100.dp).fillMaxSize(),
                                    state = if (page == 0) courseGrid else levelGrid,
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = ToolbarContentSpacing,
                                        bottom = 16.dp + padding.calculateBottomPadding()
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (page == 0) items(groups, key = { it.id }) { group ->
                                        CourseGradesCard(
                                            group = group,
                                            compact = compactCourseGrades == true,
                                            isSelected = group.attempts.last().id == selectedDetailId,
                                        ) {
                                            backStack.openTranscriptDetail(group.detailRoute())
                                        }
                                    } else itemsIndexed(
                                        levelGrades,
                                        key = { index, g -> "${g.name}:${g.date}:$index" },
                                    ) { index, grade ->
                                        val detailRoute = grade.detailRoute(index)
                                        LevelGradeCard(
                                            grade,
                                            index,
                                            isSelected = detailRoute.detail.id == selectedDetailId,
                                        ) { backStack.openTranscriptDetail(detailRoute) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CourseGradesCard(
    group: CourseGradeGroup,
    compact: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val grade = group.latest
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val failed = grade.isFailed
    val scoreColor = if (failed) colors.error else colors.primary
    val gradeStatus = if (failed) stringResource(Res.string.not_passed) else null
    val container by animateColorAsState(
        if (isSelected) colors.secondaryContainer else colors.surfaceContainerLow,
        MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "Grade selection",
    )

    CompositionLocalProvider(LocalRippleConfiguration provides RippleConfiguration(color = colors.primary)) {
        Surface(
            onClick = onClick,
            modifier = Modifier.semantics {
                gradeStatus?.let { stateDescription = it }
                if (isSelected) selected = true
            },
            shape = MaterialTheme.shapes.medium,
            color = container,
            border = BorderStroke(.5.dp, colors.outlineVariant),
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(courseNameText(grade.name), style = typography.titleMedium)
                    val motion = MaterialTheme.motionScheme
                    AnimatedVisibility(
                        visible = !compact,
                        enter = expandVertically(motion.fastSpatialSpec(), expandFrom = Alignment.Top) +
                            fadeIn(motion.fastEffectsSpec()),
                        exit = shrinkVertically(motion.fastSpatialSpec(), shrinkTowards = Alignment.Top) +
                            fadeOut(motion.fastEffectsSpec()),
                    ) {
                        Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                listOf(
                                    grade.courseId,
                                    stringResource(Res.string.credit_count, credit(grade.credits)),
                                    transcriptLabel(grade.attribute),
                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                style = typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            Text(
                                courseGradeSummary(grade.semester.toString(), grade.examCategory),
                                style = typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text(
                    transcriptLabel(grade.score),
                    Modifier.widthIn(max = 100.dp),
                    style = typography.bodyLarge,
                    color = scoreColor,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun LevelGradeCard(grade: LevelGrade, index: Int, isSelected: Boolean, onClick: () -> Unit) {
    ExpressiveActionCard(onClick, selected = isSelected) { pressed ->
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExpressiveIconBadge(Icons.Rounded.Verified, index, pressed)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(grade.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        grade.date.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    grade.score,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    null,
                    Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
