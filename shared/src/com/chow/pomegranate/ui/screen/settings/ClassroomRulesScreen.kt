package com.chow.pomegranate.ui.screen.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.chow.pomegranate.Res
import com.chow.pomegranate.add_replacement_rule
import com.chow.pomegranate.add_rule
import com.chow.pomegranate.built_in_rules
import com.chow.pomegranate.cancel
import com.chow.pomegranate.classroom
import com.chow.pomegranate.classroom_short_names
import com.chow.pomegranate.course_name
import com.chow.pomegranate.course_short_names
import com.chow.pomegranate.delete
import com.chow.pomegranate.delete_rule_count
import com.chow.pomegranate.delete_selected_rules
import com.chow.pomegranate.edit_replacement_rule
import com.chow.pomegranate.edit_rule
import com.chow.pomegranate.enabled_rule_count
import com.chow.pomegranate.name_replacements
import com.chow.pomegranate.no_custom_rules
import com.chow.pomegranate.original_classroom_example
import com.chow.pomegranate.original_course_example
import com.chow.pomegranate.original_text
import com.chow.pomegranate.otp_deselect_all
import com.chow.pomegranate.otp_select_all
import com.chow.pomegranate.replace_with
import com.chow.pomegranate.replacement_classroom_example
import com.chow.pomegranate.replacement_course_example
import com.chow.pomegranate.replacement_value
import com.chow.pomegranate.repository.*
import com.chow.pomegranate.rule_deletion_takes_effect
import com.chow.pomegranate.save
import com.chow.pomegranate.select_multiple_rules
import com.chow.pomegranate.select_rule
import com.chow.pomegranate.selected_count
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.view_built_in_rules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.annotation.KoinViewModel

@Serializable
data object ClassroomRulesRoute : NavKey

@Serializable
data class ClassroomRuleEditorRoute(
    val rule: ClassroomReplacementRule? = null,
    val target: NameReplacementTarget = rule?.target ?: NameReplacementTarget.Classroom
) : NavKey

@Serializable
data class ClassroomRuleDeleteRoute(val ids: List<String>) : NavKey

@Serializable
data class ClassroomBuiltinRulesRoute(val target: NameReplacementTarget = NameReplacementTarget.Classroom) :
    NavKey

@KoinViewModel
class ClassroomRulesViewModel(private val repository: ClassroomReplacementRepository) :
    ViewModel() {
    val rules =
        repository.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val busy: StateFlow<Boolean>
        field = MutableStateFlow(false)
    private val events = Channel<String>(Channel.BUFFERED)
    val messages = events.receiveAsFlow()

    private fun execute(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                events.send(
                    if (failure is IllegalArgumentException) failure.message
                        ?: "请检查填写内容。" else "保存失败，请重试。"
                )
            } finally {
                busy.value = false
            }
        }
    }

    fun save(
        id: String?,
        source: String,
        replacement: String,
        target: NameReplacementTarget,
        onSaved: () -> Unit
    ) = execute {
        repository.save(id, source, replacement, target); onSaved()
    }

    fun enabled(id: String, enabled: Boolean) = execute { repository.enabled(id, enabled) }
    fun enabled(ids: Set<String>, enabled: Boolean) = execute { repository.enabled(ids, enabled) }
    fun builtinEnabled(target: NameReplacementTarget, enabled: Boolean) = execute {
        repository.enabled(
            builtinNameRules.filter { it.target == target }.map { it.id }.toSet(),
            enabled
        )
    }

    fun delete(ids: List<String>, onDeleted: () -> Unit) =
        execute { repository.delete(ids.toSet()); onDeleted() }
}

