package com.chow.pomegranate.ui.screen.campusmap

import com.chow.pomegranate.service.extracurricular.demo.MockExtracurricularActivity
import com.chow.pomegranate.service.foundation.Campus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

class CampusMapDataTest {
    @Test
    fun deliverySymbolsDistinguishPickupPointsAndMatchAcrossCampuses() = runTest {
        val maps = loadCampusMaps()
        fun symbols(campus: Campus) = maps.getValue(campus).places
            .filter { it.group == PlaceGroup.Delivery }
            .associate { it.name to it.deliveryIcon?.name }

        val foshan = symbols(Campus.Foshan)
        val canton = symbols(Campus.Canton)
        assertEquals(6, foshan.values.filterNotNull().distinct().size)
        assertEquals("SF", foshan["顺丰速运（四饭）"])
        assertEquals("ChinaPost", foshan["中国邮政（四饭）"])
        assertEquals(foshan["顺丰速运（四饭）"], canton["顺丰速运"])
        assertEquals(foshan["中国邮政（四饭）"], canton["中国邮政"])
        assertEquals("ZTO", canton["中通快递"])
        assertNull(canton.getValue("快递服务中心"))
    }

    @Test
    fun demoActivityLocationsCoverMappedAndUnmappedPlaces() = runTest {
        val maps = loadCampusMaps()
        val activities = MockExtracurricularActivity(0).activity
        val mapped = activities.getEvent(1002).location
        val unmapped = activities.getEvent(1001).location

        val match = assertNotNull(maps.searchPlaces(mapped, campusInLocation(mapped), matchLocation = true).uniqueLocation())
        assertEquals(Campus.Canton, match.campus)
        assertEquals("勤学楼", match.place.name)
        assertEquals("506", match.room)
        assertEquals(emptyList(), maps.searchPlaces(unmapped, matchLocation = true))
    }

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
    fun searchesOfflineDirectoryAndDistinguishesFoshanPickupLocations() = runTest {
        val maps = loadCampusMaps()
        assertEquals(
            "有为书院9栋",
            maps.searchPlaces("有为书院9栋", Campus.Foshan, PlaceGroup.Housing).single().place.name
        )
        val fourthHall = mapOf(
            "菜鸟" to "菜鸟驿站（四饭）",
            "京东" to "京东驿站（四饭）",
            "多多买菜" to "拼多多驿站（四饭）",
            "EMS" to "中国邮政（四饭）",
            "顺丰" to "顺丰速运（四饭）",
        )
        val matches = maps.searchPlaces("四饭快递点", Campus.Foshan, PlaceGroup.Delivery)
        assertEquals(fourthHall.values.toSet(), matches.map { it.place.name }.toSet())
        for ((alias, name) in fourthHall) {
            assertEquals(name, maps.searchPlaces(alias, Campus.Foshan, PlaceGroup.Delivery).single().place.name, alias)
        }
        assertEquals(emptyList(), maps.searchPlaces("快递服务中心", Campus.Foshan))
        val pickup = maps.searchPlaces("圆通", Campus.Foshan, PlaceGroup.Delivery).single().place
        assertEquals("妈妈驿站（一饭）", pickup.name)
        assertNotNull(pickup.hint)
    }

    @Test
    fun findsAllDormsInEachFoshanHousingArea() = runTest {
        val maps = loadCampusMaps()
        val communities = mapOf(
            "杏园" to (1..3).toList(),
            "桂园" to (4..6).toList(),
            "李园" to listOf(7, 8, 13, 14, 15),
            "有为书院" to listOf(9, 22),
            "桃园" to (10..12).toList(),
            "紫园" to (16..18).toList(),
            "竹园" to (19..21).toList(),
        )

        for ((community, buildings) in communities) {
            val matches = maps.searchPlaces(community, Campus.Foshan, PlaceGroup.Housing)
            assertEquals(buildings.map { "$community${it}栋" }.toSet(), matches.map { it.place.name }.toSet())
            assertNull(matches.uniqueLocation())
        }

        for (query in listOf("17栋", "17号楼", "紫园 17 栋")) {
            val match = maps.searchPlaces(query, Campus.Foshan, PlaceGroup.Housing).uniqueLocation()
            assertEquals("紫园17栋", match?.place?.name, query)
        }
    }

    @Test
    fun findsCantonDormsByCommunityAndBuildingNumber() = runTest {
        val maps = loadCampusMaps()
        val communities = mapOf(
            "玉兰苑社区" to (17..19).map { "玉兰苑${it}栋" }.toSet(),
            "杜鹃苑" to (1..4).map { "杜鹃苑化${it}栋" }.toSet(),
            "研究生社区" to setOf("凌云楼", "揽月楼"),
            "28栋社区" to setOf("28栋"),
        )
        for ((query, names) in communities) {
            val matches = maps.searchPlaces(query, Campus.Canton, PlaceGroup.Housing)
            assertEquals(names, matches.map { it.place.name }.toSet(), query)
        }

        assertEquals(
            "玉兰苑17栋",
            maps.searchPlaces("17栋", Campus.Canton, PlaceGroup.Housing).uniqueLocation()?.place?.name,
        )
        assertEquals(
            "杜鹃苑化2栋",
            maps.searchPlaces("化2栋", Campus.Canton, PlaceGroup.Housing).uniqueLocation()?.place?.name,
        )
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

    @Test
    fun findsGreaterBaySportsParkWithoutTheFormerSportsFields() = runTest {
        val maps = loadCampusMaps()

        assertEquals(
            "大湾体育公园",
            maps.searchPlaces("大湾体育公园", Campus.Canton, PlaceGroup.Sports).single().place.name,
        )
        for (name in listOf("南田径场", "南足球场")) {
            assertEquals(emptyList(), maps.searchPlaces(name, Campus.Canton), name)
        }
    }
}
