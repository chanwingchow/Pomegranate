package com.chow.pomegranate.ui.screen.campusmap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.campus_map_attribution
import com.chow.pomegranate.campus_map_nearby_places
import com.chow.pomegranate.campus_map_north
import com.chow.pomegranate.campus_map_reset
import com.chow.pomegranate.campus_map_scale
import com.chow.pomegranate.campus_map_zoom_in
import com.chow.pomegranate.campus_map_zoom_out
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

private val mapControlSize = 36.dp
private val markerHitSize = 36.dp
private val mapLabelShape = RoundedCornerShape(6.dp)

@Stable
internal class CampusMapCamera(center: Offset, zoom: Float?) {
    var center by mutableStateOf(center)
    // A null zoom keeps the requested location in focus while the keyboard closes.
    var zoom by mutableStateOf(zoom)

    companion object {
        val Saver = listSaver<CampusMapCamera, Float>(
            save = { listOfNotNull(it.center.x, it.center.y, it.zoom) },
            restore = { CampusMapCamera(Offset(it[0], it[1]), it.getOrNull(2)) },
        )
    }
}

@Composable
internal fun rememberCampusMapCamera(map: CampusMap, focus: CampusPlace?): CampusMapCamera =
    rememberSaveable(saver = CampusMapCamera.Saver) { initialMapCamera(map, focus) }

internal fun initialMapCamera(map: CampusMap, focus: CampusPlace?): CampusMapCamera {
    val (left, top, right, bottom) = map.extent
    val center = focus?.position?.let { (x, y) -> Offset(x, y) }
        ?: Offset((left + right) / 2, (top + bottom) / 2)
    return CampusMapCamera(center, if (focus == null) 1f else null)
}

internal fun CampusMapCamera.focusZoom(map: CampusMap, fit: Float, density: Float): Float {
    // Ignore co-located places (e.g. a library and its restroom) that cannot split at any zoom.
    val nearest = map.places.minOf { place ->
        val (x, y) = place.position
        (Offset(x, y) - center).getDistance().takeIf { it > 0f } ?: Float.POSITIVE_INFINITY
    }
    val spacing = markerHitSize.value + 8f
    val targetScale = maxOf(1.5f, spacing / nearest) * density
    return (targetScale / fit).coerceIn(1f, maxMapZoom(fit, density))
}

