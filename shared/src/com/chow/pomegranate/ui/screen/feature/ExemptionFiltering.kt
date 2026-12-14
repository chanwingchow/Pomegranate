package com.chow.pomegranate.ui.screen.feature

import androidx.compose.runtime.Composable
import com.chow.pomegranate.Res
import com.chow.pomegranate.exemption_approved
import com.chow.pomegranate.exemption_missing
import com.chow.pomegranate.exemption_pending
import com.chow.pomegranate.exemption_rejected
import com.chow.pomegranate.notice_filter_all
import com.chow.pomegranate.service.academic.affairs.model.ExemptionItem
import org.jetbrains.compose.resources.stringResource

// null is the "all" filter. A record without a status has its own empty key.
internal fun ExemptionItem.statusKey(): String = when (val value = status.orEmpty().trim()) {
    "审核中", "待审核", "待审", "审批中", "待审批", "審核中", "待審核" -> "审核中"
    "审核通过", "已通过", "通过", "审批通过", "審核通過", "通過" -> "审核通过"
    "未通过", "不通过", "审核未通过", "审核不通过", "审批未通过", "审批不通过",
    "驳回", "已驳回", "未通過", "審核未通過", "審核不通過" -> "未通过"
    else -> value
}

@Composable
internal fun exemptionStatusLabel(key: String?): String = when (key) {
    null -> stringResource(Res.string.notice_filter_all)
    "" -> stringResource(Res.string.exemption_missing)
    "审核中" -> stringResource(Res.string.exemption_pending)
    "审核通过" -> stringResource(Res.string.exemption_approved)
    "未通过" -> stringResource(Res.string.exemption_rejected)
    else -> key
}

internal fun List<ExemptionItem>.filterExemptions(
    query: String,
    status: String?,
    labels: Map<String, String>,
): List<ExemptionItem> {
    val keyword = query.trim()
    if (keyword.isEmpty() && status == null) return this
    return filter { item ->
        val key = item.statusKey()
        (status == null || key == status) && (keyword.isEmpty() || listOfNotNull(
            item.courseName, item.courseId, item.teacher, item.department, item.assessment,
            item.status, labels[key], item.reason, item.appliedDate?.toString(),
        ).any { it.contains(keyword, ignoreCase = true) })
    }
}
