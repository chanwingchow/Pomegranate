package com.chow.pomegranate.ui.screen.campusmap

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.LocalResultEventBus
import com.chow.pomegranate.Res
import com.chow.pomegranate.campus_map_directory
import com.chow.pomegranate.campus_map_nearby_places
import com.chow.pomegranate.campus_map_no_results
import com.chow.pomegranate.campus_map_open_location
import com.chow.pomegranate.campus_map_open_vicinity
import com.chow.pomegranate.campus_map_room
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.navigation.LocalBackStack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

@Serializable
internal data class CampusMapPanelRoute(
    val campus: Campus,
    val group: PlaceGroup = PlaceGroup.All,
    val placeId: String? = null,
    val room: String? = null,
    val placeIds: List<String> = emptyList(),
) : NavKey

internal data class CampusMapPlaceSelection(val campus: Campus, val placeId: String, val recenter: Boolean)

@Composable
internal fun CampusMapPanel(route: CampusMapPanelRoute) {
    var retry by remember { mutableIntStateOf(0) }
    val result by produceState<Result<CampusMap>?>(null, route.campus, retry) {
        value = null
        value = try {
            Result.success(withContext(Dispatchers.Default) { loadCampusMaps().getValue(route.campus) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }

    val current = result
    val map = current?.getOrNull()
    when {
        current == null -> Box(Modifier.fillMaxWidth().height(160.dp)) { LoadingContent() }
        map == null -> Column(
            Modifier.fillMaxWidth().height(240.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ErrorContent(requireNotNull(current.exceptionOrNull()), Modifier.weight(1f))
            TextButton(onClick = { retry++ }) { Text(stringResource(Res.string.retry)) }
        }
        route.placeId == null -> CampusMapDirectory(map, route)
        else -> CampusMapPlaceDetails(map.places.firstOrNull { it.id == route.placeId }, route)
    }
}

@Composable
private fun CampusMapDirectory(map: CampusMap, route: CampusMapPanelRoute) {
    val backStack = LocalBackStack.current
    val results = LocalResultEventBus.current
    val grouped = route.placeIds.isNotEmpty()
    val places = remember(map, route.group, route.placeIds) {
        if (grouped) {
            val byId = map.places.associateBy(CampusPlace::id)
            route.placeIds.mapNotNull(byId::get)
        } else map.places.filter { it.isInGroup(route.group) }
    }
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(
                if (grouped) Res.string.campus_map_nearby_places else Res.string.campus_map_directory,
                places.size,
            ),
            modifier = Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.titleLarge,
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(places, key = CampusPlace::id) { place ->
                CampusPlaceRow(place) {
                    results.sendResult(CampusMapPlaceSelection(route.campus, place.id, recenter = !grouped))
                    backStack.removeLastOrNull()
                }
            }
        }
    }
}

@Composable
private fun CampusMapPlaceDetails(place: CampusPlace?, route: CampusMapPanelRoute) {
    val openLink = rememberCampusMapLinkOpener()
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (place == null) {
            Text(stringResource(Res.string.campus_map_no_results))
        } else {
            Text(place.name, style = MaterialTheme.typography.titleLarge)
            Text(
                (listOf(campusMapCampusText(route.campus), campusMapCategoryText(place.category)) + place.aliases.take(2))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            route.room?.let {
                Text(stringResource(Res.string.campus_map_room, it), style = MaterialTheme.typography.bodyMedium)
            }
            place.hintText()?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            TextButton(onClick = { openLink(place.mapUrl) }) {
                Text(stringResource(
                    if (place.hint == null) Res.string.campus_map_open_location else Res.string.campus_map_open_vicinity
                ))
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp))
            }
        }
    }
}
