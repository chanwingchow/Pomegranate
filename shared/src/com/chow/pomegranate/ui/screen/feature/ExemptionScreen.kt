package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.ui.component.EmptyContent
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object ExemptionRoute : NavKey

@Composable
internal fun ExemptionScreen() {
    val academic = koinInject<AcademicAffairs>()
    var selectedSemester by rememberSaveable { mutableStateOf(Semester.now().toString()) }
    var refresh by remember { mutableIntStateOf(0) }
    val semester = Semester.parse(selectedSemester)
    AcademicQueryScaffold(title = "免听申请", actions = { AcademicRefreshAction { refresh++ } }) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                AcademicSemesterChip(semester) { selectedSemester = it.toString() }
            }
            AcademicQueryContent(
                semester, refreshToken = refresh, onRefresh = { refresh++ }, load = { academic.enrollment.getExemption(semester) },
            ) { exemption ->
                if (exemption.items.isEmpty()) {
                    EmptyContent(message = "本学期暂无免听申请记录")
                } else {
                    LazyColumn(
                        Modifier.widthIn(max = 760.dp).fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(exemption.items) { item ->
                            AcademicQueryCard(item.courseName) {
                                Text(listOf(item.courseId, item.teacher, item.department).filter(String::isNotBlank).joinToString(" · "))
                                Text("${item.credits} 学分 · ${item.hours} 学时 · ${item.assessment}", style = MaterialTheme.typography.bodyMedium)
                                item.status?.let { Text("审核状态：$it", color = MaterialTheme.colorScheme.primary) }
                                item.reason?.let { Text("申请原因：$it") }
                                item.appliedDate?.let { Text("申请日期：$it") }
                            }
                        }
                    }
                }
            }
        }
    }
}
