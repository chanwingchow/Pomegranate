package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.GraduationAuditItem
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.StudyTabs
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.conamobile.pdfkmp.viewer.PdfSource
import com.conamobile.pdfkmp.viewer.PdfViewer
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object GraduationAuditRoute : NavKey

@Serializable
internal data class GraduationReportRoute(val url: String, val owner: String) : NavKey

@Composable
internal fun GraduationAuditScreen() {
    val academic = koinInject<AcademicAffairs>()
    val backStack = LocalBackStack.current
    val owner by koinInject<SessionManager>().userId.collectAsState()
    var primary by rememberSaveable { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    AcademicQueryScaffold(title = "毕业审核", actions = { AcademicRefreshAction { refresh++ } }, filters = {
        StudyTabs(listOf("主修", "辅修"), selected = if (primary) 0 else 1) { primary = it == 0 }
    }) {
        AcademicQueryContent(
            primary, refreshToken = refresh, onRefresh = { refresh++ }, load = { academic.academic.getGraduationAudit(primary) },
        ) { audit ->
            if (audit.items.isEmpty()) {
                EmptyContent(message = if (primary) "暂无主修毕业审核记录" else "暂无辅修毕业审核记录")
            } else {
                LazyColumn(
                    Modifier.widthIn(max = 760.dp).fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(audit.items) { item ->
                        val report = owner?.takeIf { item.reportUrlString.isNotBlank() }
                            ?.let { GraduationReportRoute(item.reportUrlString, it) }
                        GraduationAuditCard(item, report?.let { route -> { backStack.add(route) } })
                    }
                }
            }
        }
    }
}

@Composable
private fun GraduationAuditCard(item: GraduationAuditItem, openReport: (() -> Unit)?) {
    val metrics = buildList {
        item.degreeGpa?.let { add("学位成绩绩点" to it.toString()) }
        if (item.completionRate.isNotBlank()) add("结业学分比率" to item.completionRate)
        if (item.enrollmentRate.isNotBlank()) add("报名学分比率" to item.enrollmentRate)
    }
    AcademicQueryCard(item.batchName.ifBlank { "毕业审核" }) {
        val subtitle = listOf(item.year, item.category, item.enrollmentMethod).filter(String::isNotBlank).joinToString(" · ")
        if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (metrics.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                metrics.forEach { (label, value) ->
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.widthIn(min = 92.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item.note?.takeIf(String::isNotBlank)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (openReport != null) {
            FilledTonalButton(onClick = openReport, modifier = Modifier.align(Alignment.End)) {
                Icon(Icons.Rounded.Description, null, Modifier.size(18.dp))
                Text("查看审核报告", Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
    }
}

@Composable
internal fun GraduationReportScreen(route: GraduationReportRoute) {
    val academic = koinInject<AcademicAffairs>()
    val session = koinInject<SessionManager>()
    val owner by session.userId.collectAsState()
    AcademicQueryScaffold(title = "毕业审核报告") {
        if (owner != null && owner != route.owner) {
            EmptyContent(message = "请从当前账号的毕业审核记录打开报告")
        } else {
            AcademicQueryContent(route, load = {
                check(session.userId.value == route.owner) { "请从当前账号的毕业审核记录打开报告" }
                academic.academic.getGraduationAuditReport(route.url)
            }) { bytes ->
                val source = remember(bytes) { PdfSource.of(bytes) }
                PdfViewer(source, showShareButton = false, backgroundColor = MaterialTheme.colorScheme.background)
            }
        }
    }
}
