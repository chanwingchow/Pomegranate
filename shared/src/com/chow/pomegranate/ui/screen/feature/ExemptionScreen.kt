package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.application_date_value
import com.chow.pomegranate.application_reason_value
import com.chow.pomegranate.audit_status_value
import com.chow.pomegranate.credit_hours_summary
import com.chow.pomegranate.exemption
import com.chow.pomegranate.no_exemptions_this_semester
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.Exemption
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.ui.component.CachedAcademicTimestamp
import com.chow.pomegranate.ui.component.EmptyContent
import com.chow.pomegranate.ui.component.ToolbarContentSpacing
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Serializable
data object ExemptionRoute : NavKey

@Composable
internal fun ExemptionScreen() {
    val academic = koinInject<AcademicAffairs>()
    var selectedSemester by rememberSaveable { mutableStateOf(Semester.now().toString()) }
    var refresh by remember { mutableIntStateOf(0) }
    val semester = Semester.parse(selectedSemester)
    val cacheStatus = remember(semester) { mutableStateOf(QueryCacheStatus()) }
    AcademicQueryScaffold(
        title = stringResource(Res.string.exemption),
        filters = {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                AcademicSemesterChip(semester) { selectedSemester = it.toString() }
            }
            key(semester) { CachedAcademicTimestamp(cacheStatus.value.timestamp, cacheStatus.value.updating) }
        },
        actions = { AcademicRefreshAction { refresh++ } },
    ) {
        Box(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
            AcademicQueryContent(
                semester,
                refreshToken = refresh,
                onRefresh = { refresh++ },
                cacheStatus = cacheStatus,
                snapshot = AcademicQuerySnapshot("exemption:$semester", Exemption.serializer()),
                load = { academic.enrollment.getExemption(semester) },
            ) { exemption ->
                if (exemption.items.isEmpty()) {
                    EmptyContent(message = stringResource(Res.string.no_exemptions_this_semester))
                } else {
                    LazyColumn(
                        Modifier.widthIn(max = 760.dp).fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = ToolbarContentSpacing, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(exemption.items) { item ->
                            AcademicQueryCard(item.courseName) {
                                Text(
                                    listOf(item.courseId, item.teacher, item.department).filter(
                                        String::isNotBlank
                                    ).joinToString(" · ")
                                )
                                Text(
                                    stringResource(
                                        Res.string.credit_hours_summary,
                                        item.credits,
                                        item.hours,
                                        item.assessment
                                    ), style = MaterialTheme.typography.bodyMedium
                                )
                                item.status?.let {
                                    Text(
                                        stringResource(
                                            Res.string.audit_status_value,
                                            it
                                        ), color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                item.reason?.let {
                                    Text(
                                        stringResource(
                                            Res.string.application_reason_value,
                                            it
                                        )
                                    )
                                }
                                item.appliedDate?.let {
                                    Text(
                                        stringResource(
                                            Res.string.application_date_value,
                                            it
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