@Composable
internal fun CampusMapViewport(
    map: CampusMap,
    places: List<CampusPlace>,
    selected: CampusPlace?,
    camera: CampusMapCamera,
    filter: PlaceGroup,
    onSelect: (CampusPlace) -> Unit,
    onSelectGroup: (List<CampusPlace>) -> Unit,
    onAttributionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val paths = map.layerPaths
    val selectedPath = remember(selected?.footprint) {
        selected?.footprint?.let { PathParser().parsePathString(it).toPath() }
    }
    val (left, top, right, bottom) = map.extent
    val overview = Offset((left + right) / 2, (top + bottom) / 2)
    val colors = MaterialTheme.colorScheme
    val mapColors = if (colors.surface.luminance() < .5f) darkMapColors else lightMapColors
    val shape = MaterialTheme.shapes.large

    BoxWithConstraints(
        modifier.clip(shape).background(mapColors.background)
            .border(1.dp, colors.outlineVariant, shape)
    ) {
        val density = LocalDensity.current
        val width = with(density) { maxWidth.toPx() }
        val height = with(density) { maxHeight.toPx() }
        val inset = with(density) { 28.dp.toPx() }
        val fit = minOf((width - inset) / (right - left), (height - inset) / (bottom - top))
            .coerceAtLeast(.01f)
        val maxZoom = maxMapZoom(fit, density.density)
        val zoom = camera.zoom?.coerceAtMost(maxZoom) ?: remember(camera, map, fit, density) {
            camera.focusZoom(map, fit, density.density)
        }
        val scale = fit * zoom
        val origin = Offset(width / 2, height / 2) - camera.center * scale
        val horizontalControls = maxHeight < 220.dp && maxWidth >= 210.dp
        val controlsAlignment = if (horizontalControls) Alignment.TopStart else Alignment.BottomEnd
        val controlWidth = if (horizontalControls) mapControlSize * 3 else mapControlSize
        val controlHeight = if (horizontalControls) mapControlSize else mapControlSize * 3
        val labelMaxWidth = (maxWidth * .37f).coerceIn(100.dp, 168.dp)
        val onTransform by rememberUpdatedState<(Offset, Float, Offset) -> Unit> { centroid, zoomChange, panChange ->
            val previousZoom = camera.zoom?.coerceAtMost(maxZoom) ?: zoom
            val previousScale = fit * previousZoom
            val newZoom = (previousZoom * zoomChange).coerceIn(1f, maxZoom)
            val newScale = fit * newZoom
            val anchor = if (centroid.isSpecified) centroid - Offset(width / 2, height / 2) else Offset.Zero
            val shift = anchor * (1f / previousScale - 1f / newScale) - panChange / newScale
            camera.center = Offset(
                (camera.center.x + shift.x).coerceIn(left, right),
                (camera.center.y + shift.y).coerceIn(top, bottom),
            )
            camera.zoom = newZoom
        }

        Box(Modifier.matchParentSize().handleMapTransform { centroid, zoomChange, panChange ->
            onTransform(centroid, zoomChange, panChange)
        }) {
            Canvas(
                Modifier.matchParentSize().pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { center -> onTransform(center, 1.65f, Offset.Zero) })
                },
            ) {
                withTransform({
                    translate(origin.x, origin.y)
                    scale(scale, scale, pivot = Offset.Zero)
                }) {
                    for ((layer, path) in paths) {
                        when (layer) {
                            "campus" -> drawPath(path, mapColors.campus)
                            "green" -> drawPath(path, mapColors.green)
                            "water" -> drawPath(path, mapColors.water)
                            "pitch" -> drawPath(path, mapColors.pitch)
                            "buildings", "dormBuildings" -> {
                                val housing = layer == "dormBuildings" && filter == PlaceGroup.Housing
                                val fill = if (housing) mapColors.housingFill else mapColors.building
                                val outline = if (housing) mapColors.housingPin else mapColors.buildingOutline
                                drawPath(path, fill)
                                drawPath(path, outline, style = Stroke(.45.dp.toPx() / scale))
                            }
                            "roads", "drives" -> {
                                val roadWidth = if (layer == "roads") 3.5.dp else 2.2.dp
                                drawPath(path, mapColors.road, style = Stroke(
                                    width = roadWidth.toPx() / scale,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ))
                            }
                            "walk" -> drawPath(
                                path, mapColors.walk, style = Stroke(.8.dp.toPx() / scale)
                            )
                        }
                    }
                    paths.firstOrNull()?.second?.let { outline ->
                        drawPath(outline, mapColors.boundary, style = Stroke(.9.dp.toPx() / scale))
                    }
                    selectedPath?.let { path ->
                        drawPath(path, colors.primaryContainer)
                        drawPath(path, colors.primary, style = Stroke(2.dp.toPx() / scale))
                    }
                }
            }

            val selectedId = selected?.id
            val markers = remember(places, selectedId, scale, density) {
                layoutMapMarkers(places, selectedId, scale, with(density) { markerHitSize.toPx() })
            }
            val meters = mapScaleMeters(scale / density.density)
            val labelStyle = MaterialTheme.typography.labelSmall
            val textMeasurer = rememberTextMeasurer(cacheSize = 96)
            val labelText = remember(markers, density, textMeasurer, labelStyle, labelMaxWidth) {
                val constraints = Constraints(maxWidth = with(density) { labelMaxWidth.roundToPx() })
                markers.associate { marker ->
                    val place = marker.anchor
                    place.id to textMeasurer.measure(
                        text = place.name,
                        style = labelStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = constraints,
                    )
                }
            }
            val north = stringResource(Res.string.campus_map_north)
            val attribution = stringResource(Res.string.campus_map_attribution)
            val scaleLabel = stringResource(Res.string.campus_map_scale, meters)
            val northStyle = MaterialTheme.typography.labelMedium
            val controls = with(density) {
                val compass = textMeasurer.measure(north, style = northStyle).size
                val credits = textMeasurer.measure(attribution, style = labelStyle).size
                val scaleText = textMeasurer.measure(scaleLabel, style = labelStyle).size
                val footerLeft = 8.dp.toPx()
                val footerBottom = height - 8.dp.toPx()
                val creditsTop = footerBottom - credits.height - 6.dp.toPx()
                val scaleBottom = creditsTop - 4.dp.toPx()
                val controlLeft = if (horizontalControls) 8.dp.toPx() else width - controlWidth.toPx() - 8.dp.toPx()
                val controlTop = if (horizontalControls) 8.dp.toPx() else height - controlHeight.toPx() - 8.dp.toPx()
                listOf(
                    Rect(
                        controlLeft, controlTop, controlLeft + controlWidth.toPx(), controlTop + controlHeight.toPx(),
                    ),
                    Rect(width - 12.dp.toPx() - compass.width, 12.dp.toPx(), width - 12.dp.toPx(), 12.dp.toPx() + compass.height),
                    Rect(footerLeft, creditsTop, footerLeft + credits.width + 10.dp.toPx(), footerBottom),
                    Rect(
                        footerLeft, scaleBottom - scaleText.height - 11.dp.toPx(),
                        footerLeft + maxOf(meters * scale, scaleText.width.toFloat()) + 10.dp.toPx(), scaleBottom,
                    ),
                )
            }
            fun fitsOnMap(bounds: Rect): Boolean =
                bounds.left >= 0 && bounds.top >= 0 && bounds.right <= width && bounds.bottom <= height &&
                    controls.none { it.overlaps(bounds) }

            val hitRadius = with(density) { markerHitSize.toPx() / 2 }
            val labelPadding = with(density) { IntOffset(4.dp.roundToPx(), 2.dp.roundToPx()) }
            val visible = markers.filter { marker ->
                fitsOnMap(Rect(marker.point + origin, hitRadius))
            }
            val labels = remember(visible, density, labelText, selectedId, origin, controls, width, height) {
                with(density) {
                    layoutMapLabels(
                        visible,
                        fits = { fitsOnMap(it.translate(origin)) },
                        gap = 3.dp.toPx(),
                        markerRadius = { if (it.grouped) hitRadius else markerSize(it.anchor.id == selectedId).toPx() / 2 },
                    ) { marker ->
                        val textSize = labelText.getValue(marker.anchor.id).size
                        Size(textSize.width + 8.dp.toPx(), textSize.height + 4.dp.toPx())
                    }
                }
            }

            labels.forEach { (marker, mapBounds) ->
                val bounds = mapBounds.translate(origin)
                val place = marker.anchor
                val active = place.id == selectedId
                val text = labelText.getValue(place.id)
                val background = if (active) colors.primaryContainer else colors.surface
                val foreground = if (active) colors.onPrimaryContainer else colors.onSurface
                val labelSize = with(density) {
                    DpSize(
                        (text.size.width + labelPadding.x * 2).toDp(),
                        (text.size.height + labelPadding.y * 2).toDp(),
                    )
                }
                // Selection reorders labels. Keep the press indication with its place.
                key(place.id) {
                    Box(
                        Modifier.offset {
                            IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt())
                        }.size(labelSize)
                            .clip(mapLabelShape)
                            .drawBehind {
                                drawRect(background)
                                drawText(
                                    text,
                                    color = foreground,
                                    topLeft = Offset(labelPadding.x.toFloat(), labelPadding.y.toFloat()),
                                )
                            }
                            .clickable(role = Role.Button) { onSelect(place) }
                            .clearAndSetSemantics {},
                    )
                }
            }
            visible.forEach { marker ->
                val place = marker.anchor
                key(place.id) {
                    val point = marker.point + origin
                    val active = place.id == selectedId
                    val grouped = marker.grouped
                    val group = marker.displayGroup(filter)
                    val tint = when {
                        active -> colors.primary
                        !grouped && place.category == "图书馆" -> mapColors.libraryPin
                        else -> when (group) {
                            PlaceGroup.Housing -> mapColors.housingPin
                            PlaceGroup.Dining -> mapColors.diningPin
                            PlaceGroup.Delivery -> mapColors.deliveryPin
                            PlaceGroup.Restrooms, PlaceGroup.Services -> mapColors.servicesPin
                            PlaceGroup.Sports -> mapColors.sportsPin
                            PlaceGroup.Transport -> mapColors.transportPin
                            else -> colors.primary
                        }
                    }
                    MapPlaceMarker(
                        place = place,
                        group = group,
                        count = marker.places.size,
                        name = if (grouped) stringResource(Res.string.campus_map_nearby_places, marker.places.size) else place.name,
                        tint = tint,
                        selected = active,
                        onClick = { if (grouped) onSelectGroup(marker.places) else onSelect(place) },
                        modifier = Modifier.offset {
                            IntOffset((point.x - hitRadius).roundToInt(), (point.y - hitRadius).roundToInt())
                        },
                    )
                }
            }

            Text(
                north,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                style = northStyle,
            )
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(shape = MaterialTheme.shapes.small) {
                    Column(Modifier.padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.width(with(density) { (meters * scale).toDp() }).height(1.dp)
                                .background(colors.onSurface),
                        )
                        Text(scaleLabel, style = labelStyle)
                    }
                }
                Surface(shape = MaterialTheme.shapes.small) {
                    Text(
                        attribution,
                        modifier = Modifier.clickable(role = Role.Button, onClick = onAttributionClick)
                            .padding(horizontal = 5.dp, vertical = 3.dp),
                        style = labelStyle,
                    )
                }
            }
            Surface(
                Modifier.align(controlsAlignment).padding(8.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                val controls: @Composable () -> Unit = {
                    IconButton(
                        modifier = Modifier.size(mapControlSize),
                        onClick = { camera.zoom = (zoom * 1.35f).coerceAtMost(maxZoom) },
                        enabled = zoom < maxZoom,
                    ) {
                        Icon(Icons.Rounded.Add, stringResource(Res.string.campus_map_zoom_in), Modifier.size(19.dp))
                    }
                    IconButton(
                        modifier = Modifier.size(mapControlSize),
                        onClick = { camera.zoom = (zoom / 1.35f).coerceAtLeast(1f) },
                        enabled = zoom > 1f,
                    ) {
                        Icon(Icons.Rounded.Remove, stringResource(Res.string.campus_map_zoom_out), Modifier.size(19.dp))
                    }
                    IconButton(modifier = Modifier.size(mapControlSize), onClick = {
                        camera.zoom = 1f
                        camera.center = overview
                    }) {
                        Icon(Icons.Rounded.CenterFocusStrong, stringResource(Res.string.campus_map_reset), Modifier.size(19.dp))
                    }
                }
                if (horizontalControls) Row { controls() } else Column { controls() }
            }
        }
    }
}

