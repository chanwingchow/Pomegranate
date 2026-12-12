package com.chow.pomegranate.ui.screen.campuscard

import com.chow.pomegranate.service.campuscard.CampusCardQueries
import com.chow.pomegranate.service.campuscard.CampusFee
import com.chow.pomegranate.service.campuscard.DormChoice
import com.chow.pomegranate.service.campuscard.DormLevel

internal data class DormSelection(
    val fee: CampusFee,
    val choices: Map<DormLevel, List<DormChoice>> = emptyMap(),
    val selection: Map<DormLevel, String> = emptyMap(),
) {
    fun selected(level: DormLevel): DormChoice? = choices[level]?.find { it.id == selection[level] }

    fun selectedChoices(): Map<DormLevel, DormChoice> = selection.keys.mapNotNull { level ->
        selected(level)?.let { level to it }
    }.toMap()
}

/** 学校绑定和本机记录都按费用项目区分。绑定失效时停在第一个不匹配的层级。 */
internal suspend fun CampusCardQueries.initialDorm(
    fee: CampusFee,
    saved: suspend () -> Map<DormLevel, String>,
): DormSelection {
    val preferred = boundRoom(fee)?.ids ?: saved()
    return loadDorm(DormSelection(fee), preferred)
}

internal suspend fun CampusCardQueries.loadDorm(
    initial: DormSelection,
    preferred: Map<DormLevel, String> = emptyMap(),
): DormSelection {
    var dorm = initial
    for (level in DormLevel.entries) {
        val options = dorm.choices[level] ?: choices(dorm.fee, level, dorm.selection)
        val id = dorm.selection[level] ?: preferred[level]
        dorm = dorm.copy(choices = dorm.choices + (level to options))
        if (id == null || options.none { it.id == id }) {
            return dorm.copy(selection = dorm.selection.filterKeys { it < level })
        }
        dorm = dorm.copy(selection = dorm.selection + (level to id))
    }
    return dorm
}
