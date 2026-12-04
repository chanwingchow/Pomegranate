package com.chow.pomegranate.service.campuscard

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

internal fun JsonObject.dormChoices(): List<DormChoice> {
    val data = (get("map") as? JsonObject)?.get("data") as? JsonArray
        ?: fail(CampusCardFailure.Response)
    return data.map { element ->
        val row = element as? JsonObject ?: fail(CampusCardFailure.Response)
        val id = row.string("value")?.trim()?.takeIf(String::isNotEmpty)
            ?: fail(CampusCardFailure.Response)
        val name = row.string("name")?.trim()?.takeIf(String::isNotEmpty)
            ?: fail(CampusCardFailure.Response)
        DormChoice(id, name)
    }.distinctBy(DormChoice::id)
}

internal fun JsonObject.dormBalance(): String {
    val values = get("map") as? JsonObject ?: fail(CampusCardFailure.Response)
    val balance = values.string("surplusCharge")?.trim() ?: fail(CampusCardFailure.Response)
    if (balance.toDoubleOrNull()?.isFinite() != true) fail(CampusCardFailure.Response)
    return balance
}
