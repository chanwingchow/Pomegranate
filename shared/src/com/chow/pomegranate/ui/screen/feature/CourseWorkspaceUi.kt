package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.active_round_favorites
import com.chow.pomegranate.basket_context_changed
import com.chow.pomegranate.clear_basket
import com.chow.pomegranate.clear_expired_count
import com.chow.pomegranate.clear_expired_failed
import com.chow.pomegranate.course_and_credits
import com.chow.pomegranate.course_count
import com.chow.pomegranate.course_count_and_credits
import com.chow.pomegranate.course_detail_reopen
import com.chow.pomegranate.course_preference_hint
import com.chow.pomegranate.course_result_line
import com.chow.pomegranate.course_submission_retry
import com.chow.pomegranate.courses_to_drop
import com.chow.pomegranate.different_registration_round
import com.chow.pomegranate.drop_course
import com.chow.pomegranate.drop_course_count
import com.chow.pomegranate.expired
import com.chow.pomegranate.expired_favorites_removed
import com.chow.pomegranate.favorite_history_read_only
import com.chow.pomegranate.i18n.AppLanguage
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.academicError
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.preference_rank
import com.chow.pomegranate.read_only_course_summary
import com.chow.pomegranate.register_course_count
import com.chow.pomegranate.registration_round_ended
import com.chow.pomegranate.remove_named_item
import com.chow.pomegranate.repository.*
import com.chow.pomegranate.select_course
import com.chow.pomegranate.set_course_preferences
import com.chow.pomegranate.set_preferences
import com.chow.pomegranate.submit_preferences
import com.chow.pomegranate.submitting_courses
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.unsuccessful
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Serializable
data class CourseBasketRoute(val drop: Boolean, val ownerKey: String) : NavKey

internal fun StudyDetailRoute.cartItem(): CourseCartItem? = action?.let {
    CourseCartItem(
        it.id,
        it.courseCode.ifBlank { it.id },
        it.name,
        it.teacher,
        it.credits,
        it.category,
        this
    )
}

@Composable
internal fun courseActionColors(drop: Boolean): ButtonColors = if (drop)
    ButtonDefaults.filledTonalButtonColors(
        containerColor = MaterialTheme.colorScheme.error,
        contentColor = MaterialTheme.colorScheme.onError
    )
else ButtonDefaults.filledTonalButtonColors()

internal fun MutableList<NavKey>.finishCourseOperation() {
    if (lastOrNull() !is CourseOperationRoute) return
    removeAt(lastIndex)
    if (lastOrNull().studyDetailRoute() != null) removeAt(lastIndex)
}

internal suspend fun CourseBatchReport.summaryText(language: AppLanguage) =
    language.text(summary, successCount, failureCount)

internal suspend fun CourseItemResult.resultText(language: AppLanguage) =
    message ?: language.text(fallback)

internal fun performCourseAction(
    detail: StudyDetailRoute, workspace: CourseSelectionWorkspace, backStack: MutableList<NavKey>,
    scope: CoroutineScope, snackbar: SnackbarHostState,
    language: AppLanguage,
) {
    val item = detail.cartItem() ?: return
    if (detail.action?.ownerKey != workspace.state.value.key || workspace.state.value.key.isEmpty()) {
        scope.launch { snackbar.showSnackbar(language.text(Res.string.course_detail_reopen)) }
        return
    }
    if (detail.action.drop) backStack.add(
        CourseOperationRoute(
            CourseOperation.Drop, item.id, item.name, item.category,
            detail.summary, listOf(item), workspace.state.value.key
        )
    )
    else scope.launch {
        try {
            val prepared = if (workspace.state.value.preferenceMode) item.copy(
                priority = workspace.suggestedPriority(item)
            ) else item
            val report = workspace.submit(listOf(prepared), false) ?: return@launch
            if (report.successCount > 0 && backStack.lastOrNull()
                    .studyDetailRoute()?.id == detail.id
            ) backStack.removeLastOrNull()
            val failure = report.results.singleOrNull()?.takeUnless { it.success }?.resultText(language)
            if (failure != null) workspace.showError(failure)
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(failure ?: report.summaryText(language))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val message = language.academicError(error, Res.string.course_submission_retry)
            workspace.showError(message)
            snackbar.showSnackbar(message)
        }
    }
}

