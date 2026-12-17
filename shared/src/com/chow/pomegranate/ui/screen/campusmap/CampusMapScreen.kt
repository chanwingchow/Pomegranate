package com.chow.pomegranate.ui.screen.campusmap

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.ResultEffect
import com.chow.pomegranate.Res
import com.chow.pomegranate.campus_canton
import com.chow.pomegranate.campus_foshan
import com.chow.pomegranate.campus_map
import com.chow.pomegranate.campus_map_directory
import com.chow.pomegranate.campus_map_group_delivery
import com.chow.pomegranate.campus_map_group_dining
import com.chow.pomegranate.campus_map_group_housing
import com.chow.pomegranate.campus_map_group_landmarks
import com.chow.pomegranate.campus_map_group_restrooms
import com.chow.pomegranate.campus_map_group_services
import com.chow.pomegranate.campus_map_group_sports
import com.chow.pomegranate.campus_map_group_study
import com.chow.pomegranate.campus_map_group_transport
import com.chow.pomegranate.campus_map_no_results
import com.chow.pomegranate.campus_map_room
import com.chow.pomegranate.campus_map_search
import com.chow.pomegranate.campus_map_show
import com.chow.pomegranate.notice_filter_all
import com.chow.pomegranate.not_set
import com.chow.pomegranate.open_link_failed
import com.chow.pomegranate.retry
import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.repository.AppPreferenceRepository
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.ui.component.AnimatedLazyColumn
import com.chow.pomegranate.ui.component.AnimatedLazyRow
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.ErrorContent
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.PomSearchBar
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.component.StudyTabs
import com.chow.pomegranate.ui.component.StudyTextLink
import com.chow.pomegranate.ui.component.ToolbarContentSpacing
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Serializable
internal data class CampusMapRoute(
    val location: String? = null,
    val campus: Campus? = null,
) : NavKey

internal fun EntryProviderScope<NavKey>.campusMapEntry() {
    entry<CampusMapRoute> { CampusMapScreen(it) }
    entry<CampusMapPanelRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) { CampusMapPanel(it) }
}

@Composable
internal fun CampusMapLocationText(
    text: String,
    location: String,
    modifier: Modifier = Modifier,
    campus: Campus? = null,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = Color.Unspecified,
) {
    val value = location.trim()
    if (
        value.isEmpty() || value in setOf("-", "—", "暂无", "未设置", "待定", "TBD", stringResource(Res.string.not_set)) ||
        value.startsWith("线上") || value.startsWith("在线") || value.startsWith("http", ignoreCase = true)
    ) {
        Text(text, modifier = modifier, style = style, color = color)
    } else {
        val backStack = LocalBackStack.current
        StudyTextLink(
            text = text,
            icon = Icons.Outlined.LocationOn,
            onClick = { backStack.add(CampusMapRoute(value, campus)) },
            modifier = modifier,
            style = style,
            onClickLabel = stringResource(Res.string.campus_map_show),
        )
    }
}