private fun Modifier.handleMapTransform(onTransform: (Offset, Float, Offset) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        // Inspect changes before the child marker or map control interprets them as taps.
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var transforming = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressedCount = event.changes.count { it.pressed }
            val first = event.changes.firstOrNull { it.id == down.id && it.pressed }
            val dragged = first != null && (first.position - down.position).getDistance() > viewConfiguration.touchSlop
            transforming = transforming || pressedCount >= 2 || dragged
            if (transforming) {
                if (pressedCount > 0) {
                    onTransform(event.calculateCentroid(useCurrent = false), event.calculateZoom(), event.calculatePan())
                }
                event.changes.forEach { it.consume() }
            }
        } while (pressedCount > 0)
    }
}

private data class MapColors(
    val background: Color,
    val campus: Color,
    val water: Color,
    val green: Color,
    val pitch: Color,
    val road: Color,
    val walk: Color,
    val boundary: Color,
    val building: Color,
    val buildingOutline: Color,
    val housingFill: Color,
    val housingPin: Color,
    val diningPin: Color,
    val deliveryPin: Color,
    val libraryPin: Color,
    val servicesPin: Color,
    val sportsPin: Color,
    val transportPin: Color,
)

private val lightMapColors = MapColors(
    background = Color(0xFFECEEE9),
    campus = Color(0xFFF5F5E9),
    water = Color(0xFFC2DFE6),
    green = Color(0xFFD7E4CD),
    pitch = Color(0xFFC6D8B4),
    road = Color(0xFFFBFBF7),
    walk = Color(0xFFC8C6B7),
    boundary = Color(0xFF969D89),
    building = Color(0xFFD5D6C6),
    buildingOutline = Color(0xFFC4C5B3),
    housingFill = Color(0xFFDDD5EA),
    housingPin = Color(0xFF6750A4),
    diningPin = Color(0xFF94501B),
    deliveryPin = Color(0xFFA73146),
    libraryPin = Color(0xFF18715F),
    servicesPin = Color(0xFF32627A),
    sportsPin = Color(0xFF3A644A),
    transportPin = Color(0xFF5C604E),
)

