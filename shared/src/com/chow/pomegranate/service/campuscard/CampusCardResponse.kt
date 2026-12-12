package com.chow.pomegranate.service.campuscard

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

internal fun JsonObject.boundDorm(fee: CampusFee): DormAddress? {
    val item = get("feeitem") as? JsonObject ?: fail(CampusCardFailure.Response)
    if (item.string("feeitemid") != fee.id) fail(CampusCardFailure.Response)
    if (item.string("bindStatus") != "1") return null
    val ids = mutableMapOf<DormLevel, String>()
    for (part in string("sceneinfo").orEmpty().split(';')) {
        if (part.isBlank()) continue
        val field = part.substringBefore(':')
        val level = DormLevel.entries.firstOrNull { it.field == field } ?: return null
        val id = part.substringAfter(':', "").substringBefore("#\$#").trim()
        if (id.isEmpty() || ids.put(level, id) != null) return null
    }
    return DormAddress.from(ids)
}

internal fun JsonObject.dormChoices(): List<DormChoice> {
    val data = (get("map") as? JsonObject)?.get("data") as? JsonArray
        ?: fail(CampusCardFailure.Response)
    val seen = mutableSetOf<String>()
    return data.map { element ->
        val row = element as? JsonObject ?: fail(CampusCardFailure.Response)
        val name = (row["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
        val value = row["value"] as? JsonPrimitive ?: fail(CampusCardFailure.Response)
        if (!value.isString && value.longOrNull == null) fail(CampusCardFailure.Response)
        val id = value.content
        if (name.isNullOrEmpty() || id.isBlank() || !seen.add(id)) fail(CampusCardFailure.Response)
        DormChoice(id, name)
    }
}

internal fun JsonObject.dormBalance(): String {
    val values = get("map") as? JsonObject ?: fail(CampusCardFailure.Response)
    val balance = values.string("surplusCharge")?.trim() ?: fail(CampusCardFailure.Response)
    if (balance.toDoubleOrNull()?.isFinite() != true) fail(CampusCardFailure.Response)
    return balance
}
