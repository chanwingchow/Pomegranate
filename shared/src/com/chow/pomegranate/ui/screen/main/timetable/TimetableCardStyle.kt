package com.chow.pomegranate.ui.screen.main.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.close
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.timetable_card_style_colorful
import com.chow.pomegranate.timetable_card_style_neutral
import com.chow.pomegranate.timetable_card_style_primary
import com.chow.pomegranate.timetable_card_style_theme
import com.chow.pomegranate.timetable_day_card_style
import com.chow.pomegranate.timetable_week_card_style
import org.jetbrains.compose.resources.stringResource

internal enum class TimetableCardStyle {
    Primary, Theme, Colorful, Neutral;

    fun courseColors(courses: List<TimetableCourse>, colors: ColorScheme): Map<String, Color> =
        colorsForNames(courses.map { it.name }, colors)

    fun colorsForNames(names: List<String>, colors: ColorScheme): Map<String, Color> = when (this) {
        Theme, Neutral -> emptyMap()
        Primary -> names.associateWith { colors.primaryContainer }
        Colorful -> names.distinct().sorted().mapIndexed { index, name ->
            name to colors.colorfulCourseColor(index)
        }.toMap()
    }
}

private val courseHues = listOf(211f, 149f, 29f, 282f, 178f, 348f, 56f, 248f, 108f, 6f, 195f, 315f, 78f, 265f, 132f, 330f)

private fun ColorScheme.colorfulCourseColor(index: Int): Color {
    val hue = courseHues[index % courseHues.size]
    return if (surface.luminance() < .5f) Color.hsl(hue, .48f, .22f) else Color.hsl(hue, .66f, .88f)
}

@Composable
internal fun TimetableCardStyleDialog(
    dayView: Boolean,
    selected: TimetableCardStyle,
    onSelect: (TimetableCardStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val swatchShape = MaterialTheme.shapes.extraSmall
    val title = if (dayView) Res.string.timetable_day_card_style else Res.string.timetable_week_card_style
    val styles = listOf(
        TimetableCardStyle.Primary,
        if (dayView) TimetableCardStyle.Neutral else TimetableCardStyle.Theme,
        TimetableCardStyle.Colorful,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.selectableGroup()) {
                for (style in styles) {
                    val label = when (style) {
                        TimetableCardStyle.Primary -> Res.string.timetable_card_style_primary
                        TimetableCardStyle.Theme -> Res.string.timetable_card_style_theme
                        TimetableCardStyle.Colorful -> Res.string.timetable_card_style_colorful
                        TimetableCardStyle.Neutral -> Res.string.timetable_card_style_neutral
                    }
                    val swatches = when (style) {
                        TimetableCardStyle.Primary -> List(3) { colors.primaryContainer }
                        TimetableCardStyle.Theme -> listOf(
                            colors.primaryContainer, colors.tertiaryContainer, colors.secondaryContainer
                        )
                        TimetableCardStyle.Colorful -> List(3) { colors.colorfulCourseColor(it) }
                        TimetableCardStyle.Neutral -> List(3) { colors.surfaceContainerLow }
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected == style, role = Role.RadioButton, onClick = { onSelect(style) }),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == style, onClick = null)
                        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (swatch in swatches) {
                                Box(Modifier.size(14.dp).background(swatch, swatchShape)
                                    .border(0.5.dp, colors.outlineVariant, swatchShape))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } },
    )
}