private val darkMapColors = MapColors(
    background = Color(0xFF222A2B),
    campus = Color(0xFF303630),
    water = Color(0xFF264A56),
    green = Color(0xFF3B5143),
    pitch = Color(0xFF4C654C),
    road = Color(0xFF50584E),
    walk = Color(0xFF747A70),
    boundary = Color(0xFF88947B),
    building = Color(0xFF54594E),
    buildingOutline = Color(0xFF63695C),
    housingFill = Color(0xFF554A65),
    housingPin = Color(0xFFD7BAFF),
    diningPin = Color(0xFFFFB875),
    deliveryPin = Color(0xFFFF9DAC),
    libraryPin = Color(0xFF93D7C5),
    servicesPin = Color(0xFFA4D8F5),
    sportsPin = Color(0xFFAFD7A6),
    transportPin = Color(0xFFDADDC3),
)

@Composable
private fun MapPlaceMarker(
    place: CampusPlace,
    group: PlaceGroup,
    count: Int,
    name: String,
    tint: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val symbol = if (count == 1) place.deliveryIcon else null
    val outline = MaterialTheme.colorScheme.surface
    Box(
        modifier.size(markerHitSize)
            .drawBehind {
                val radius = markerSize(selected, count > 1).toPx() / 2
                drawCircle(outline, radius)
                drawCircle(tint, radius - 1.5.dp.toPx())
                if (symbol != null) {
                    val ring = if (selected) 4.dp else 2.5.dp
                    drawCircle(Color.White, radius - ring.toPx())
                }
            }
            .semantics { contentDescription = name }
            .selectable(selected, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val foreground = if (tint.luminance() > .179f) Color.Black else Color.White
        if (count > 1) {
            Icon(
                if (group == PlaceGroup.All) Icons.Rounded.Layers else group.icon,
                contentDescription = null,
                modifier = Modifier.offset(x = (-1).dp, y = 1.dp).size(16.dp),
                tint = foreground,
            )
            Box(
                Modifier.align(Alignment.TopEnd).size(16.dp)
                    .background(Color(0xFF283143), CircleShape)
                    .border(1.dp, Color.White, CircleShape)
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = count.toString(),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    fontSize = with(LocalDensity.current) { (if (count < 10) 10.dp else 9.dp).toSp() },
                    lineHeight = with(LocalDensity.current) { 12.dp.toSp() },
                    maxLines = 1,
                )
            }
        } else if (symbol != null) {
            Icon(symbol, null, Modifier.size(if (selected) 18.dp else 16.dp), tint = Color.Unspecified)
        } else {
            Icon(
                place.icon,
                contentDescription = null,
                modifier = Modifier.size(if (selected) 18.dp else 14.dp),
                tint = foreground,
            )
        }
    }
}

private fun markerSize(selected: Boolean, grouped: Boolean = false) = when {
    selected -> 30.dp
    grouped -> 28.dp
    else -> 24.dp
}
