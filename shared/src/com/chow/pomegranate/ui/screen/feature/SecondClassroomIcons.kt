package com.chow.pomegranate.ui.screen.feature

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.ui.graphics.vector.ImageVector
import com.chow.pomegranate.ui.component.StudyRecord

internal fun StudyRecord.secondClassroomCategoryIcon(): ImageVector? {
    val category = if (achievement != null) title else tags.firstOrNull { !it.isScore }?.text
    return category?.let(::secondClassroomCategoryIcon)
}

internal fun secondClassroomCategoryIcon(category: String): ImageVector? =
    when (category.trim().removeSuffix("模块").removeSuffix("类").trimEnd()) {
        "思想引领" -> Icons.Rounded.Verified
        "创新创业" -> Icons.Rounded.Lightbulb
        "志愿公益" -> Icons.Rounded.VolunteerActivism
        "实践实习" -> Icons.Rounded.Work
        "文体艺术" -> Icons.Rounded.Palette
        "技能培训" -> Icons.Rounded.Build
        "菁英成长" -> Icons.Rounded.WorkspacePremium
        else -> null
    }
