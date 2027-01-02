@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.nuvio.tv.livetv.mui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.rowEdgeFade
import com.nuvio.tv.ui.screens.search.SearchSourcesDialog
import com.nuvio.tv.ui.screens.settings.LocalAllSettings
import com.nuvio.tv.ui.screens.settings.PageSettingsPanel
import com.nuvio.tv.ui.screens.settings.PanelSwitch
import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.mobile.mobileRowScroll
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge
import com.nuvio.tv.livetv.ui.SearchScope
import com.nuvio.tv.livetv.ui.onMenu
import com.nuvio.tv.livetv.ui.parseSearchOrder
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlinx.coroutines.launch

/** The Modern Interface search: its tabs, what each one searches, and the settings that shape them. */
internal object MuiSearchTab {
    const val EVERYTHING = "everything"
    const val LIVE = "live"
    const val ON_DEMAND = "ondemand"
    const val CATALOG = "catalog"
    const val NUTUBE = "nutube"
    const val MUSIC = "music"
}

/** What the old per-place switches search from [origin] (live, on demand, movies & shows). Home and the side menu: everything. */
private fun oldSwitches(origin: String, s: LiveTvSettings): Triple<Boolean, Boolean, Boolean> = when (origin) {
    LiveTvSearchBridge.GUIDE -> Triple(s.guideSearchLive, s.guideSearchOnDemand, s.guideSearchCatalog)
    LiveTvSearchBridge.ON_DEMAND -> Triple(s.onDemandSearchLive, s.onDemandSearchOnDemand, s.onDemandSearchCatalog)
    LiveTvSearchBridge.LIVE_TV -> Triple(true, false, false)
    else -> Triple(true, true, true)
}

/** What can be searched: Live TV, On Demand, nuTube and Music only when their pages are on. */
internal fun searchPlaces(s: LiveTvSettings): List<String> {
    val apps = SearchScope(live = false, catalog = false, onDemand = false, nuTube = true, music = true).onMenu(s)
    return (if (s.showInSidebar) listOf(MuiSearchTab.LIVE) else emptyList()) +
        (if (s.onDemandEnabled) listOf(MuiSearchTab.ON_DEMAND) else emptyList()) +
        MuiSearchTab.CATALOG +
        listOfNotNull(MuiSearchTab.NUTUBE.takeIf { apps.nuTube }, MuiSearchTab.MUSIC.takeIf { apps.music })
}

/** [searchPlaces] without the ones turned off in Search Sources; all of them when that would leave none. */
internal fun searchedPlaces(s: LiveTvSettings): List<String> {
    val places = searchPlaces(s)
    return (places - s.searchPlacesOff.split(',').toSet()).ifEmpty { places }
}

/** [s] with [place] turned on or off in Search Sources. */
internal fun toggleSearchPlace(s: LiveTvSettings, place: String): LiveTvSettings {
    val off = s.searchPlacesOff.split(',').filter { it.isNotEmpty() }
    return s.copy(searchPlacesOff = (if (place in off) off - place else off + place).joinToString(","))
}

/** The tabs this search offers. */
internal fun tabsFor(s: LiveTvSettings): List<String> = listOf(MuiSearchTab.EVERYTHING) + searchedPlaces(s)

/**
 * The tab a search opened from [origin] starts on: the one picked in the search settings, or (for anyone who never
 * picked) what their old switches searched, so nobody's search changes: one place on = that tab, several = Everything.
 */
internal fun muiSearchStartTab(origin: String, s: LiveTvSettings): String {
    val tabs = tabsFor(s)
    val picked = when (origin) {
        LiveTvSearchBridge.GUIDE -> s.searchStartGuide
        LiveTvSearchBridge.ON_DEMAND -> s.searchStartOnDemand
        else -> ""
    }
    if (picked in tabs) return picked
    val (live, onDemand, catalog) = oldSwitches(origin, s)
    val l = live && MuiSearchTab.LIVE in tabs
    val o = onDemand && MuiSearchTab.ON_DEMAND in tabs
    val c = catalog && MuiSearchTab.CATALOG in tabs
    return when {
        l && !o && !c -> MuiSearchTab.LIVE
        o && !l && !c -> MuiSearchTab.ON_DEMAND
        c && !l && !o -> MuiSearchTab.CATALOG
        else -> MuiSearchTab.EVERYTHING
    }
}


internal class MuiSearchModel(
    val origin: String,
    val settings: LiveTvSettings,
    val tab: String,
    val tabs: List<String>,
    val scope: SearchScope,
    val setTab: (String) -> Unit,
    val update: ((LiveTvSettings) -> LiveTvSettings) -> Unit,
)

