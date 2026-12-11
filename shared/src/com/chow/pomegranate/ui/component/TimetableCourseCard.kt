package com.chow.pomegranate.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chow.pomegranate.Res
import com.chow.pomegranate.audit_course_badge
import com.chow.pomegranate.overlapping_audit_course
import com.chow.pomegranate.course_outside_selected_week
import com.chow.pomegranate.overlapping_courses_hint
import org.jetbrains.compose.resources.stringResource

/** 首页和选课总表共用课程配色、圆角及名称/地点层级。 */
@Composable
internal fun TimetableCourseCard(
    name: String,
    classroom: String?,
    modifier: Modifier = Modifier,
    teacher: String? = null,
    colorKey: String = name,
    wide: Boolean = false,
    selected: Boolean = false,
    otherWeek: Boolean = false,
    count: Int = 1,
    compactMetadata: Boolean = false,
    compactWeek: Boolean = false,
    nameOverride: String? = null,
    classroomOverride: String? = null,
    colorOverride: Color? = null,
    isAudited: Boolean = false,
    hasOverlappingAudit: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val displayName = courseNameText(name, nameOverride)
    val displayRoom = classroomOverride ?: classroom?.let { room ->
        if (compactWeek) LocalClassroomReplacements.current.formatForTimetable(room, ::compactTimetableClassroom)
        else classroomText(room)
    }
    val color = colorOverride ?: when ((colorKey.hashCode() and Int.MAX_VALUE) % 3) {
        0 -> colors.primaryContainer
        1 -> colors.tertiaryContainer
        else -> colors.secondaryContainer
    }
    val shape = MaterialTheme.shapes.medium
    val containerColor = when {
        otherWeek -> colors.surfaceContainerLow
        isAudited -> mutedAuditCardColor(color, colors.surface)
        else -> color
    }
    val darkTheme = colors.surface.luminance() < .5f
    val description = listOfNotNull(
        stringResource(Res.string.course_outside_selected_week).takeIf { otherWeek },
        stringResource(Res.string.overlapping_courses_hint, count).takeIf { count > 1 },
        stringResource(Res.string.overlapping_audit_course).takeIf { hasOverlappingAudit },
    ).joinToString(", ")
    Box(modifier.semantics(mergeDescendants = true) { stateDescription = description }) {
        // 叠层只在卡片外缘画提示，不占名称或教室的布局空间。
        for (layer in minOf(count - 1, 2) downTo 1) {
            val shift = (layer + 1).dp
            val layerColor = if (darkTheme) lerp(containerColor, colors.onSurface, .12f) else containerColor
            val layerOutline = if (darkTheme) colors.outline else colors.outlineVariant
            Box(
                Modifier.matchParentSize().offset(x = shift, y = -shift)
                    .background(layerColor, shape).border(1.dp, layerOutline, shape)
            )
        }
        Surface(
            onClick = onClick, modifier = Modifier.fillMaxSize(), shape = shape,
            color = containerColor,
            contentColor = if (otherWeek) colors.onSurfaceVariant else colors.onSurface,
            border = if (selected) BorderStroke(1.5.dp, colors.primary) else null
        ) {
            // Draw on the actual surface, inside its minimum touch target, so narrow phone tiles align too.
            BoxWithConstraints(Modifier.fillMaxSize().then(if (otherWeek) Modifier.drawWithCache {
                val strokeWidth = 1.dp.toPx()
                val inset = strokeWidth / 2
                val outline = shape.createOutline(
                    Size(
                        (size.width - strokeWidth).coerceAtLeast(0f),
                        (size.height - strokeWidth).coerceAtLeast(0f)
                    ),
                    layoutDirection, this,
                )
                val stroke = Stroke(
                    width = strokeWidth,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                )
                onDrawWithContent {
                    drawContent()
                    translate(inset, inset) { drawOutline(outline, colors.outline, style = stroke) }
                }
            } else Modifier)) {
                val compactWide = wide && maxHeight < 104.dp
                val smallCell = compactMetadata && maxWidth < 40.dp
                val showRoom = !compactMetadata || maxHeight >= 64.dp
                val horizontalPadding = if (wide) 8.dp else if (compactWeek || compactMetadata) 2.dp else 4.dp
                val verticalPadding = if (wide) 8.dp else if (compactMetadata) 2.dp else 4.dp
                val spacing = if (compactWeek) 6.dp else 4.dp
                val typography = MaterialTheme.typography
                val compactText = typography.labelSmall.copy(lineHeight = 13.sp, letterSpacing = 0.sp)
                val nameStyle = when {
                    wide -> typography.titleSmall
                    compactWeek -> compactText
                    smallCell -> typography.labelSmall
                    else -> typography.bodySmall
                }
                val roomStyle = when {
                    wide -> typography.bodySmall
                    compactWeek -> compactText.copy(fontWeight = FontWeight.Normal)
                    else -> typography.labelSmall
                }
                val density = LocalDensity.current
                val showAuditBadge = isAudited || hasOverlappingAudit
                val textAlign = if (compactWeek) TextAlign.Center else TextAlign.Start
                val nameLineHeight = with(density) { nameStyle.lineHeight.toDp() }
                val roomLines = if (compactWeek) {
                    // 留出两行给课名，教室可用剩余行数显示楼栋和门牌号。
                    val roomHeight = maxHeight - verticalPadding * 2 - spacing - nameLineHeight * 2
                    val roomLineHeight = with(density) { roomStyle.lineHeight.toDp() }
                    (roomHeight / roomLineHeight).toInt().coerceIn(1, 4)
                } else 2
                Column(
                    Modifier.fillMaxSize().padding(horizontal = horizontalPadding, vertical = verticalPadding),
                    verticalArrangement = Arrangement.spacedBy(
                        spacing,
                        if (compactWeek) Alignment.CenterVertically else Alignment.Top,
                    )
                ) {
                    BoxWithConstraints(Modifier.weight(1f, fill = !compactWeek)) {
                        val lines = (maxHeight / nameLineHeight).toInt()
                            .coerceIn(1, if (wide) 3 else 4)
                        Text(
                            displayName,
                            modifier = Modifier.fillMaxWidth(),
                            style = nameStyle,
                            textAlign = textAlign,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = lines,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    displayRoom?.takeIf { showRoom && it.isNotBlank() }?.let {
                        Text(
                            it,
                            modifier = Modifier.fillMaxWidth(),
                            style = roomStyle,
                            textAlign = textAlign,
                            maxLines = roomLines,
                            overflow = TextOverflow.Ellipsis,
                            color = colors.onSurfaceVariant
                        )
                    }
                    if (wide && !compactWide) teacher?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (showAuditBadge) {
                    TimetableAuditBadge(Modifier.align(Alignment.TopEnd))
                }
            }
        }
    }
}

internal fun mutedAuditCardColor(base: Color, surface: Color): Color = lerp(base, surface, .35f)

@Composable
internal fun TimetableAuditBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Text(
            stringResource(Res.string.audit_course_badge),
            Modifier.padding(start = 3.dp, end = 4.dp, top = 2.dp, bottom = 1.dp),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.5.sp, lineHeight = 10.5.sp, letterSpacing = 0.sp,
            ),
            maxLines = 1,
        )
    }
}

// 单独排教室号。教务系统把楼栋代码写在括号里时，门牌号仍在括号之后。
private val buildingAndRoom = Regex(
    """^([\u4e00-\u9fff]+[楼樓教]|北[二三四五2345])[ \u3000]*""" +
        """(?:(?:\([A-Z]{2,4}\d{0,2}\)|（[A-Z]{2,4}\d{0,2}）)[ \u3000]*)?([A-Za-z]*\d.*)$"""
)

internal fun compactTimetableClassroom(value: String): String {
    val match = buildingAndRoom.matchEntire(value) ?: return value
    val (_, building, room) = match.groupValues
    return "$building\n$room"
}
