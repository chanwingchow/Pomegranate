package com.chow.pomegranate.ui.screen.campusmap

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.chow.pomegranate.service.foundation.Campus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class CampusMapLayoutTest {
    @Test
    fun showsFirstDiningHallAndMamaPickupSeparatelyWhenZoomedIn() = runTest {
        val names = setOf("第一食堂", "妈妈驿站（一饭）")
        val places = loadCampusMaps().getValue(Campus.Foshan).places.filter { it.name in names }
        val markers = layoutMapMarkers(places, selectedId = null, scale = 5f, separation = 30f)
        assertEquals(names, markers.map { it.anchor.name }.toSet())
    }

    @Test
    fun groupsPlacesAtTheSamePositionWithoutLosingEitherPlace() {
        val selected = place("pickup", 0f, 0f)
        val places = listOf(place("canteen", 0f, 0f), selected)
        val marker = layoutMapMarkers(places, selected.id, scale = 5f, separation = 30f).single()

        assertEquals(places.toSet(), marker.places.toSet())
        assertEquals(selected, marker.anchor)
    }

    @Test
    fun labelPositionsTranslateTogetherAndAvoidEveryMarker() {
        val places = listOf(
            place("library", 0f, 0f),
            place("canteen", 43f, 0f),
            place("dorm", 92f, 32f),
        )
        val pan = Offset(25f, -45f)
        val markers = layoutMapMarkers(places, selectedId = null, scale = 1f, separation = 30f)
        val moved = layoutMapMarkers(
            places.map { place -> place.copy(position = listOf(place.position[0] + pan.x, place.position[1] + pan.y)) },
            selectedId = null,
            scale = 1f,
            separation = 30f,
        )

        val labels = layoutMapLabels(markers, gap = 3f, markerRadius = { 15f }) { Size(68f, 14f) }
        val movedLabels = layoutMapLabels(moved, gap = 3f, markerRadius = { 15f }) { Size(68f, 14f) }

        assertEquals(3, labels.size)
        assertTrue(labels.all { label -> markers.none { Rect(it.point, 15f).overlaps(label.bounds) } })
        assertEquals(labels.map { it.bounds.translate(pan) }, movedLabels.map(MapLabel::bounds))
    }

    private fun place(id: String, x: Float, y: Float) = CampusPlace(
        id = id,
        name = id,
        category = "",
        group = PlaceGroup.Landmarks,
        aliases = emptyList(),
        position = listOf(x, y),
        location = listOf(0.0, 0.0),
    )
}