/** The Modern Interface search state, or null with the classic look (then search works exactly as before). */
@Composable
internal fun rememberMuiSearch(): MuiSearchModel? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember {
        dagger.hilt.android.EntryPointAccessors.fromApplication(
            context.applicationContext, com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint::class.java
        ).liveTvPreferences()
    }
    val saved by prefs.settings.collectAsStateWithLifecycle(initialValue = null)
    val s = saved ?: LiveTvSettings()
    val origin by LiveTvSearchBridge.origin.collectAsStateWithLifecycle()
    var picked by remember(origin) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val tabs = tabsFor(s)
    val tab = picked?.takeIf { it in tabs } ?: muiSearchStartTab(origin, s)
    val search = when (tab) {
        MuiSearchTab.LIVE -> SearchScope(live = true, catalog = false, onDemand = false)
        MuiSearchTab.ON_DEMAND -> SearchScope(live = false, catalog = false, onDemand = true)
        MuiSearchTab.CATALOG -> SearchScope(live = false, catalog = true, onDemand = false)
        MuiSearchTab.NUTUBE -> SearchScope(live = false, catalog = false, onDemand = false, nuTube = true)
        MuiSearchTab.MUSIC -> SearchScope(live = false, catalog = false, onDemand = false, music = true)
        // Everything is everything, wherever search was opened: Live TV, On Demand, your add-ons' movies & series,
        // nuTube and Music, but for what is turned off in Search Sources.
        else -> everythingScope(s)
    }.copy(order = parseSearchOrder(s.searchOrder))
    return MuiSearchModel(
        origin = origin, settings = s, tab = tab, tabs = tabs, scope = search,
        setTab = { picked = it },
        update = { change -> scope.launch { prefs.updateSettings(change) } },
    )
}

/** What the Everything tab searches. */
internal fun everythingScope(s: LiveTvSettings): SearchScope {
    val places = searchedPlaces(s)
    return SearchScope(
        live = MuiSearchTab.LIVE in places, catalog = MuiSearchTab.CATALOG in places, onDemand = MuiSearchTab.ON_DEMAND in places,
        nuTube = MuiSearchTab.NUTUBE in places, music = MuiSearchTab.MUSIC in places
    )
}

/** What the empty search box says on the Everything tab with some sources off; null: its usual text fits. */
@Composable
internal fun MuiSearchModel.partlyPlaceholder(): String? {
    val places = searchedPlaces(settings)
    if (tab != MuiSearchTab.EVERYTHING || places.size == ALL_PLACES || places == listOf(MuiSearchTab.CATALOG)) return null
    return stringResource(R.string.search_places_placeholder, places.map { searchTabName(it) }.joinToString(", "))
}

/** What a tab of Search is called. */
@Composable
internal fun searchTabName(tab: String): String = when (tab) {
    MuiSearchTab.LIVE -> stringResource(R.string.iptv_settings_live_tv)
    MuiSearchTab.ON_DEMAND -> stringResource(R.string.iptv_settings_on_demand)
    MuiSearchTab.CATALOG -> stringResource(R.string.iptv_settings_movies_series_2)
    MuiSearchTab.NUTUBE -> com.nuvio.tv.NUTUBE_LABEL
    MuiSearchTab.MUSIC -> stringResource(R.string.music_nav_label)
    else -> stringResource(R.string.muisearch_everything)
}

/**
 * The tabs under the search box and the gear button that opens the search settings. Up goes to the search box,
 * Down to [downTo] (the first results).
 */
