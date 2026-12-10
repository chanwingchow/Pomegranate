package com.chow.pomegranate.ui.screen.feature

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_program_choose_filters
import com.chow.pomegranate.academic_program_choose_option
import com.chow.pomegranate.academic_program_college
import com.chow.pomegranate.academic_program_grade
import com.chow.pomegranate.academic_program_major
import com.chow.pomegranate.academic_program_majors_loading
import com.chow.pomegranate.academic_program_no_majors
import com.chow.pomegranate.academic_program_no_options
import com.chow.pomegranate.academic_program_query
import com.chow.pomegranate.i18n.loginMessageResource
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramOption
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.NotLoggedInContent
import com.chow.pomegranate.ui.component.documentViewAppliesContentPadding
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AcademicProgramSearchPage(
    state: AcademicProgramSearchUiState,
    viewModel: AcademicProgramSearchViewModel,
    showFilters: Boolean,
    contentPadding: PaddingValues,
    onLogin: () -> Unit,
) {
    val result = state as? AcademicProgramSearchUiState.Result
    val filters = when (state) {
        is AcademicProgramSearchUiState.Filters -> state
        is AcademicProgramSearchUiState.Result -> state.filters
        AcademicProgramSearchUiState.Loading -> {
            LoadingContent(contentPadding = contentPadding)
            return
        }

        AcademicProgramSearchUiState.NotLoggedIn -> {
            NotLoggedInContent(onLogin = onLogin, contentPadding = contentPadding)
            return
        }

        is AcademicProgramSearchUiState.Error -> {
            ErrorContent(
                message = academicProgramErrorMessage(state.cause),
                contentPadding = contentPadding,
                actions = { TextButton(onClick = viewModel::loadOptions) { Text(stringResource(Res.string.retry)) } },
            )
            return
        }
    }

    val overlayFilters = showFilters && !documentViewAppliesContentPadding
    var filterHeight by remember { mutableIntStateOf(0) }
    val topInset = with(LocalDensity.current) { filterHeight.toDp() }
    val program = result?.program
    var filtersVisible by remember(program, overlayFilters) { mutableStateOf(true) }
    val trackScroll = remember(program, overlayFilters) {
        var anchor = 0
        val track: (Int) -> Unit = { offset ->
            when {
                offset <= 0 -> {
                    filtersVisible = true
                    anchor = 0
                }

                offset - anchor >= 24 -> {
                    filtersVisible = false
                    anchor = offset
                }

                anchor - offset >= 12 -> {
                    filtersVisible = true
                    anchor = offset
                }

                else -> Unit
            }
        }
        track.takeIf { overlayFilters }
    }
    val filterBar: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface),
            horizontalAlignment = Alignment.CenterHorizontally) {
            AcademicProgramFilterBar(
                filters = filters,
                querying = result?.program == AcademicProgramUiState.Loading || result?.refreshing == true,
                onGrade = viewModel::selectGrade,
                onCollege = viewModel::selectCollege,
                onMajor = viewModel::selectMajor,
                onRetryMajors = viewModel::retryMajors,
                onSearch = viewModel::search,
            )
            HorizontalDivider()
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (showFilters && !overlayFilters) filterBar(Modifier)
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            if (!overlayFilters || filterHeight > 0) {
                val readerPadding = if (overlayFilters) contentPadding + PaddingValues(top = topInset) else contentPadding
                when (program) {
                    is AcademicProgramUiState.Success -> AcademicProgramDocument(
                        html = program.html,
                        contentPadding = readerPadding,
                        title = filters.major?.label.orEmpty(),
                        subtitle = listOfNotNull(filters.grade?.label, filters.college?.label).joinToString(" · "),
                        onScroll = trackScroll,
                    )

                    is AcademicProgramUiState.Error -> ErrorContent(
                        message = academicProgramErrorMessage(program.throwable),
                        contentPadding = readerPadding,
                        actions = { TextButton(onClick = viewModel::search) { Text(stringResource(Res.string.retry)) } },
                    )

                    AcademicProgramUiState.Loading -> LoadingContent(contentPadding = readerPadding)
                    AcademicProgramUiState.NotLoggedIn -> NotLoggedInContent(onLogin = onLogin, contentPadding = readerPadding)
                    null -> EmptyContent(
                        message = stringResource(Res.string.academic_program_choose_filters),
                        contentPadding = readerPadding,
                    )
                }
            }
            if (overlayFilters) {
                AcademicProgramFilterOverlay(
                    visible = program !is AcademicProgramUiState.Success || filtersVisible,
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                ) {
                    filterBar(Modifier.onSizeChanged { filterHeight = it.height })
                }
            }
        }
    }
}

@Composable
private fun AcademicProgramFilterOverlay(visible: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically { -it },
        exit = slideOutVertically { -it },
    ) { content() }
}

@Composable
private fun AcademicProgramFilterBar(
    filters: AcademicProgramSearchUiState.Filters,
    querying: Boolean,
    onGrade: (AcademicProgramOption) -> Unit,
    onCollege: (AcademicProgramOption) -> Unit,
    onMajor: (AcademicProgramOption) -> Unit,
    onRetryMajors: () -> Unit,
    onSearch: () -> Unit,
) {
    val choose = stringResource(Res.string.academic_program_choose_option)
    val options = filters.options
    BoxWithConstraints(Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val compact = maxWidth < 560.dp * fontScale
        val gradeWidth = minOf(104.dp * fontScale, maxWidth * 0.42f)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                maxItemsInEachRow = if (compact) 2 else 4,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                AcademicProgramFilterMenu(
                    label = stringResource(Res.string.academic_program_grade),
                    placeholder = choose,
                    value = filters.grade,
                    options = options.grades,
                    onSelect = onGrade,
                    modifier = Modifier.width(gradeWidth),
                )
                AcademicProgramFilterMenu(
                    label = stringResource(Res.string.academic_program_college),
                    placeholder = choose,
                    value = filters.college,
                    options = options.colleges,
                    onSelect = onCollege,
                    modifier = Modifier.weight(1f),
                )
                AcademicProgramFilterMenu(
                    label = stringResource(Res.string.academic_program_major),
                    placeholder = if (filters.loadingMajors) stringResource(Res.string.academic_program_majors_loading)
                    else choose,
                    value = filters.major,
                    options = filters.majors,
                    onSelect = onMajor,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = onSearch, enabled = filters.major != null && !querying) {
                    Text(stringResource(Res.string.academic_program_query))
                }
            }
            when {
                filters.majorsError != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        academicProgramErrorMessage(filters.majorsError),
                        Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = onRetryMajors) { Text(stringResource(Res.string.retry)) }
                }

                options.grades.isEmpty() || options.colleges.isEmpty() ->
                    Text(stringResource(Res.string.academic_program_no_options), style = MaterialTheme.typography.bodySmall)

                filters.grade != null && filters.college != null && filters.majors.isEmpty() && !filters.loadingMajors ->
                    Text(stringResource(Res.string.academic_program_no_majors), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun AcademicProgramFilterMenu(
    label: String,
    placeholder: String,
    value: AcademicProgramOption?,
    options: List<AcademicProgramOption>,
    onSelect: (AcademicProgramOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(options) { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            enabled = options.isNotEmpty(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall)
                Text(
                    value?.label ?: placeholder,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 200.dp, max = 360.dp).heightIn(max = 320.dp),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun academicProgramErrorMessage(cause: Throwable) =
    cause.loginMessageResource?.let { stringResource(it) } ?: cause.message ?: cause.toString()