@Composable
private fun CampusMapScreen(route: CampusMapRoute) {
    val preferences = koinInject<AppPreferenceRepository>()
    var retry by remember { mutableIntStateOf(0) }
    val result by produceState<Result<Pair<Map<Campus, CampusMap>, Campus>>?>(null, retry) {
        value = null
        value = try {
            val maps = withContext(Dispatchers.Default) {
                loadCampusMaps().also { maps -> maps.values.forEach { it.layerPaths } }
            }
            val preferred = preferences.get(PreferenceKeys.CAMPUS)?.toIntOrNull()?.let(Campus.entries::getOrNull)
            Result.success(maps to (preferred ?: Campus.Canton))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }

    val current = result
    val loaded = current?.getOrNull()
    if (loaded != null) {
        val (maps, preferred) = loaded
        CampusMapContent(route, maps, preferred)
    } else {
        Scaffold(topBar = { CampusMapTopBar() }) { padding ->
            if (current == null) LoadingContent(contentPadding = padding)
            else Column(
                Modifier.fillMaxSize().padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ErrorContent(requireNotNull(current.exceptionOrNull()), Modifier.weight(1f))
                TextButton(onClick = { retry++ }) { Text(stringResource(Res.string.retry)) }
            }
        }
    }
}

@Composable
private fun CampusMapTopBar(footer: @Composable ColumnScope.() -> Unit = {}) {
    val backStack = LocalBackStack.current
    PomTopAppBar(
        title = { Text(stringResource(Res.string.campus_map)) },
        navigationIcon = { BackIconButton(onClick = { backStack.removeLastOrNull() }) },
        footer = footer,
    )
}

@Composable
private fun CampusMapContent(
    route: CampusMapRoute,
    maps: Map<Campus, CampusMap>,
    preferred: Campus,
) {
    val linkedCampus = route.campus ?: route.location?.let(::campusInLocation)
    val original = route.location.orEmpty()
    val linkMatch = remember(maps, original, linkedCampus) {
        maps.searchPlaces(original, linkedCampus, matchLocation = true).uniqueLocation()
    }
    val firstCampus = linkMatch?.campus ?: linkedCampus ?: preferred
    var campus by rememberSaveable { mutableStateOf(firstCampus) }
    var query by rememberSaveable { mutableStateOf(original) }
    var group by rememberSaveable { mutableStateOf(PlaceGroup.All) }
    var selectedId by rememberSaveable {
        mutableStateOf(linkMatch?.place?.id ?: maps.getValue(firstCampus).initial.takeIf { original.isBlank() })
    }
    var focusId by rememberSaveable { mutableStateOf(linkMatch?.place?.id) }
    var room by rememberSaveable { mutableStateOf(linkMatch?.room) }
    var focusRevision by rememberSaveable { mutableIntStateOf(0) }
    var showingMatches by rememberSaveable { mutableStateOf(original.isNotBlank() && linkMatch == null) }
    var searchBothCampuses by rememberSaveable {
        mutableStateOf(original.isNotBlank() && linkedCampus == null && linkMatch == null)
    }
    val map = maps.getValue(campus)
    val selected = map.places.firstOrNull { it.id == selectedId }
    val focus = map.places.firstOrNull { it.id == focusId }
    val camera = key(campus, focusRevision) { rememberCampusMapCamera(map, focus) }
    val places = remember(map, group) {
        map.places.filter { it.isInGroup(group) }
    }
    val matches = remember(maps, campus, query, original, searchBothCampuses) {
        val contextual = query == original && original.isNotBlank()
        val explicitCampus = campusInLocation(query)
        maps.searchPlaces(
            query,
            explicitCampus ?: campus.takeUnless { searchBothCampuses },
            matchLocation = contextual || explicitCampus != null,
        )
    }

    val backStack = LocalBackStack.current
    val focusManager = LocalFocusManager.current
    val openLink = rememberCampusMapLinkOpener()

    fun choose(match: CampusPlaceMatch, recenter: Boolean) {
        val switchedCampus = campus != match.campus
        campus = match.campus
        if (!match.place.isInGroup(group)) group = PlaceGroup.All
        selectedId = match.place.id
        room = match.room
        showingMatches = false
        if (recenter || switchedCampus) {
            focusId = match.place.id
            focusRevision++
        }
    }

    ResultEffect<CampusMapPlaceSelection> { result ->
        maps[result.campus]?.places?.firstOrNull { it.id == result.placeId }?.let { place ->
            choose(CampusPlaceMatch(result.campus, place), recenter = true)
        }
    }

    val campuses = Campus.entries
    Scaffold(topBar = {
        CampusMapTopBar {
            StudyTabs(campuses.map { campusMapCampusText(it) }, campuses.indexOf(campus)) { index ->
                val option = campuses[index]
                if (campus != option || searchBothCampuses) {
                    campus = option
                    searchBothCampuses = false
                    val next = maps.getValue(option)
                    selectedId = next.places.firstOrNull {
                        it.id == next.initial && group == PlaceGroup.All
                    }?.id ?: next.places.firstOrNull { it.isInGroup(group) }?.id
                    focusId = null
                    room = null
                    focusRevision++
                    showingMatches = query.isNotBlank()
                    focusManager.clearFocus()
                }
            }
        }
    }) { padding ->
        val searchResults: (@Composable () -> Unit)? =
            if (showingMatches && query.isNotBlank()) {
                {
                    CampusMapResults(matches) { match ->
                        choose(match, recenter = true)
                        focusManager.clearFocus()
                    }
                }
            } else null
        CampusMapBody(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            search = {
                PomSearchBar(
                    query = query,
                    onQueryChange = {
                        query = it
                        showingMatches = it.isNotBlank()
                    },
                    modifier = Modifier.onFocusChanged { focusState ->
                        if (focusState.isFocused && query.isNotBlank()) showingMatches = true
                    },
                    placeholder = stringResource(Res.string.campus_map_search),
                    onSearch = {
                        val match = matches.firstOrNull()?.takeUnless {
                            matches.getOrNull(1)?.rank == it.rank
                        }
                        if (match != null) choose(match, recenter = true)
                        focusManager.clearFocus()
                    },
                )
            },
            filters = { wrap ->
                CampusMapFilters(group, wrap) { option ->
                    group = option
                    if (selected?.isInGroup(option) == false) {
                        selectedId = null
                        room = null
                    }
                }
            },
            viewport = { viewportModifier ->
                CampusMapViewport(
                    map, places, selected, camera, group,
                    onSelect = { place ->
                        focusManager.clearFocus()
                        if (place.id == selectedId) {
                            backStack.add(CampusMapPanelRoute(campus, group, place.id, room))
                        } else {
                            choose(CampusPlaceMatch(campus, place), recenter = false)
                        }
                    },
                    onSelectGroup = { groupedPlaces ->
                        focusManager.clearFocus()
                        backStack.add(CampusMapPanelRoute(campus, group, placeIds = groupedPlaces.map(CampusPlace::id)))
                    },
                    onAttributionClick = { openLink(CAMPUS_MAP_ATTRIBUTION) },
                    modifier = viewportModifier,
                )
            },
            summary = { stacked ->
                CampusMapSummary(
                    title = selected?.name ?: campusMapCampusText(campus),
                    subtitle = room?.let { stringResource(Res.string.campus_map_room, it) }
                        ?: selected?.let { campusMapCategoryText(it.category) },
                    count = places.size,
                    stacked = stacked,
                    onDetails = selected?.let { place ->
                        { backStack.add(CampusMapPanelRoute(campus, group, place.id, room)) }
                    },
                    onDirectory = { backStack.add(CampusMapPanelRoute(campus, group)) },
                )
            },
            searchResults = searchResults,
        )
    }
}

@Composable
private fun CampusMapBody(
    modifier: Modifier,
    search: @Composable () -> Unit,
    filters: @Composable (wrap: Boolean) -> Unit,
    viewport: @Composable (Modifier) -> Unit,
    summary: @Composable (stacked: Boolean) -> Unit,
    searchResults: (@Composable () -> Unit)?,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        val sideBySide = maxWidth >= 600.dp || (maxWidth >= 500.dp && maxHeight < 400.dp)
        if (sideBySide) {
            val panelWidth = (maxWidth * .35f).coerceIn(200.dp, 340.dp)
            val wrapFilters = maxHeight >= 360.dp
            Row(
                modifier = Modifier.widthIn(max = 1440.dp).fillMaxSize()
                    .padding(start = 16.dp, end = 16.dp, top = ToolbarContentSpacing, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.width(panelWidth).fillMaxHeight(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        search()
                        if (searchResults == null) {
                            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                                filters(wrapFilters)
                                summary(true)
                            }
                        } else {
                            Box(
                                Modifier.fillMaxWidth().weight(1f)
                                    .windowInsetsPadding(WindowInsets.ime.only(WindowInsetsSides.Bottom)),
                            ) {
                                searchResults()
                            }
                        }
                    }
                }
                viewport(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            val stackSummary = maxWidth < 380.dp && LocalDensity.current.fontScale > 1.2f
            Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = ToolbarContentSpacing, bottom = 6.dp)) {
                search()
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    Column(Modifier.fillMaxSize()) {
                        filters(false)
                        Spacer(Modifier.height(6.dp))
                        viewport(Modifier.fillMaxWidth().weight(1f))
                        summary(stackSummary)
                    }
                    if (searchResults != null) {
                        Box(
                            Modifier.matchParentSize().padding(top = 4.dp)
                                .windowInsetsPadding(WindowInsets.ime.only(WindowInsetsSides.Bottom)),
                        ) {
                            searchResults()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CampusMapFilters(group: PlaceGroup, wrap: Boolean, onSelect: (PlaceGroup) -> Unit) {
    val chip: @Composable (PlaceGroup) -> Unit = { option ->
        FilterChip(
            selected = group == option,
            onClick = { onSelect(option) },
            label = { Text(placeGroupText(option)) },
            leadingIcon = { Icon(option.icon, null, Modifier.size(FilterChipDefaults.IconSize)) },
        )
    }
    if (wrap) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlaceGroup.entries.forEach { chip(it) }
        }
    } else {
        AnimatedLazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(PlaceGroup.entries, key = PlaceGroup::name) { chip(it) }
        }
    }
}

@Composable
private fun CampusMapResults(matches: List<CampusPlaceMatch>, onChoose: (CampusPlaceMatch) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 4.dp,
    ) {
        if (matches.isEmpty()) {
            Text(
                stringResource(Res.string.campus_map_no_results),
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            AnimatedLazyColumn {
                items(matches, key = { "${it.campus}-${it.place.id}" }) { match ->
                    CampusPlaceRow(match.place, campus = match.campus) { onChoose(match) }
                }
            }
        }
    }
}

@Composable
private fun CampusMapSummary(
    title: String,
    subtitle: String?,
    count: Int,
    stacked: Boolean,
    onDetails: (() -> Unit)?,
    onDirectory: () -> Unit,
) {
    val placeSummary: @Composable (Modifier) -> Unit = { modifier ->
        val detailsModifier = if (onDetails == null) Modifier
        else Modifier.clickable(role = Role.Button, onClick = onDetails)
        Column(
            modifier = modifier.heightIn(min = 52.dp).then(detailsModifier).padding(horizontal = 6.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = if (stacked) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (onDetails != null) {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val directoryButton: @Composable () -> Unit = {
        TextButton(onClick = onDirectory) { Text(stringResource(Res.string.campus_map_directory, count)) }
    }
    if (stacked) {
        Column(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalAlignment = Alignment.End) {
            placeSummary(Modifier.fillMaxWidth())
            directoryButton()
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            placeSummary(Modifier.weight(1f))
            directoryButton()
        }
    }
}

@Composable
internal fun rememberCampusMapLinkOpener(): (String) -> Unit {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarHostState.current
    val linkFailed = stringResource(Res.string.open_link_failed)
    return { address ->
        runCatching { uri.openUri(address) }.onFailure {
            scope.launch { snackbar.showSnackbar(linkFailed) }
        }
    }
}

@Composable
internal fun CampusPlaceRow(
    place: CampusPlace,
    modifier: Modifier = Modifier,
    campus: Campus? = null,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(place.name) },
        supportingContent = {
            Text(listOfNotNull(campus?.let { campusMapCampusText(it) }, campusMapCategoryText(place.category), place.aliases.firstOrNull())
                .joinToString(" · "))
        },
        leadingContent = {
            val symbol = place.deliveryIcon
            if (symbol == null) {
                Icon(place.icon, null)
            } else {
                Icon(symbol, null, Modifier.size(24.dp).background(Color.White, CircleShape).padding(2.dp), tint = Color.Unspecified)
            }
        },
        modifier = modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    )
}

@Composable
internal fun campusMapCampusText(campus: Campus): String =
    stringResource(if (campus == Campus.Canton) Res.string.campus_canton else Res.string.campus_foshan)

@Composable
private fun placeGroupText(group: PlaceGroup): String = stringResource(
    when (group) {
        PlaceGroup.All -> Res.string.notice_filter_all
        PlaceGroup.Study -> Res.string.campus_map_group_study
        PlaceGroup.Housing -> Res.string.campus_map_group_housing
        PlaceGroup.Dining -> Res.string.campus_map_group_dining
        PlaceGroup.Delivery -> Res.string.campus_map_group_delivery
        PlaceGroup.Restrooms -> Res.string.campus_map_group_restrooms
        PlaceGroup.Services -> Res.string.campus_map_group_services
        PlaceGroup.Sports -> Res.string.campus_map_group_sports
        PlaceGroup.Landmarks -> Res.string.campus_map_group_landmarks
        PlaceGroup.Transport -> Res.string.campus_map_group_transport
    }
)
