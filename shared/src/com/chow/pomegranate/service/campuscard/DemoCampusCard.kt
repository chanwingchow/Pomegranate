package com.chow.pomegranate.service.campuscard

import com.chow.pomegranate.service.foundation.Campus

internal object DemoCampusCard : CampusCardQueries {
    private data class Sample(val room: DormAddress, val electricity: String, val water: String)

    private val samples = listOf(
        Sample(DormAddress("demo-canton", "01", "301"), "42.60", "18.50"),
        Sample(DormAddress("demo-canton", "01", "302"), "26.30", "12.00"),
        Sample(DormAddress("demo-canton", "02", "403"), "17.80", "8.20"),
        Sample(DormAddress("demo-foshan", "03", "205"), "58.40", "24.60"),
        Sample(DormAddress("demo-foshan", "04", "412"), "31.20", "16.40"),
    )

    override suspend fun boundRoom(fee: CampusFee): DormAddress = samples.first().room

    fun roomFor(campus: Campus): DormAddress {
        val id = if (campus == Campus.Canton) "demo-canton" else "demo-foshan"
        return samples.first { it.room.campusId == id }.room
    }

    override suspend fun choices(
        fee: CampusFee,
        level: DormLevel,
        parents: Map<DormLevel, String>,
    ): List<DormChoice> {
        val fields = DormLevel.entries.take(level.ordinal)
        val ids = samples.map { it.room.ids }
            .filter { candidate -> fields.all { candidate[it] == parents[it] } }
            .map { it.getValue(level) }
            .distinct()
        return ids.map { id ->
            val name = when (id) {
                "demo-canton" -> "广州校区"
                "demo-foshan" -> "佛山校区"
                else -> id
            }
            DormChoice(id, name)
        }
    }

    override suspend fun balance(fee: CampusFee, room: DormAddress): CampusFeeBalance {
        val sample = samples.first { it.room == room }
        return CampusFeeBalance(fee, if (fee == CampusFee.Electricity) sample.electricity else sample.water)
    }
}
