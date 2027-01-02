package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.sports.SportsLaunch
import com.nuvio.tv.livetv.sports.SportsViewModel
import com.nuvio.tv.livetv.ui.LiveTvSettingsViewModel
import com.nuvio.tv.mediaextras.LocalMediaAccess
import com.nuvio.tv.music.MusicRuntime
import com.nuvio.tv.ui.discover.DiscoverRatingViewModel
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.youtube.YouTubeViewModel

/**
 * The settings of one page of the side menu ([page], a [SideMenuPages] id) for the panel beside it: Settings' own rows,
 * drawn small (NarrowSettingsRows.kt), each once, in groups from what people change most to least (docs/SETTINGS.md).
 * [pageOwner]: the page itself, once it's there, for the rows that make it load again. [onAccount]: to nuTube's
 * sign-in, under these rows. [onEntry] goes to another entry of the side menu's settings. [onOpen]: a row leads to a screen of its own (a route). [onLeave] closes the panel and
 * then goes on.
 */
@Composable
internal fun SideMenuPageSettings(
    page: String,
    first: FocusRequester,
    pageOwner: ViewModelStoreOwner?,
    onOpen: (String) -> Unit,
    onAccount: () -> Unit,
    onEntry: (String) -> Unit,
    onLeave: (then: () -> Unit) -> Unit
) = CompositionLocalProvider(LocalRowsOnPages provides rowsOnPanel()) {
    val firstRow = Modifier.focusRequester(first)
    when (page) {
        SideMenuPages.HOME -> {
            val layout: LayoutSettingsViewModel = hiltViewModel()
            val state by layout.uiState.collectAsStateWithLifecycle()
            val profile: ProfileSettingsViewModel = hiltViewModel()
            val readOnly by profile.isAddonManagementReadOnly.collectAsStateWithLifecycle()
            HomeSettingsGroups(state, firstRow, !readOnly, onOpen, layout::onEvent)
        }
        SideMenuPages.SEARCH -> {
            val live: LiveTvSettingsViewModel = hiltViewModel()
            val settings by live.settings.collectAsStateWithLifecycle()
            SearchSettingsGroups(settings, live::update, firstRow)
        }
        SideMenuPages.DISCOVER -> DiscoverGroups(firstRow, onOpen)
        SideMenuPages.APPS -> AppsSettingsRows(firstRow)
        SideMenuPages.CALENDAR -> CalendarSettingsGroups(firstRow)
        SideMenuPages.LIVE_TV -> {
            val live: LiveTvSettingsViewModel = hiltViewModel()
            val settings by live.settings.collectAsStateWithLifecycle()
            NarrowSettingsGroup(null) { PopOutPartRows(page, first, onEntry) }
            LiveTvGuideLayoutRows(settings, live::update)
            LiveTvWatchingRows(settings, live::update)
        }
        SideMenuPages.SPORTS -> {
            val sports: SportsViewModel = hiltViewModel()
            SportsTeamsGroup(sports, onTeams = { arrange -> onLeave { if (arrange) SportsLaunch.openArrange() else SportsLaunch.openPicker() } }, first = firstRow)
            SportsWatchingGroup(sports)
            SportsRemindersGroup(sports)
            SportsChannelsGroup(sports)
            SportsReplaysGroup(sports)
        }
        SideMenuPages.ON_DEMAND -> {
            val titles: LiveTvSettingsViewModel = hiltViewModel()
            val settings by titles.settings.collectAsStateWithLifecycle()
            val status by titles.onDemand.status.collectAsStateWithLifecycle()
            LiveTvBrowsingRows(settings, titles::update, firstRow) {
                SettingsActionRow(
                    stringResource(R.string.iptv_settings_update_movies_series_now), null,
                    value = if (status.loading) status.message ?: stringResource(R.string.iptv_settings_importing_movies_and_series) else null,
                    onClick = { titles.onDemand.refreshNow() },
                    end = RowEnd.NOTHING
                )
            }
        }
        SideMenuPages.DOWNLOADS -> {
            NarrowSettingsGroup(null) { DownloadsRows(first) }
            NarrowSettingsGroup(null) { DownloadsSettingsSection() }
        }
        SideMenuPages.YOUTUBE -> {
            val videos: YouTubeViewModel = hiltViewModel(pageOwner ?: checkNotNull(LocalViewModelStoreOwner.current))
            ReloadNuTubePage(videos)
            EditNuTubeRow(firstRow)
            NarrowSettingsGroup(null) { NuTubeAccountRow(hiltViewModel(), Modifier, onAccount) }
            NuTubeSettingsGroups(advanced = true)
        }
        SideMenuPages.MUSIC -> MusicRows(first)
    }
}

