package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.ui.component.AnimatedStaggeredCardGrid
import com.chow.pomegranate.ui.component.CachedAcademicTimestamp
import com.chow.pomegranate.completion_credit_ratio
import com.chow.pomegranate.degree_gpa
import com.chow.pomegranate.graduation_audit
import com.chow.pomegranate.graduation_audit_report
import com.chow.pomegranate.major
import com.chow.pomegranate.minor
import com.chow.pomegranate.no_major_graduation_audits
import com.chow.pomegranate.no_minor_graduation_audits
import com.chow.pomegranate.open_report_from_account
import com.chow.pomegranate.registration_credit_ratio
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.GraduationAudit
import com.chow.pomegranate.service.academic.affairs.model.GraduationAuditItem
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.StudyTabs
import com.chow.pomegranate.ui.component.ToolbarContentSpacing
import com.chow.pomegranate.ui.component.occurrenceKeys
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.view_audit_report
import com.conamobile.pdfkmp.viewer.PdfSource
import com.conamobile.pdfkmp.viewer.PdfViewer
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Serializable
data object GraduationAuditRoute : NavKey

@Serializable
internal data class GraduationReportRoute(val url: String, val owner: String) : NavKey

@Composable
internal fun GraduationAuditScreen() {
    val owner by koinInject<SessionManager>().userId.collectAsState()
    val labels = listOf(stringResource(Res.string.major), stringResource(Res.string.minor))
    val pager = rememberPagerState { labels.size }
    val scope = rememberCoroutineScope()
    val refresh = remember(owner) { mutableStateListOf(0, 0) }
    val cacheStatuses = remember(owner) { List(labels.size) { mutableStateOf(QueryCacheStatus()) } }
    AcademicQueryScaffold(
        title = stringResource(Res.string.graduation_audit),
        actions = { AcademicRefreshAction { refresh[pager.currentPage]++ } },
        filters = {
            StudyTabs(labels, pager.currentPage) { index ->
                scope.launch { pager.animateScrollToPage(index) }
            }
            key(owner, pager.currentPage) {
                val status = cacheStatuses[pager.currentPage].value
                CachedAcademicTimestamp(status.timestamp, status.updating)
            }
        },
    ) {
        // 保留已访问的两页，避免来回切换时重复请求。预排版和未完成的滑动不触发另一页查询。
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            verticalAlignment = Alignment.Top,
        ) { page ->
            var visited by remember(owner) { mutableStateOf(false) }
            LaunchedEffect(owner, pager.settledPage) {
                if (page == pager.settledPage) visited = true
            }
            if (visited) {
                GraduationAuditPage(page == 0, refresh[page], { refresh[page]++ }, owner, cacheStatuses[page])
            } else LoadingContent()
        }
    }
}

internal fun graduationAuditSnapshot(primary: Boolean) =
    AcademicQuerySnapshot("graduation_audit:$primary", GraduationAudit.serializer())

@Composable
private fun GraduationAuditPage(
    primary: Boolean,
    refresh: Int,
    onRefresh: () -> Unit,
    owner: String?,
    cacheStatus: MutableState<QueryCacheStatus>,
) {
    val academic = koinInject<AcademicAffairs>()
    val backStack = LocalBackStack.current
    AcademicQueryContent(
        primary,
        refreshToken = refresh,
        onRefresh = onRefresh,
        cacheStatus = cacheStatus,
        snapshot = graduationAuditSnapshot(primary),
        load = { academic.academic.getGraduationAudit(primary) },
    ) { audit ->
        if (audit.items.isEmpty()) {
            EmptyContent(message = stringResource(
                if (primary) Res.string.no_major_graduation_audits else Res.string.no_minor_graduation_audits
            ))
        } else {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val keys = remember(audit.items) {
                audit.items.occurrenceKeys { "${it.year}:${it.batchName}:${it.category}:${it.enrollmentMethod}" }
            }
            AnimatedStaggeredCardGrid(
                minWidth = 340.dp * scale,
                modifier = Modifier.widthIn(max = if (audit.items.size == 1) 680.dp else 1100.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = ToolbarContentSpacing, bottom = 16.dp),
                verticalItemSpacing = 12.dp,
                gap = 12.dp,
            ) {
                itemsIndexed(audit.items, key = { index, _ -> keys[index] }) { _, item ->
                    val route = owner?.takeIf { item.reportUrlString.isNotBlank() }
                        ?.let { GraduationReportRoute(item.reportUrlString, it) }
                    GraduationAuditCard(item, route?.let { report -> { backStack.add(report) } })
                }
            }
        }
    }
}

