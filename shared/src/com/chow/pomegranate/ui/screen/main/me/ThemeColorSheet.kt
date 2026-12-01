package com.chow.pomegranate.ui.screen.main.me

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.brighter
import com.chow.pomegranate.color_preview
import com.chow.pomegranate.color_tone
import com.chow.pomegranate.color_value
import com.chow.pomegranate.darker
import com.chow.pomegranate.favorite_color
import com.chow.pomegranate.hex_color_format
import com.chow.pomegranate.hex_color_length_hint
import com.chow.pomegranate.hue
import com.chow.pomegranate.more_vivid
import com.chow.pomegranate.restore_default
import com.chow.pomegranate.saturation_and_brightness
import com.chow.pomegranate.save
import com.chow.pomegranate.saving
import com.chow.pomegranate.softer
import com.chow.pomegranate.ui.component.PomTextField
import com.chow.pomegranate.ui.theme.DEFAULT_PRIMARY_COLOR
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

private val hueColors = (0..6).map { Color.hsv(it * 60f, 1f, 1f) }

/** 颜色草稿只在保存后应用；矩形选色区负责深浅，Material 滑杆负责色相。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThemeColorSheet(
    selected: Color?, saving: Boolean, onColorChange: (Color) -> Unit,
    onSave: () -> Unit, onReset: () -> Unit,
) {
    val initial = remember { (selected ?: DEFAULT_PRIMARY_COLOR).pickerHsv() }
    var hue by rememberSaveable { mutableFloatStateOf(initial.hue) }
    var saturation by rememberSaveable { mutableFloatStateOf(initial.saturation) }
    var brightness by rememberSaveable { mutableFloatStateOf(initial.brightness) }
    var alpha by rememberSaveable { mutableFloatStateOf(selected?.alpha ?: 1f) }
    var input by rememberSaveable {
        mutableStateOf(
            (selected ?: DEFAULT_PRIMARY_COLOR).pickerCode()
        )
    }
    val color = Color.hsv(hue, saturation, brightness, alpha)
    val colorPreview = stringResource(Res.string.color_preview)
    val hueLabel = stringResource(Res.string.hue)
    val valid = input.length in setOf(6, 8) && input.toColor() != null
    fun pick(picked: Color, updateInput: Boolean = true) {
        val hsv = picked.pickerHsv()
        hue = hsv.hue; saturation = hsv.saturation; brightness = hsv.brightness; alpha =
            picked.alpha
        if (updateInput) input = picked.pickerCode()
        onColorChange(picked)
    }

    fun pickHsv(h: Float, s: Float, v: Float) {
        hue = h; saturation = s; brightness = v
        val picked = Color.hsv(h, s, v, alpha)
        input = picked.pickerCode()
        onColorChange(picked)
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                stringResource(Res.string.favorite_color),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge
            )
            Surface(
                Modifier.size(44.dp).semantics { contentDescription = colorPreview },
                shape = MaterialTheme.shapes.medium,
                color = color,
                border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {}
        }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SaturationBrightnessPicker(
                hue, saturation, brightness, enabled = !saving,
                onChange = { s, v -> pickHsv(hue, s, v) })
            Slider(
                value = hue,
                onValueChange = { pickHsv(it, saturation, brightness) },
                valueRange = 0f..360f,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = hueLabel },
                track = {
                    Box(
                        Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
                            .background(Brush.horizontalGradient(hueColors))
                    )
                })
            PomTextField(
                input,
                { value ->
                    input = value.removePrefix("#")
                        .filter { it.isDigit() || it.uppercaseChar() in 'A'..'F' }.take(8)
                        .uppercase()
                    if (input.length in setOf(6, 8)) input.toColor()
                        ?.let { pick(it, updateInput = false) }
                },
                label = stringResource(Res.string.color_value),
                placeholder = stringResource(Res.string.hex_color_format),
                enabled = !saving,
                isError = !valid,
                supportingText = if (valid) null else stringResource(Res.string.hex_color_length_hint),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done
                )
            )
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(onClick = {
                val hsv = DEFAULT_PRIMARY_COLOR.pickerHsv()
                hue = hsv.hue; saturation = hsv.saturation; brightness = hsv.brightness; alpha = 1f
                input = DEFAULT_PRIMARY_COLOR.pickerCode(); onReset()
            }, enabled = !saving) { Text(stringResource(Res.string.restore_default)) }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onSave, enabled = !saving && valid) {
                Text(
                    if (saving) stringResource(
                        Res.string.saving
                    ) else stringResource(Res.string.save)
                )
            }
        }
    }
}

private fun Color.pickerCode(): String =
    toHexString().uppercase().let { if (alpha == 1f) it.takeLast(6) else it }

@Composable
private fun SaturationBrightnessPicker(
    hue: Float,
    saturation: Float,
    brightness: Float,
    enabled: Boolean,
    onChange: (Float, Float) -> Unit
) {
    val currentOnChange by rememberUpdatedState(onChange)
    val hueColor = Color.hsv(hue, 1f, 1f)
    val colorTone = stringResource(Res.string.color_tone)
    val description = stringResource(
        Res.string.saturation_and_brightness,
        (saturation * 100).roundToInt(),
        (brightness * 100).roundToInt()
    )
    val vivid = stringResource(Res.string.more_vivid)
    val softer = stringResource(Res.string.softer)
    val brighter = stringResource(Res.string.brighter)
    val darker = stringResource(Res.string.darker)
    Canvas(
        Modifier.fillMaxWidth().height(168.dp).clip(MaterialTheme.shapes.medium)
            .semantics {
                contentDescription = colorTone
                stateDescription = description
                if (enabled) customActions = listOf(
                    CustomAccessibilityAction(vivid) {
                        onChange(
                            (saturation + .05f).coerceAtMost(1f),
                            brightness
                        ); true
                    },
                    CustomAccessibilityAction(softer) {
                        onChange(
                            (saturation - .05f).coerceAtLeast(
                                0f
                            ), brightness
                        ); true
                    },
                    CustomAccessibilityAction(brighter) {
                        onChange(
                            saturation,
                            (brightness + .05f).coerceAtMost(1f)
                        ); true
                    },
                    CustomAccessibilityAction(darker) {
                        onChange(
                            saturation,
                            (brightness - .05f).coerceAtLeast(0f)
                        ); true
                    },
                )
            }
            .onKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) false else when (event.key) {
                    Key.DirectionRight -> {
                        onChange((saturation + .02f).coerceAtMost(1f), brightness); true
                    }

                    Key.DirectionLeft -> {
                        onChange((saturation - .02f).coerceAtLeast(0f), brightness); true
                    }

                    Key.DirectionUp -> {
                        onChange(saturation, (brightness + .02f).coerceAtMost(1f)); true
                    }

                    Key.DirectionDown -> {
                        onChange(saturation, (brightness - .02f).coerceAtLeast(0f)); true
                    }

                    else -> false
                }
            }.focusable(enabled)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val inset = 12.dp.toPx()
                fun pickAt(position: Offset) {
                    val (s, v) = colorPoint(
                        position.x,
                        position.y,
                        size.width.toFloat(),
                        size.height.toFloat(),
                        inset
                    )
                    currentOnChange(s, v)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume(); pickAt(down.position)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.firstOrNull { it.id == down.id }
                            ?.let { change -> change.consume(); pickAt(change.position) }
                    } while (event.changes.any { it.pressed })
                }
            }) {
        val inset = 12.dp.toPx()
        drawRect(
            Brush.horizontalGradient(
                listOf(Color.White, hueColor),
                startX = inset,
                endX = size.width - inset
            )
        )
        drawRect(
            Brush.verticalGradient(
                listOf(Color.Transparent, Color.Black),
                startY = inset,
                endY = size.height - inset
            )
        )
        val point = Offset(
            inset + saturation * (size.width - 2 * inset),
            inset + (1f - brightness) * (size.height - 2 * inset)
        )
        drawCircle(Color.Black.copy(alpha = .6f), 9.dp.toPx(), point, style = Stroke(2.dp.toPx()))
        drawCircle(Color.White, 8.dp.toPx(), point, style = Stroke(2.dp.toPx()))
    }
}