@Composable
internal fun ClassroomRulesScreen(viewModel: ClassroomRulesViewModel = koinViewModel()) {
    val rules by viewModel.rules.collectAsState()
    var targetIndex by rememberSaveable { mutableIntStateOf(0) }
    val target = NameReplacementTarget.entries[targetIndex]
    val builtins = remember(rules, target) { rules.filter { it.isBuiltin && it.target == target } }
    val builtinGroups =
        remember(builtins) { builtins.groupBy { it.campus.orEmpty() to it.replacement }.values.toList() }
    val customRules =
        remember(rules, target) { rules.filter { !it.isBuiltin && it.target == target } }
    val busy by viewModel.busy.collectAsState()
    val stack = LocalBackStack.current
    val list = rememberLazyListState()
    val layoutDirection = LocalLayoutDirection.current
    val snackbar = LocalSnackbarHostState.current
    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
    val add = { stack.add(ClassroomRuleEditorRoute(target = target)); Unit }
    var isSelecting by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable(
        stateSaver = listSaver<Set<String>, String>(
            save = { it.toList() },
            restore = { it.toSet() }),
    ) { mutableStateOf(emptySet<String>()) }
    val ruleIds = remember(customRules) { customRules.map { it.id }.toSet() }
    val allSelected = ruleIds.isNotEmpty() && selectedIds.containsAll(ruleIds)
    val handleBack = {
        if (isSelecting) {
            isSelecting = false; selectedIds = emptySet()
        } else stack.removeLastOrNull()
        Unit
    }

    fun toggle(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }
    LaunchedEffect(ruleIds) {
        val previous = selectedIds
        selectedIds = previous.intersect(ruleIds)
        if (ruleIds.isEmpty() || previous.isNotEmpty() && selectedIds.isEmpty()) isSelecting = false
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = isSelecting && stack.lastOrNull() == ClassroomRulesRoute,
        onBackCompleted = handleBack,
    )
    Scaffold(topBar = {
        StudyTopBar {
            PomTopAppBar(
                title = {
                    Text(
                        if (isSelecting) stringResource(
                            Res.string.selected_count,
                            selectedIds.size
                        ) else stringResource(Res.string.name_replacements)
                    )
                }, shadowElevation = 0.dp,
                navigationIcon = { BackIconButton(onClick = handleBack) },
                actions = {
                    if (isSelecting) {
                        TextButton(onClick = {
                            selectedIds = if (allSelected) emptySet() else ruleIds
                        }) {
                            Text(
                                if (allSelected) stringResource(Res.string.otp_deselect_all) else stringResource(
                                    Res.string.otp_select_all
                                )
                            )
                        }
                        IconButton(
                            enabled = selectedIds.isNotEmpty() && !busy,
                            onClick = {
                                stack.add(ClassroomRuleDeleteRoute(customRules.filter { it.id in selectedIds }
                                    .map { it.id }))
                            }) {
                            Icon(
                                Icons.Rounded.Delete,
                                stringResource(Res.string.delete_selected_rules),
                                tint = if (selectedIds.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { isSelecting = true },
                            enabled = customRules.isNotEmpty()
                        ) {
                            Icon(
                                Icons.Rounded.Checklist,
                                stringResource(Res.string.select_multiple_rules)
                            )
                        }
                        IconButton(onClick = add) {
                            Icon(
                                Icons.Rounded.Add,
                                stringResource(Res.string.add_replacement_rule)
                            )
                        }
                    }
                })
            StudyTabs(NameReplacementTarget.entries.map {
                stringResource(
                    when (it) {
                        NameReplacementTarget.Classroom -> Res.string.classroom
                        NameReplacementTarget.Course -> Res.string.course_name
                    }
                )
            }, targetIndex) {
                targetIndex = it; isSelecting = false; selectedIds = emptySet()
            }
        }
    }, floatingActionButton = { BackToTopButton(list) }) { padding ->
        // Keep the scrolling viewport behind the navigation bar; only the last item needs its inset.
        Box(
            Modifier.fillMaxSize().padding(
                start = padding.calculateStartPadding(layoutDirection),
                top = padding.calculateTopPadding(),
                end = padding.calculateEndPadding(layoutDirection),
            ).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(), state = list,
                contentPadding = PaddingValues(
                    start = 20.dp, top = 20.dp, end = 20.dp,
                    bottom = 20.dp + padding.calculateBottomPadding()
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "builtins") {
                    Surface(
                        onClick = { stack.add(ClassroomBuiltinRulesRoute(target)) },
                        enabled = !isSelecting,
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                stringResource(Res.string.built_in_rules),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "${builtinGroups.count { group -> group.any { it.enabled } }}/${builtinGroups.size}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                Icons.Rounded.ChevronRight,
                                stringResource(Res.string.view_built_in_rules),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Switch(
                                builtins.any { it.enabled },
                                { viewModel.builtinEnabled(target, it) },
                                enabled = !busy && !isSelecting
                            )
                        }
                    }
                }
                if (customRules.isEmpty()) item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            stringResource(Res.string.no_custom_rules),
                            style = MaterialTheme.typography.titleMedium
                        )
                        FilledTonalButton(onClick = add) {
                            Icon(Icons.Rounded.Add, null); Spacer(
                            Modifier.width(8.dp)
                        ); Text(stringResource(Res.string.add_rule))
                        }
                    }
                }
                items(customRules, key = { it.id }) { rule ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = if (isSelecting && rule.id in selectedIds) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.clip(MaterialTheme.shapes.large).combinedClickable(
                            onClick = {
                                if (isSelecting) toggle(rule.id) else stack.add(
                                    ClassroomRuleEditorRoute(rule)
                                )
                            },
                            onLongClickLabel = stringResource(Res.string.select_rule),
                            onLongClick = { isSelecting = true; toggle(rule.id) },
                        ).semantics {
                            if (isSelecting) {
                                role = Role.Checkbox; selected = rule.id in selectedIds
                            }
                        }) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(rule.source, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(Res.string.replacement_value, rule.replacement),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSelecting) Checkbox(
                                checked = rule.id in selectedIds,
                                onCheckedChange = null
                            )
                            else {
                                Icon(
                                    Icons.Rounded.Edit,
                                    stringResource(Res.string.edit_rule),
                                    Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Switch(
                                    rule.enabled,
                                    { viewModel.enabled(rule.id, it) },
                                    enabled = !busy
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ClassroomRuleEditorSheet(
    route: ClassroomRuleEditorRoute,
    viewModel: ClassroomRulesViewModel = koinViewModel()
) {
    val stack = LocalBackStack.current
    val busy by viewModel.busy.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
    var source by rememberSaveable { mutableStateOf(route.rule?.source.orEmpty()) }
    var target by rememberSaveable { mutableStateOf(route.rule?.replacement.orEmpty()) }
    val maxHeight =
        with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * .85f }
    Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = maxHeight).verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                if (route.rule == null) stringResource(Res.string.add_replacement_rule) else stringResource(
                    Res.string.edit_replacement_rule
                ), style = MaterialTheme.typography.titleLarge
            )
            PomTextField(
                source,
                { source = it },
                Modifier.fillMaxWidth(),
                label = stringResource(Res.string.original_text),
                placeholder = if (route.target == NameReplacementTarget.Course) stringResource(Res.string.original_course_example) else stringResource(
                    Res.string.original_classroom_example
                ),
                enabled = !busy
            )
            PomTextField(
                target,
                { target = it },
                Modifier.fillMaxWidth(),
                label = stringResource(Res.string.replace_with),
                placeholder = if (route.target == NameReplacementTarget.Course) stringResource(Res.string.replacement_course_example) else stringResource(
                    Res.string.replacement_classroom_example
                ),
                enabled = !busy
            )
            Button(
                onClick = {
                    viewModel.save(
                        route.rule?.id,
                        source,
                        target,
                        route.target
                    ) { stack.removeLastOrNull() }
                },
                enabled = !busy && source.isNotBlank() && target.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (busy) {
                    PomLoadingIndicator(size = InlineLoadingIndicatorSize); Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(Res.string.save))
            }
        }
        AppSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
internal fun ClassroomRuleDeleteDialog(
    route: ClassroomRuleDeleteRoute,
    viewModel: ClassroomRulesViewModel = koinViewModel()
) {
    val stack = LocalBackStack.current
    val busy by viewModel.busy.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
    AlertDialog(
        onDismissRequest = { if (!busy) stack.removeLastOrNull() },
        title = { Text(stringResource(Res.string.delete_rule_count, route.ids.size)) },
        text = { Text(stringResource(Res.string.rule_deletion_takes_effect)) },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    viewModel.delete(route.ids) {
                        stack.removeLastOrNull()
                    }
                },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text(stringResource(Res.string.delete)) }
        },
        dismissButton = {
            TextButton(
                enabled = !busy,
                onClick = { stack.removeLastOrNull() }) { Text(stringResource(Res.string.cancel)) }
        })
}