/** Home's settings: the page that changes its rows, how it looks, then its rows and posters. */
@Composable
internal fun HomeSettingsGroups(
    s: LayoutSettingsUiState,
    first: Modifier,
    canReorder: Boolean,
    onOpen: (String) -> Unit,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    if (canReorder) EditPageRow(R.string.edit_home_title, R.string.popout_edit_home_about, first) { onOpen(Screen.CatalogOrder.route) }
    NarrowSettingsGroup(stringResource(R.string.panel_group_size)) {
        NarrowSettingsChoice(
            stringResource(R.string.panel_home_layout), listOf(HomeLayout.MODERN, HomeLayout.GRID, HomeLayout.CLASSIC), s.selectedLayout,
            {
                stringResource(
                    when (it) {
                        HomeLayout.CLASSIC -> R.string.layout_classic
                        HomeLayout.GRID -> R.string.layout_grid
                        HomeLayout.MODERN -> R.string.layout_modern
                    }
                )
            },
            modifier = if (canReorder) Modifier else first
        ) { onEvent(LayoutSettingsEvent.SelectLayout(it)) }
        LayoutHomeLayoutSection(s, onEvent)
    }
    NarrowSettingsGroup(stringResource(R.string.panel_group_rows)) { LayoutHomeContentSection(s, onEvent) }
    NarrowSettingsGroup(stringResource(LayoutSection.CONTINUE_WATCHING.title)) { LayoutContinueWatchingSection(s, onEvent) }
    NarrowSettingsGroup(stringResource(LayoutSection.POSTER_CARD.title)) {
        LayoutPosterCardSection(s, onEvent)
        if (s.focusedPosterHasOptions()) LayoutFocusedPosterSection(s, onEvent)
    }
}

@Composable
private fun DiscoverGroups(first: Modifier, onOpen: (String) -> Unit, viewModel: DiscoverRatingViewModel = hiltViewModel()) {
    val profile by viewModel.loadedProfile.collectAsStateWithLifecycle()
    NarrowSettingsGroup(null) {
        SettingsActionRow(
            title = stringResource(R.string.discover_your_taste),
            subtitle = stringResource(R.string.discover_your_taste_sub),
            onClick = { onOpen(Screen.DiscoverTaste.route) },
            modifier = first
        )
        SettingsActionRow(
            title = stringResource(R.string.discover_picks_quick_title),
            subtitle = stringResource(R.string.discover_picks_quick_row_sub),
            onClick = { onOpen(Screen.DiscoverQuickStart.route) }
        )
    }
    val s = profile?.settings ?: return
    val trackers by viewModel.trackerSignedIn.collectAsStateWithLifecycle()
    DiscoverTuneGroup(s, viewModel)
    DiscoverHomeGroup(s, viewModel)
    DiscoverRatingGroup(s, trackers, viewModel)
}

@Composable
private fun MusicRows(first: FocusRequester) {
    val session = LocalMediaAccess.current?.music ?: return
    val open by MusicRuntime.open.collectAsStateWithLifecycle()
    val offAndOn = listOf(stringResource(R.string.music_mx_off), stringResource(R.string.music_mx_on))
    Column(verticalArrangement = Arrangement.spacedBy(settingsGroupGap())) {
        key(session) {
            EditMusicHomeRow(session.profile, Modifier.focusRequester(first))
            com.nuvio.tv.music.MusicSettingsBody(
                profile = session.profile,
                runtime = open?.takeIf { it.profile == session.profile },
                homeRows = false,
                choice = { title, about, options, selected, onSelect ->
                    if (options == offAndOn) NarrowSettingsRow(title, { onSelect(1 - selected) }, on = selected == 1, about = about)
                    else NarrowSettingsChoice(title, options.indices.toList(), selected, { options.getOrElse(it) { "" } }, about = about, onSelect = onSelect)
                },
                action = { title, about, value, modifier, onClick ->
                    NarrowSettingsRow(title, onClick, modifier, value = value, about = about)
                },
                group = { title, content -> NarrowSettingsGroup(title, content = content) },
            )
        }
    }
}