@Composable
internal fun MuiSearchTabs(
    model: MuiSearchModel,
    entry: FocusRequester,
    upTo: FocusRequester?,
    downTo: FocusRequester?,
    gearFocus: FocusRequester,
    onGear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keep = Modifier.focusProperties {
        if (upTo != null) up = upTo
        if (downTo != null) down = downTo
    }
    val gear = com.nuvio.tv.ui.components.rememberSettingsButton(onGear)
    val upright = com.nuvio.tv.mobile.rememberIsMobileView()
    val tabs: @Composable () -> Unit = {
        model.tabs.forEachIndexed { i, t ->
            MuiTab(
                searchTabName(t), selected = model.tab == t,
                modifier = keep.then(if (i == 0) Modifier.focusRequester(entry) else Modifier),
                onClick = { model.setTab(t) },
            )
        }
    }
    com.nuvio.tv.ui.components.TabLine { Row(
        // Upright on a phone the tabs and the gear are wider than the screen: a finger slides them.
        if (upright) modifier.fillMaxWidth().mobileRowScroll().padding(horizontal = 16.dp)
        else modifier.fillMaxWidth().padding(start = 52.dp - NUVIO_TAB_LIFT_ROOM, end = 52.dp),
        horizontalArrangement = Arrangement.spacedBy(MuiTopBarGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tabScroll = rememberScrollState()
        if (upright) tabs()
        // On a TV the gear keeps its place; names too long for the row (another language, a very large font) slide.
        else Row(
            Modifier.weight(1f).rowEdgeFade(tabScroll, NUVIO_TAB_LIFT_ROOM).horizontalScroll(tabScroll).padding(horizontal = NUVIO_TAB_LIFT_ROOM),
            horizontalArrangement = Arrangement.spacedBy(MuiTopBarGap),
            verticalAlignment = Alignment.CenterVertically,
        ) { tabs() }
        MuiTopRound(Icons.Filled.Settings, stringResource(R.string.muisearch_settings_title), modifier = keep.then(gear.modifier), requester = gearFocus, iconOnly = true, onClick = gear.onClick)
    } }
}

/**
 * The search settings, dropping down from the search tabs' button: which addons are searched, what else is, which tab a search from the guide / from On Demand
 * opens on, how the Live TV results look and the channel preview. The order of the results is in Settings.
 */
@Composable
internal fun MuiSearchSettingsPanel(model: MuiSearchModel, onClose: () -> Unit) {
    val s = model.settings
    val allSettings = LocalAllSettings.current
    val guideStart = muiSearchStartTab(LiveTvSearchBridge.GUIDE, s)
    val onDemandStart = muiSearchStartTab(LiveTvSearchBridge.ON_DEMAND, s)
    var addonsOpen by remember { mutableStateOf(false) }
    var placesOpen by remember { mutableStateOf(false) }
    val places = searchPlaces(s)
    val searched = searchedPlaces(s)
    val view = searchResultsView(s)
    PageSettingsPanel(stringResource(R.string.muisearch_settings_title), onClose, { onClose(); allSettings(SettingsCategory.LIVE_TV) }) { first ->
        NuvioMenuRow(stringResource(R.string.search_sources_title), onClick = { addonsOpen = true }, modifier = Modifier.focusRequester(first))
        NuvioMenuRow(
            stringResource(R.string.search_places_title), onClick = { placesOpen = true },
            value = if (searched.size == places.size) stringResource(R.string.search_places_all)
            else stringResource(R.string.search_sources_some, searched.size, places.size),
        )
        NuvioMenuRow(
            stringResource(R.string.muisearch_opens_guide), value = searchTabName(guideStart),
            onClick = { model.update { it.copy(searchStartGuide = model.tabs.after(guideStart)) } },
        )
        NuvioMenuRow(
            stringResource(R.string.muisearch_opens_on_demand), value = searchTabName(onDemandStart),
            onClick = { model.update { it.copy(searchStartOnDemand = model.tabs.after(onDemandStart)) } },
        )
        NuvioMenuRow(
            stringResource(R.string.muisearch_results_look),
            value = searchViewName(view),
            onClick = { model.update { it.copy(searchResultsView = RESULT_VIEWS.after(view)) } },
        )
        PanelSwitch(stringResource(R.string.iptv_settings_preview_channels_behind_search), s.searchPreview) {
            model.update { it.copy(searchPreview = !it.searchPreview) }
        }
        if (addonsOpen) SearchSourcesDialog(onDismiss = { addonsOpen = false })
        if (placesOpen) SearchPlacesMenu(s, model.update, onDismiss = { placesOpen = false })
    }
}

/** Search Sources: what search looks through, of the pages that are on. The last one on stays on. */
@Composable
internal fun SearchPlacesMenu(s: LiveTvSettings, update: ((LiveTvSettings) -> LiveTvSettings) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.tryRequestFocus() }
    val searched = searchedPlaces(s)
    NuvioMenuDialog(
        title = stringResource(R.string.search_places_title), subtitle = stringResource(R.string.search_places_desc),
        onDismiss = onDismiss, suppressFirstKeyUp = false
    ) {
        searchPlaces(s).forEachIndexed { i, place ->
            PanelSwitch(searchTabName(place), place in searched, if (i == 0) Modifier.focusRequester(first) else Modifier) {
                if (searched != listOf(place)) update { toggleSearchPlace(it, place) }
            }
        }
    }
}

/** Live TV, On Demand, Movies & Series, nuTube and Music. */
private const val ALL_PLACES = 5

internal val RESULT_VIEWS = listOf("posters", "cards", "list")

/** How Live TV's results look: one of [RESULT_VIEWS]. */
internal fun searchResultsView(s: LiveTvSettings): String = s.searchResultsView.takeIf { it in RESULT_VIEWS } ?: "cards"

/** What one of [RESULT_VIEWS] is called. */
@Composable
internal fun searchViewName(view: String): String = stringResource(
    when (view) {
        "posters" -> R.string.iptv_search_view_posters
        "list" -> R.string.iptv_search_view_list
        else -> R.string.iptv_search_view_cards
    }
)

/** The choice after [current], round to the first again. */
internal fun List<String>.after(current: String): String = this[(indexOf(current) + 1) % size]
