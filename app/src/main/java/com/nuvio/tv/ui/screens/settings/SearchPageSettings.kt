package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.mui.MuiSearchTab
import com.nuvio.tv.livetv.mui.RESULT_VIEWS
import com.nuvio.tv.livetv.mui.muiSearchStartTab
import com.nuvio.tv.livetv.mui.searchPlaces
import com.nuvio.tv.livetv.mui.searchResultsView
import com.nuvio.tv.livetv.mui.searchTabName
import com.nuvio.tv.livetv.mui.searchViewName
import com.nuvio.tv.livetv.mui.searchedPlaces
import com.nuvio.tv.livetv.mui.tabsFor
import com.nuvio.tv.livetv.mui.toggleSearchPlace
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge
import com.nuvio.tv.livetv.ui.parseSearchOrder
import com.nuvio.tv.ui.screens.search.SearchSourcesDialog
import com.nuvio.tv.ui.screens.search.SearchSourcesViewModel
import com.nuvio.tv.ui.screens.search.SearchType

/** Everything about Search: what it looks through, how the results stand, and the tab it opens on. */
@Composable
internal fun SearchSettingsGroups(
    s: LiveTvSettings,
    update: ((LiveTvSettings) -> LiveTvSettings) -> Unit,
    first: Modifier,
    sources: SearchSourcesViewModel = hiltViewModel()
) {
    var addons by remember { mutableStateOf(false) }
    val searched = searchedPlaces(s)
    val hiddenTypes by sources.hiddenTypes.collectAsStateWithLifecycle()
    NarrowSettingsGroup(stringResource(R.string.popout_search_through)) {
        SettingsActionRow(
            title = stringResource(R.string.search_sources_title), subtitle = stringResource(R.string.search_sources_desc),
            onClick = { addons = true }, modifier = first
        )
        searchPlaces(s).forEach { place ->
            val name = searchTabName(place)
            val on = place in searched
            SettingsToggleRow(
                title = name, subtitle = stringResource(R.string.search_places_desc), checked = on,
                onToggle = { if (searched != listOf(place)) update { toggleSearchPlace(it, place) } } // The last one on stays on
            )
            if (place == MuiSearchTab.CATALOG) SettingsUnder(name, shown = on) {
                SearchType.entries.forEach { type ->
                    SettingsToggleRow(
                        title = stringResource(type.title), subtitle = stringResource(type.about), checked = type !in hiddenTypes,
                        onToggle = { if (type in hiddenTypes || hiddenTypes.size < SearchType.entries.size - 1) sources.toggle(type) }
                    )
                }
            }
        }
    }
    NarrowSettingsGroup(stringResource(R.string.popout_search_results)) {
        NarrowSettingsChoice(
            stringResource(R.string.popout_search_look), RESULT_VIEWS, searchResultsView(s), { searchViewName(it) }, about = stringResource(R.string.popout_search_look_about)
        ) { v -> update { it.copy(searchResultsView = v) } }
        SettingsToggleRow(
            title = stringResource(R.string.iptv_settings_preview_channels_behind_search), subtitle = stringResource(R.string.iptv_settings_ok_on_a_channel_plays_it_behind_the),
            checked = s.searchPreview, onToggle = { update { it.copy(searchPreview = !it.searchPreview) } }
        )
    }
    NarrowSettingsGroup(stringResource(R.string.iptv_settings_search_results_order)) {
        SearchOrderList(parseSearchOrder(s.searchOrder)) { order -> update { it.copy(searchOrder = order.joinToString(",")) } }
    }
    val tabs = tabsFor(s)
    NarrowSettingsGroup(stringResource(R.string.popout_search_opens)) {
        NarrowSettingsChoice(
            stringResource(R.string.popout_search_from_guide), tabs, muiSearchStartTab(LiveTvSearchBridge.GUIDE, s), { searchTabName(it) },
            about = stringResource(R.string.popout_search_from_guide_about)
        ) { v -> update { it.copy(searchStartGuide = v) } }
        NarrowSettingsChoice(
            stringResource(R.string.popout_search_from_on_demand), tabs, muiSearchStartTab(LiveTvSearchBridge.ON_DEMAND, s), { searchTabName(it) },
            about = stringResource(R.string.popout_search_from_on_demand_about)
        ) { v -> update { it.copy(searchStartOnDemand = v) } }
    }
    if (addons) SearchSourcesDialog(onDismiss = { addons = false }, viewModel = sources)
}