@Composable
private fun GraduationAuditCard(item: GraduationAuditItem, openReport: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val title = item.batchName.ifBlank { stringResource(Res.string.graduation_audit) }
    val subtitle = listOf(item.year, item.category, item.enrollmentMethod)
        .filter { it.isNotBlank() && it !in title }.distinct().joinToString(" · ")
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, Modifier.semantics { heading() }, style = type.titleMedium)
                if (subtitle.isNotEmpty()) Text(subtitle, style = type.bodySmall, color = colors.onSurfaceVariant)
            }
            AuditMetrics(item)
            val note = item.note?.takeIf(String::isNotBlank)
            if (note != null || openReport != null) {
                val stackedFooter = LocalDensity.current.fontScale > 1.15f || (note?.length ?: 0) > 22
                Column {
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = .6f))
                    FlowRow(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (note != null) Text(
                            note, (if (stackedFooter) Modifier.fillMaxWidth() else Modifier.weight(1f)).padding(vertical = 6.dp),
                            style = type.bodySmall, color = colors.onSurfaceVariant,
                        )
                        if (openReport != null) TextButton(onClick = openReport) {
                            Icon(Icons.Rounded.Description, null, Modifier.size(16.dp))
                            Text(stringResource(Res.string.view_audit_report), Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditMetrics(item: GraduationAuditItem) {
    val metrics = buildList {
        item.degreeGpa?.let { add(stringResource(Res.string.degree_gpa) to it.toString()) }
        if (item.completionRate.isNotBlank()) add(stringResource(Res.string.completion_credit_ratio) to item.completionRate)
        if (item.enrollmentRate.isNotBlank()) add(stringResource(Res.string.registration_credit_ratio) to item.enrollmentRate)
    }
    if (metrics.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val inline = metrics.size > 1 && maxWidth >= 90.dp * metrics.size * scale &&
            metrics.all { (label, value) -> label.length <= 12 && value.length <= 7 }
        if (inline) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                metrics.forEachIndexed { index, (label, value) ->
                    if (index > 0) VerticalDivider(Modifier.height(32.dp), color = colors.outlineVariant)
                    Column(
                        Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(value, style = type.titleLarge, color = colors.primary)
                        Text(label, style = type.labelMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                metrics.forEach { (label, value) ->
                    FlowRow(
                        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label, Modifier.weight(1f), style = type.bodyMedium, color = colors.onSurfaceVariant)
                        Text(value, style = type.titleMedium, color = colors.primary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun GraduationReportScreen(route: GraduationReportRoute) {
    val academic = koinInject<AcademicAffairs>()
    val wrongAccountMessage = stringResource(Res.string.open_report_from_account)
    val session = koinInject<SessionManager>()
    val owner by session.userId.collectAsState()
    AcademicQueryScaffold(title = stringResource(Res.string.graduation_audit_report)) {
        if (owner != null && owner != route.owner) {
            EmptyContent(message = stringResource(Res.string.open_report_from_account))
        } else {
            AcademicQueryContent(route, load = {
                check(session.userId.value == route.owner) { wrongAccountMessage }
                academic.academic.getGraduationAuditReport(route.url)
            }) { bytes ->
                val source = remember(bytes) { PdfSource.of(bytes) }
                PdfViewer(
                    source,
                    showShareButton = false,
                    backgroundColor = MaterialTheme.colorScheme.background
                )
            }
        }
    }
}
