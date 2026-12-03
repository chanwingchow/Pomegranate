package com.chow.pomegranate.ui.screen.campusmap

import com.chow.pomegranate.service.foundation.Campus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

class CampusMapDataTest {
    @Test
    fun matchesTeachingBuildingAliasesAndRoomFromLocation() = runTest {
        val maps = loadCampusMaps()
        val match = assertNotNull(
            maps.searchPlaces("广东财经大学广州校区 北３ ３０２室", campus = Campus.Canton, matchLocation = true)
                .uniqueLocation()
        )

        assertEquals(Campus.Canton, match.campus)
        assertEquals("尚学楼", match.place.name)
        assertEquals("302", match.room)
        assertEquals(
            "拓新楼",
            maps.searchPlaces("SS1-302", Campus.Foshan, matchLocation = true).uniqueLocation()?.place?.name
        )
    }

    @Test
    fun sameBuildingAliasNeedsCampusWhenShared() = runTest {
        val maps = loadCampusMaps()
        assertNull(maps.searchPlaces("一教302", matchLocation = true).uniqueLocation())
        assertNull(maps.searchPlaces("实验楼", matchLocation = true).uniqueLocation())

        val match = maps.searchPlaces("一教302", Campus.Foshan, matchLocation = true).uniqueLocation()
        assertEquals("励学楼", match?.place?.name)
        assertEquals("302", match?.room)
    }

    @Test
    fun recruitmentVenueOpensTheTeachingBuildingAndKeepsTheRoom() = runTest {
        val maps = loadCampusMaps()
        val match = assertNotNull(maps.searchPlaces("勤学楼 506室", matchLocation = true).uniqueLocation())
        assertEquals(Campus.Canton, match.campus)
        assertEquals("勤学楼", match.place.name)
        assertEquals("506", match.room)
    }

    @Test
    fun searchesOfflineDirectoryAndKeepsApproximatePickupLocations() = runTest {
        val maps = loadCampusMaps()
        assertEquals(154, maps.values.sumOf { it.places.size })
        assertEquals(
            "9栋",
            maps.searchPlaces("有为书院9栋", Campus.Foshan, PlaceGroup.Housing).single().place.name
        )
        val pickup = maps.searchPlaces("圆通", Campus.Foshan, PlaceGroup.Delivery).single().place
        assertEquals("妈妈驿站（一饭）", pickup.name)
        assertNotNull(pickup.hint)
    }

    @Test
    fun listsRestroomsByCampusAndKeepsIndoorDirections() = runTest {
        val maps = loadCampusMaps()
        val cantonPlaces = maps.searchPlaces("厕所", Campus.Canton, PlaceGroup.Restrooms).map { it.place }
        val cantonLibrary = cantonPlaces.single { it.name == "图书馆一楼卫生间" }
        val foshan = maps.searchPlaces("厕所", Campus.Foshan, PlaceGroup.Restrooms).map { it.place.name }.toSet()

        assertNotNull(cantonLibrary.hint)
        assertNull(cantonLibrary.footprint)
        assertEquals(
            setOf("图书馆一楼卫生间", "博学楼卫生间", "勤学楼卫生间", "实验楼卫生间"),
            cantonPlaces.map(CampusPlace::name).toSet(),
        )
        assertEquals(setOf("图书馆卫生间", "田径场旁卫生间", "笃行楼卫生间"), foshan)
        assertEquals(
            "实验楼卫生间",
            maps.searchPlaces("实验楼七楼卫生间", Campus.Canton, PlaceGroup.Restrooms).single().place.name,
        )
    }

    @Test
    fun sportsTeachingVenuesAppearInStudyAndSportsWithoutDuplicatingPlaces() = runTest {
        val maps = loadCampusMaps()
        val venues = listOf(Campus.Canton to "体育馆", Campus.Foshan to "风雨球场")
        for ((campus, name) in venues) {
            val study = maps.searchPlaces(name, campus, PlaceGroup.Study).single().place
            val sports = maps.searchPlaces(name, campus, PlaceGroup.Sports).single().place

            assertEquals(name, study.name)
            assertEquals(study, sports)
        }
    }
}
