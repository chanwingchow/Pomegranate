package com.chow.pomegranate.ui.screen.campuscard

import com.chow.pomegranate.service.campuscard.CampusCardQueries
import com.chow.pomegranate.service.campuscard.CampusFee
import com.chow.pomegranate.service.campuscard.DormAddress
import com.chow.pomegranate.service.campuscard.DormChoice
import com.chow.pomegranate.service.campuscard.DormLevel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DormSelectionTest {
    private val electricity = DormAddress("02", "07", "301")
    private val water = DormAddress("01", "11", "302")

    private class Catalog(private val bindings: Map<CampusFee, DormAddress>) : CampusCardQueries {
        val requests = mutableListOf<Pair<CampusFee, DormLevel>>()

        override suspend fun boundRoom(fee: CampusFee) = bindings[fee]

        override suspend fun choices(
            fee: CampusFee,
            level: DormLevel,
            parents: Map<DormLevel, String>,
        ): List<DormChoice> {
            requests += fee to level
            assertEquals(DormLevel.entries.take(level.ordinal), parents.keys.toList())
            val ids = when (level) {
                DormLevel.Campus -> listOf("01", "02")
                DormLevel.Building -> if (parents[DormLevel.Campus] == "02") listOf("07") else listOf("11")
                DormLevel.Room -> if (parents[DormLevel.Building] == "07") listOf("300", "301") else listOf("302")
            }
            return ids.map { DormChoice(it, "同名选项") }
        }

        override suspend fun balance(fee: CampusFee, room: DormAddress) = error("No automatic balance lookup")
    }

    @Test
    fun independentSchoolBindingsWinOverLocalChoices() = runTest {
        val bindings = mapOf(CampusFee.Electricity to electricity, CampusFee.Water to water)
        val catalog = Catalog(bindings)
        for ((fee, room) in bindings) {
            val dorm = catalog.initialDorm(fee) { error("School binding must be consulted first") }
            assertEquals(room.ids, dorm.selection)
        }
        assertEquals(bindings.keys.flatMap { fee -> DormLevel.entries.map { fee to it } }, catalog.requests)
    }

    @Test
    fun missingBindingUsesOnlyTheSavedCodesForThisFee() = runTest {
        val catalog = Catalog(emptyMap())
        val restored = catalog.initialDorm(CampusFee.Electricity) { electricity.ids }
        assertEquals(electricity.ids, restored.selection)
        val unbound = catalog.initialDorm(CampusFee.Water) { emptyMap() }
        assertEquals(emptyMap(), unbound.selection)
        assertEquals(setOf(DormLevel.Campus), unbound.choices.keys)
    }

    @Test
    fun staleBindingStopsAtFirstMissingCodeEvenWithOnlyOneOption() = runTest {
        for (level in DormLevel.entries) {
            val stale = water.ids + (level to "missing")
            val catalog = Catalog(mapOf(CampusFee.Water to requireNotNull(DormAddress.from(stale))))
            val dorm = catalog.initialDorm(CampusFee.Water) { electricity.ids }
            assertEquals(water.ids.filterKeys { it < level }, dorm.selection)
            assertEquals(level.ordinal + 1, catalog.requests.size)
            assertNull(DormAddress.from(dorm.selection))
        }
    }
}