@Composable
internal fun ClassroomBuiltinRulesSheet(
    route: ClassroomBuiltinRulesRoute,
    viewModel: ClassroomRulesViewModel = koinViewModel()
) {
    val rules by viewModel.rules.collectAsState()
    val builtins =
        remember(rules, route.target) { rules.filter { it.isBuiltin && it.target == route.target } }
    val groups =
        remember(builtins) { builtins.groupBy { it.campus.orEmpty() to it.replacement }.values.toList() }
    val busy by viewModel.busy.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
    val maxHeight =
        with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * .85f }
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (route.target == NameReplacementTarget.Course) stringResource(Res.string.course_short_names) else stringResource(
                            Res.string.classroom_short_names
                        ), style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        stringResource(
                            Res.string.enabled_rule_count,
                            groups.count { group -> group.any { it.enabled } },
                            groups.size
                        ), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    builtins.any { it.enabled },
                    { viewModel.builtinEnabled(route.target, it) },
                    enabled = !busy
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(
                    148.dp * LocalDensity.current.fontScale.coerceAtLeast(
                        1f
                    )
                ),
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                builtins.groupBy { it.campus.orEmpty() }.forEach { (campus, group) ->
                    if (campus.isNotBlank()) item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            campus, style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    items(
                        group.groupBy { it.replacement }.values.toList(),
                        key = { it.first().id }) { aliases ->
                        val active = aliases.any { it.enabled }
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = if (active) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                .5.dp,
                                if (active) MaterialTheme.colorScheme.primary.copy(alpha = .4f) else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.clip(MaterialTheme.shapes.large).toggleable(
                                active, enabled = !busy, role = Role.Checkbox,
                                onValueChange = {
                                    viewModel.enabled(
                                        aliases.map { it.id }.toSet(),
                                        it
                                    )
                                })
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        aliases.first().replacement,
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Icon(
                                        if (active) Icons.Rounded.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                        null,
                                        Modifier.size(20.dp),
                                        tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                    )
                                }
                                Text(
                                    aliases.map { it.source }.distinct().joinToString(" / "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    minLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
        AppSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}