@Composable
internal fun StudyCourseActionButton(detail: StudyDetailRoute, modifier: Modifier = Modifier) {
    val action = detail.action ?: return
    val workspace = koinInject<CourseSelectionWorkspace>()
    val work by workspace.state.collectAsState()
    val stack = LocalBackStack.current
    val scope = LocalAppCoroutineScope.current ?: rememberCoroutineScope()
    val language = LocalAppLanguage.current
    val snackbar = LocalSnackbarHostState.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!action.drop && work.preferenceMode) detail.cartItem()
            ?.let { CoursePrioritySelector(workspace, it) }
        work.error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Button(
            onClick = { performCourseAction(detail, workspace, stack, scope, snackbar, language) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !work.running && !work.expired && work.key.isNotEmpty() && action.ownerKey == work.key,
            colors = if (action.drop) ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            )
            else ButtonDefaults.buttonColors()
        ) {
            if (work.running) {
                PomLoadingIndicator(size = InlineLoadingIndicatorSize); Spacer(Modifier.width(8.dp))
            }
            Text(
                if (action.drop) stringResource(Res.string.drop_course) else if (work.preferenceMode) stringResource(
                    Res.string.submit_preferences
                ) else stringResource(Res.string.select_course)
            )
        }
    }
}

@Composable
internal fun CoursePrioritySelector(workspace: CourseSelectionWorkspace, item: CourseCartItem) {
    val work by workspace.state.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    val priority = workspace.suggestedPriority(item)
    Box {
        AssistChip(
            onClick = { expanded = true }, enabled = !work.running && !work.expired,
            label = {
                Text(priority?.let { stringResource(Res.string.preference_rank, it) }
                    ?: stringResource(Res.string.set_preferences))
            },
            trailingIcon = { Icon(Icons.Rounded.ExpandMore, null, Modifier.size(16.dp)) })
        DropdownMenu(expanded, { expanded = false }) {
            (1..3).forEach { p ->
                DropdownMenuItem(text = {
                    Text(
                        stringResource(
                            Res.string.preference_rank,
                            p
                        )
                    )
                }, onClick = { workspace.setPriority(item.id, p); expanded = false })
            }
        }
    }
}

internal fun submitCourseBasket(
    workspace: CourseSelectionWorkspace,
    items: List<CourseCartItem>,
    scope: CoroutineScope,
    snackbar: SnackbarHostState,
    language: AppLanguage,
) {
    scope.launch {
        try {
            val report = workspace.submit(items.map {
                if (workspace.state.value.preferenceMode) it.copy(
                    priority = workspace.suggestedPriority(
                        it
                    )
                ) else it
            }, false)
            report?.let { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it.summaryText(language)) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val message = language.academicError(error, Res.string.course_submission_retry)
            workspace.showError(message)
            snackbar.showSnackbar(message)
        }
    }
}

