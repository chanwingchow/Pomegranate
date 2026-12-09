package com.chow.pomegranate.ui.screen.campusmap

import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import com.chow.pomegranate.Res
import com.chow.pomegranate.service.foundation.Campus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.ExperimentalResourceApi

internal const val CAMPUS_MAP_ATTRIBUTION = "https://www.openstreetmap.org/copyright"

private val campusMapLayers = listOf(
    "campus", "green", "water", "pitch", "buildings", "dormBuildings", "roads", "drives", "walk",
)

@Serializable
internal enum class PlaceGroup { All, Study, Housing, Dining, Delivery, Restrooms, Services, Sports, Landmarks, Transport }

@Serializable
internal data class CampusMap(
    val initial: String,
    val extent: List<Float>,
    val layers: Map<String, String>,
    val places: List<CampusPlace>,
) {
    val layerPaths: List<Pair<String, Path>> by lazy {
        campusMapLayers.mapNotNull { layer ->
            layers[layer]?.let { layer to PathParser().parsePathString(it).toPath() }
        }
    }
}

@Serializable
internal data class CampusPlace(
    val id: String,
    val name: String,
    val category: String,
    val group: PlaceGroup,
    val aliases: List<String>,
    val position: List<Float>,
    val location: List<Double>,
    val footprint: String? = null,
    val hint: String? = null,
    val hintTranslations: Map<String, String> = emptyMap(),
    val label: Boolean = false,
    val additionalGroups: Set<PlaceGroup> = emptySet(),
) {
    fun isInGroup(filter: PlaceGroup): Boolean =
        filter == PlaceGroup.All || group == filter || filter in additionalGroups

    val mapUrl: String
        get() {
            val (longitude, latitude) = location
            return "https://www.openstreetmap.org/?mlat=$latitude&mlon=$longitude#map=19/$latitude/$longitude"
        }
}

internal data class CampusPlaceMatch(
    val campus: Campus,
    val place: CampusPlace,
    val room: String? = null,
    val rank: Int = 0,
)

private val campusMapsMutex = Mutex()
private var cachedCampusMaps: Map<Campus, CampusMap>? = null

@OptIn(ExperimentalResourceApi::class)
internal suspend fun loadCampusMaps(): Map<Campus, CampusMap> = campusMapsMutex.withLock {
    cachedCampusMaps ?: Json.decodeFromString<Map<Campus, CampusMap>>(
        Res.readBytes("files/campus-maps.json").decodeToString(),
    ).also { cachedCampusMaps = it }
}

private val classroomSuffix = Regex("^(?:教室)?([a-z]?[0-9][0-9a-z-]*)室?$")
private val academyPrefixes = listOf(
    "广东财经大学", "广州校区", "佛山校区", "三水校区", "广州本部", "校本部",
)

internal fun campusInLocation(location: String): Campus? = when {
    "佛山校区" in location || "三水校区" in location -> Campus.Foshan
    "广州校区" in location || "广州本部" in location || "校本部" in location -> Campus.Canton
    else -> null
}

internal fun Map<Campus, CampusMap>.searchPlaces(
    query: String,
    campus: Campus? = null,
    group: PlaceGroup = PlaceGroup.All,
    matchLocation: Boolean = false,
): List<CampusPlaceMatch> {
    val term = if (matchLocation) {
        academyPrefixes.fold(query) { text, prefix -> text.replace(prefix, "") }.mapSearchText()
    } else query.mapSearchText()
    if (term.isBlank()) return emptyList()

    return entries.asSequence()
        .filter { campus == null || it.key == campus }
        .flatMap { (key, map) ->
            map.places.asSequence()
                .filter { it.isInGroup(group) }
                .mapNotNull { place -> place.match(term, key, matchLocation) }
        }
        .sortedByDescending(CampusPlaceMatch::rank)
        .toList()
}

internal fun List<CampusPlaceMatch>.uniqueLocation(): CampusPlaceMatch? {
    val best = firstOrNull()?.takeIf { it.rank >= 3 } ?: return null
    return best.takeUnless {
        drop(1).any { match -> match.rank == best.rank || match.rank >= 3 && match.campus != best.campus }
    }
}

private fun CampusPlace.match(term: String, campus: Campus, matchLocation: Boolean): CampusPlaceMatch? {
    return sequenceOf(name).plus(aliases).mapNotNull { label ->
        val target = label.mapSearchText()
        val start = term.indexOf(target)
        val room = if (isInGroup(PlaceGroup.Study) && start >= 0) {
            classroomSuffix.matchEntire(term.substring(start + target.length).trimStart('-'))?.groupValues?.get(1)
        } else null
        val rank = when {
            term == target && label == name -> 5
            term == target -> 4
            room != null -> 3
            matchLocation && start >= 0 && target.length >= 3 -> 3
            !matchLocation && target.contains(term) -> 2
            else -> return@mapNotNull null
        }
        CampusPlaceMatch(campus, this, room, rank)
    }.maxByOrNull(CampusPlaceMatch::rank) ?: CampusPlaceMatch(campus, this, rank = 1).takeIf {
        !matchLocation && category.contains(term)
    }
}

private fun String.mapSearchText(): String = buildString(length) {
    for (character in this@mapSearchText) {
        val normalized = if (character in '！'..'～') character - 0xFEE0 else character
        if (!normalized.isWhitespace() && normalized !in "·•、，,（）：:()") append(normalized.lowercaseChar())
    }
}.replace("北2", "北二").replace("北3", "北三").replace("北4", "北四").replace("北5", "北五")
