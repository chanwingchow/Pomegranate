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
    fun searchingForJdCentersItsOwnMarkerEvenOnASmallViewport() = runTest {
        val maps = loadCampusMaps()
        val map = maps.getValue(Campus.Foshan)
        val jd = maps.searchPlaces("京东", Campus.Foshan).single().place
        val camera = initialMapCamera(map, jd)
        assertEquals(Offset(jd.position[0], jd.position[1]), camera.center)
        for (density in listOf(1f, 3f)) {
            for (height in listOf(160f, 460f)) {
                val fit = minOf(332f / 1436f, (height - 28f) / 1338f) * density
                val scale = fit * camera.focusZoom(map, fit, density)
                val markers = layoutMapMarkers(map.places, jd.id, scale, separation = 36f * density)
                val target = markers.single { it.anchor == jd }
                assertEquals(listOf(jd), target.places)
                assertEquals(camera.center * scale, target.point)
            }
        }
    }

    @Test
    fun focusKeepsOnlyExactCoordinateMatchesTogether() = runTest {
        for (map in loadCampusMaps().values) {
            for (place in map.places) {
                val camera = initialMapCamera(map, place)
                val scale = 0.2f * camera.focusZoom(map, fit = 0.2f, density = 1f)
                val target = layoutMapMarkers(map.places, place.id, scale, separation = 36f).first()
                assertEquals(map.places.filter { it.position == place.position }.toSet(), target.places.toSet(), place.name)
            }
        }
    }

    @Test
    fun maximumZoomSeparatesFourthHallPickupPointsOnPhone() = runTest {
        val map = loadCampusMaps().getValue(Campus.Foshan)
        val fit = (360f - 28f) / (map.extent[2] - map.extent[0])
        val scale = fit * maxMapZoom(fit, density = 1f)
        val places = map.places.filter { "四饭快递点" in it.aliases || it.name in setOf("第四食堂", "中心花园") }
        val pickups = places.filter { it.isInGroup(PlaceGroup.Delivery) }
        val overview = layoutMapMarkers(pickups, null, fit, separation = 36f)
        assertEquals(5, overview.single().places.size)
        assertEquals(PlaceGroup.Delivery, overview.single().displayGroup(PlaceGroup.All))
        val mixed = layoutMapMarkers(places, pickups.first().id, fit, separation = 36f).single()
        assertEquals(PlaceGroup.All, mixed.displayGroup(PlaceGroup.All))
        val closer = layoutMapMarkers(pickups, null, 2f, separation = 36f)
        assertEquals(listOf(2, 3), closer.map { it.places.size }.sorted())

        val markers = layoutMapMarkers(places, null, scale, separation = 36f)
        assertEquals(7, markers.size)
        assertTrue(mapScaleMeters(scale) * scale <= 104f)

        val viewport = Rect(Offset(-268f, 120f) * scale - Offset(180f, 230f), Size(360f, 460f))
        val labels = layoutMapLabels(markers, gap = 3f, markerRadius = { 12f }, fits = {
            it.intersect(viewport) == it
        }) { Size(100f, 20f) }
        assertEquals(7, labels.size)
    }

    @Test
    fun movesLabelToTheLeftWhenTheRightSideIsBlocked() {
        val marker = MapMarker(Offset.Zero, listOf(place("pickup", 0f, 0f)))
        val labels = layoutMapLabels(listOf(marker), gap = 3f, markerRadius = { 12f }, fits = {
            it.right <= 20f
        }) { Size(80f, 20f) }
        assertTrue(labels.single().bounds.right < 0f)
    }

    @Test
    fun showsFirstDiningHallAndMamaPickupSeparatelyWhenZoomedIn() = runTest {
        val names = setOf("第一食堂", "妈妈驿站（一饭）")
        val places = loadCampusMaps().getValue(Campus.Foshan).places.filter { it.name in names }
        val markers = layoutMapMarkers(places, selectedId = null, scale = 5f, separation = 36f)
        assertEquals(names, markers.map { it.anchor.name }.toSet())
    }

    @Test
    fun groupsPlacesAtTheSamePositionWithoutLosingEitherPlace() {
        val selected = place("pickup", 0f, 0f)
        val places = listOf(place("canteen", 0f, 0f), selected)
        val marker = layoutMapMarkers(places, selected.id, scale = 5f, separation = 36f).single()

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
        val markers = layoutMapMarkers(places, selectedId = null, scale = 1f, separation = 36f)
        val moved = layoutMapMarkers(
            places.map { place -> place.copy(position = listOf(place.position[0] + pan.x, place.position[1] + pan.y)) },
            selectedId = null,
            scale = 1f,
            separation = 36f,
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