@Composable
internal fun CourseBasketSheet(route: CourseBasketRoute) {
    val workspace = koinInject<CourseSelectionWorkspace>()
    val work by workspace.state.collectAsState()
    val stack = LocalBackStack.current
    val scope = LocalAppCoroutineScope.current ?: rememberCoroutineScope()
    val language = LocalAppLanguage.current
    val snackbar = LocalSnackbarHostState.current
    val items = if (route.drop) work.pendingDrop else work.pendingSelect
    val maxHeight =
        with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * .82f }
    Column(
        Modifier.fillMaxWidth().heightIn(max = maxHeight).padding(horizontal = 24.dp)
            .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            if (route.drop) stringResource(Res.string.courses_to_drop) else stringResource(Res.string.set_course_preferences),
            style = MaterialTheme.typography.titleLarge
        )
        if (route.ownerKey != work.key) {
            Text(stringResource(Res.string.basket_context_changed)); return@Column
        }
        Text(
            if (work.preferenceMode && !route.drop) stringResource(Res.string.course_preference_hint) else stringResource(
                Res.string.course_count_and_credits,
                items.size,
                credit(items.sumOf { it.credits })
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AnimatedLazyColumn(
            Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(items, key = { it.id }) { item ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    courseNameText(item.name),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    stringResource(
                                        Res.string.course_and_credits,
                                        item.teacher,
                                        credit(item.credits)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { workspace.removePending(item.id, route.drop) },
                                enabled = !work.running
                            ) {
                                Icon(
                                    Icons.Rounded.RemoveCircleOutline,
                                    stringResource(Res.string.remove_named_item, item.name)
                                )
                            }
                        }
                        if (!route.drop && work.preferenceMode) CoursePrioritySelector(
                            workspace,
                            item
                        )
                    }
                }
            }
            work.report?.let { report ->
                item(key = "report") {
                    Text(
                        stringResource(report.summary, report.successCount, report.failureCount),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                items(report.results, key = { "result:${it.item.id}" }) { result ->
                    val status = if (result.success) "✓" else stringResource(Res.string.unsuccessful)
                    val message = result.message ?: stringResource(result.fallback)
                    Text(
                        stringResource(Res.string.course_result_line, "$status ${result.item.name}", message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (result.success) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                    )
                }
            }
        }
        work.error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (work.running) {
            Text(
                stringResource(
                    Res.string.submitting_courses,
                    work.completed,
                    work.total
                )
            ); LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                onClick = { workspace.clearPending(route.drop) },
                enabled = items.isNotEmpty() && !work.running
            ) { Text(stringResource(Res.string.clear_basket)) }
            val countLabel = stringResource(Res.string.course_count, items.size)
            Button(
                onClick = {
                    if (route.drop) stack.add(
                        CourseOperationRoute(
                            CourseOperation.Drop,
                            "batch",
                            countLabel,
                            items = items,
                            ownerKey = work.key
                        )
                    )
                    else submitCourseBasket(workspace, items, scope, snackbar, language)
                },
                enabled = items.isNotEmpty() && !work.running && !work.expired,
                modifier = Modifier.weight(1f),
                colors = if (route.drop) ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ) else ButtonDefaults.buttonColors()
            ) {
                Text(
                    if (route.drop) stringResource(
                        Res.string.drop_course_count,
                        items.size
                    ) else if (work.preferenceMode) stringResource(Res.string.submit_preferences) else stringResource(
                        Res.string.register_course_count,
                        items.size
                    )
                )
            }
        }
    }
}


@Composable
internal fun FavoriteScopeHeader(workspace: CourseSelectionWorkspace) {
    val language = LocalAppLanguage.current
    val work by workspace.state.collectAsState()
    val scope = LocalAppCoroutineScope.current ?: rememberCoroutineScope()
    val snackbar = LocalSnackbarHostState.current
    val expiredCount =
        (if (work.expired) work.favorites.size else 0) + work.archived.count { it.scope.isExpired() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            work.scope?.let {
                "${it.semester} · ${
                    if (work.expired) stringResource(Res.string.registration_round_ended) else stringResource(
                        Res.string.active_round_favorites
                    )
                }"
            }.orEmpty(), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (expiredCount > 0) TextButton(enabled = !work.running, onClick = {
            scope.launch {
                try {
                    val count = workspace.clearExpiredFavorites(); snackbar.showSnackbar(
                        language.text(
                            Res.string.expired_favorites_removed,
                            count
                        )
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    snackbar.showSnackbar(
                        language.academicError(error, Res.string.clear_expired_failed)
                    )
                }
            }
        }) {
            Text(
                stringResource(Res.string.clear_expired_count, expiredCount),
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
internal fun ArchivedFavoriteCard(archived: ArchivedCourseFavorite) {
    val stack = LocalBackStack.current
    val scope = archived.scope
    val course = archived.favorite.course
    val summary =
        stringResource(Res.string.read_only_course_summary, scope.semester, scope.roundName)
    val historyStatus = stringResource(Res.string.favorite_history_read_only)
    ExpressiveActionCard(onClick = {
        val detail = course.record(
            com.chow.pomegranate.service.academic.affairs.model.CourseSelectCategory.valueOf(
                archived.favorite.category
            )
        ).detail
        stack.openAdaptiveStudyDetail(
            detail.copy(
                id = "history:${scope.key}:${course.id}",
                summary = summary, action = null,
                sections = detail.sections.map { section ->
                    section.copy(fields = section.fields.map {
                        if (it.label == "选课状态") it.copy(value = historyStatus) else it
                    })
                })
        )
    }) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(courseNameText(course.name), style = MaterialTheme.typography.titleMedium)
            Text(
                "${course.teacher} · ${scope.semester}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "${if (scope.isExpired()) stringResource(Res.string.expired) else stringResource(Res.string.different_registration_round)} · ${scope.roundName}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
