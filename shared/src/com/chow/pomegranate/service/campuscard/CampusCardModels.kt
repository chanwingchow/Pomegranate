package com.chow.pomegranate.service.campuscard

import com.chow.pomegranate.service.foundation.Campus
import kotlinx.serialization.Serializable

internal enum class CampusFee(val id: String) { Electricity("1"), Water("5") }

internal enum class DormLevel(val field: String) { Campus("campus"), Building("building"), Room("room") }

@Serializable
internal data class DormChoice(val id: String, val name: String) {
    val campus: Campus?
        get() {
            val label = name.lowercase()
            return when {
                listOf("佛山", "三水", "foshan", "sanshui").any(label::contains) -> Campus.Foshan
                listOf("广州", "廣州", "本部", "guangzhou", "canton").any(label::contains) -> Campus.Canton
                else -> null
            }
        }
}

internal data class DormAddress(val campusId: String, val buildingId: String, val roomId: String) {
    val ids: Map<DormLevel, String>
        get() = mapOf(DormLevel.Campus to campusId, DormLevel.Building to buildingId, DormLevel.Room to roomId)

    companion object {
        fun from(selection: Map<DormLevel, String>): DormAddress? {
            val campus = selection[DormLevel.Campus] ?: return null
            val building = selection[DormLevel.Building] ?: return null
            val room = selection[DormLevel.Room] ?: return null
            return DormAddress(campus, building, room)
        }
    }
}

internal data class CampusFeeBalance(val fee: CampusFee, val amount: String)

internal interface CampusCardQueries {
    suspend fun boundRoom(fee: CampusFee): DormAddress?

    suspend fun choices(fee: CampusFee, level: DormLevel, parents: Map<DormLevel, String>): List<DormChoice>

    suspend fun balance(fee: CampusFee, room: DormAddress): CampusFeeBalance
}
