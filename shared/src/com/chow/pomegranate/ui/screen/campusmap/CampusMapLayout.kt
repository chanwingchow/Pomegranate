package com.chow.pomegranate.ui.screen.campusmap

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size

internal data class MapMarker(val point: Offset, val places: List<CampusPlace>) {
    val anchor: CampusPlace get() = places.first()
}

internal data class MapLabel(val marker: MapMarker, val bounds: Rect)

internal fun layoutMapMarkers(
    places: List<CampusPlace>,
    selectedId: String?,
    scale: Float,
    separation: Float,
): List<MapMarker> {
    val groups = mutableListOf<Pair<Offset, MutableList<CampusPlace>>>()
    val separationSquared = separation * separation
    val ordered = places.sortedByDescending { place ->
        when {
            place.id == selectedId -> 2
            place.label -> 1
            else -> 0
        }
    }
    for (place in ordered) {
        val (x, y) = place.position
        val point = Offset(x, y) * scale
        val closest = groups.minByOrNull { (anchor, _) -> (anchor - point).getDistanceSquared() }
        if (closest != null && (closest.first - point).getDistanceSquared() < separationSquared) {
            closest.second.add(place)
        } else {
            groups.add(point to mutableListOf(place))
        }
    }
    return groups.map { (point, members) -> MapMarker(point, members) }
}

/** Positions are relative to the scaled map, so translating the viewport never rearranges labels. */
internal fun layoutMapLabels(
    markers: List<MapMarker>,
    gap: Float,
    markerRadius: (MapMarker) -> Float,
    labelSize: (MapMarker) -> Size,
): List<MapLabel> {
    val markerBounds = markers.map { Rect(it.point, markerRadius(it)) }
    return buildList {
        for (marker in markers) {
            val size = labelSize(marker)
            val (x, y) = marker.point
            val distance = markerRadius(marker) + gap
            val candidates = listOf(
                Offset(x + distance, y - size.height / 2),
                Offset(x - distance - size.width, y - size.height / 2),
                Offset(x - size.width / 2, y - distance - size.height),
                Offset(x - size.width / 2, y + distance),
            )
            val bounds = candidates.asSequence().map { Rect(it, size) }.firstOrNull { candidate ->
                markerBounds.none { it.overlaps(candidate) } &&
                    none { it.bounds.inflate(gap).overlaps(candidate) }
            }
            if (bounds != null) add(MapLabel(marker, bounds))
        }
    }
}
