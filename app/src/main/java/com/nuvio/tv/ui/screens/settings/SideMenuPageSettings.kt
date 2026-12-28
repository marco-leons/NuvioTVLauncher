package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppNameMode
import com.nuvio.tv.core.apps.AppNameModeStore
import com.nuvio.tv.core.apps.AppTileShape
import com.nuvio.tv.core.apps.AppTileShapeStore
import com.nuvio.tv.core.apps.AppsBackdropMode
import com.nuvio.tv.core.apps.AppsRowBackdropStore
import com.nuvio.tv.core.apps.AppsRowOrientation
import com.nuvio.tv.core.apps.AppsRowSize
import com.nuvio.tv.core.apps.AppsRowVisibility
import com.nuvio.tv.core.apps.rememberAppNameMode
import com.nuvio.tv.core.apps.rememberAppTileShape
import com.nuvio.tv.core.apps.rememberAppsRowSize
import com.nuvio.tv.domain.model.HomeImdbRatingsVisibility
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.modern.modernNext
import com.nuvio.tv.livetv.modern.modernOptionLabel
import com.nuvio.tv.launcher.SidebarPageMenuRequest
import com.nuvio.tv.livetv.sports.SportsLaunch
import com.nuvio.tv.livetv.sports.SportsViewModel
import com.nuvio.tv.livetv.ui.LiveTvSettingsViewModel
import com.nuvio.tv.ui.components.CardPage
import com.nuvio.tv.mediaextras.LocalMediaAccess
import com.nuvio.tv.music.MusicRuntime
import com.nuvio.tv.ui.discover.DiscoverRatingViewModel
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.YouTubeViewModel

/** The side menu's pages with settings of their own ([SideMenuPageSettings]); Search and Library have none. */
internal val PAGES_WITH_SETTINGS = setOf(
    SideMenuPages.HOME, SideMenuPages.DISCOVER, SideMenuPages.APPS, SideMenuPages.CALENDAR, SideMenuPages.LIVE_TV,
    SideMenuPages.RECORDINGS, SideMenuPages.SPORTS, SideMenuPages.ON_DEMAND, SideMenuPages.DOWNLOADS,
    SideMenuPages.YOUTUBE, SideMenuPages.MUSIC, SideMenuPages.RADIO
)

/** Where All Settings goes from the panel of [page]. */
internal fun settingsCategoryOf(page: String): SettingsCategory = when (page) {
    SideMenuPages.HOME -> SettingsCategory.LAYOUT
    SideMenuPages.DISCOVER -> SettingsCategory.DISCOVER
    SideMenuPages.APPS -> SettingsCategory.DEFAULT_LAUNCHER
    SideMenuPages.CALENDAR -> SettingsCategory.CALENDAR
    SideMenuPages.SPORTS -> SettingsCategory.SPORTS
    SideMenuPages.ON_DEMAND -> SettingsCategory.ON_DEMAND
    SideMenuPages.DOWNLOADS -> SettingsCategory.PLAYBACK // Its Downloads section
    SideMenuPages.YOUTUBE -> SettingsCategory.YOUTUBE
    SideMenuPages.MUSIC, SideMenuPages.RADIO -> SettingsCategory.MUSIC
    else -> SettingsCategory.LIVE_TV
}

/**
 * The settings of one page of the side menu ([page], a [SideMenuPages] id), as short rows for the panel beside it: first
 * what people change most, which pages with a settings button have there too (PageSettingsPanels.kt), then the rest,
 * which are Settings' own rows drawn small (NarrowSettingsRows.kt). [pageOwner]: the page itself, once it's there, for
 * the rows that make it load again. [onOpen]: a row leads to a screen of its own (a route). [onLeave] closes the panel
 * and then goes on.
 */
@Composable
internal fun SideMenuPageSettings(
    page: String,
    first: FocusRequester,
    pageOwner: ViewModelStoreOwner?,
    onOpen: (String) -> Unit,
    onAll: () -> Unit,
    onLeave: (then: () -> Unit) -> Unit
) = CompositionLocalProvider(LocalRowsOnPages provides rowsOnPanel(page)) {
    when (page) {
        SideMenuPages.HOME -> {
            val layout: LayoutSettingsViewModel = hiltViewModel()
            val state by layout.uiState.collectAsStateWithLifecycle()
            val profile: ProfileSettingsViewModel = hiltViewModel()
            val readOnly by profile.isAddonManagementReadOnly.collectAsStateWithLifecycle()
            HomeRows(state, first, !readOnly, onOpen, layout::onEvent)
            HomeMoreRows(state, layout::onEvent)
        }
        SideMenuPages.DISCOVER -> DiscoverRows(first, onOpen)
        SideMenuPages.APPS -> {
            AppsRows(first)
            AppsWallpaperAndIconRows()
            HiddenAppsSettingsRow()
        }
        SideMenuPages.CALENDAR -> if (pageOwner != null) {
            val calendar: com.nuvio.tv.livetv.calendar.CalendarViewModel = hiltViewModel(pageOwner)
            val settings by calendar.settings.collectAsStateWithLifecycle()
            CalendarRows(calendar, settings, first)
            CalendarSettingsGroups()
        }
        SideMenuPages.LIVE_TV -> LiveTvRows(first)
        SideMenuPages.RECORDINGS -> {
            val recordings: LiveTvSettingsViewModel = hiltViewModel()
            val settings by recordings.settings.collectAsStateWithLifecycle()
            RecordingsRows(first)
            LiveTvRecordingRows(settings, recordings::update)
        }
        SideMenuPages.SPORTS -> {
            val sports: SportsViewModel = hiltViewModel()
            SportsRows(first)
            SportsTeamsGroup(sports, onTeams = { arrange -> onLeave { if (arrange) SportsLaunch.openArrange() else SportsLaunch.openPicker() } })
            SportsWatchingGroup(sports)
            SportsRemindersGroup(sports)
            SportsChannelsGroup(sports)
            SportsReplaysGroup(sports)
        }
        SideMenuPages.ON_DEMAND -> {
            val titles: LiveTvSettingsViewModel = hiltViewModel()
            val settings by titles.settings.collectAsStateWithLifecycle()
            OnDemandRows(first)
            LiveTvBrowsingRows(settings, titles::update)
            val status by titles.onDemand.status.collectAsStateWithLifecycle()
            SettingsActionRow(
                stringResource(R.string.iptv_settings_update_movies_series_now), null,
                value = if (status.loading) status.message ?: stringResource(R.string.iptv_settings_importing_movies_and_series) else null,
                onClick = { titles.onDemand.refreshNow() }
            )
        }
        SideMenuPages.DOWNLOADS -> DownloadsRows(first)
        SideMenuPages.YOUTUBE -> if (pageOwner != null) {
            val videos: YouTubeViewModel = hiltViewModel(pageOwner)
            NuTubeRows(hiltViewModel(), videos, first, onAll)
            NuTubeSettingsGroups(advanced = true)
        }
        SideMenuPages.MUSIC, SideMenuPages.RADIO -> MusicRows(first, radio = page == SideMenuPages.RADIO)
    }
    remember(page) { CardPage.entries.firstOrNull { it.route == SidebarPageMenuRequest.routeOf(page) } }?.let {
        NarrowSettingsGroup(stringResource(R.string.panel_group_cards)) { OwnCardRows(it) }
    }
}

@Composable
internal fun HomeRows(
    s: LayoutSettingsUiState,
    first: FocusRequester,
    canReorder: Boolean,
    onOpen: (String) -> Unit,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    PanelRow(
        stringResource(R.string.panel_home_layout), Modifier.focusRequester(first),
        stringResource(
            when (s.selectedLayout) {
                HomeLayout.CLASSIC -> R.string.layout_classic
                HomeLayout.GRID -> R.string.layout_grid
                HomeLayout.MODERN -> R.string.layout_modern
            }
        ),
    ) { onEvent(LayoutSettingsEvent.SelectLayout(HomeLayout.entries.after(s.selectedLayout))) }
    if (canReorder) PanelRow(stringResource(R.string.panel_home_rows), note = R.string.panel_note_home_rows) { onOpen(Screen.CatalogOrder.route) }
    PanelRow(stringResource(R.string.collections_card_title), note = R.string.panel_note_collections) { onOpen(Screen.Collections.route) }
    val modern = s.selectedLayout == HomeLayout.MODERN
    if (modern) {
        val on = s.modernHeroFullScreenBackdropEnabled
        PanelSwitch(stringResource(R.string.panel_home_backdrop), on, note = R.string.panel_note_home_backdrop) {
            onEvent(LayoutSettingsEvent.SetModernHeroFullScreenBackdropEnabled(!on))
        }
    } else PanelSwitch(stringResource(R.string.panel_home_hero), s.heroSectionEnabled, note = R.string.panel_note_home_hero) {
        onEvent(LayoutSettingsEvent.SetHeroSectionEnabled(!s.heroSectionEnabled))
    }
    val labels = if (modern) s.modernPosterLabelsEnabled else s.posterLabelsEnabled
    PanelSwitch(stringResource(R.string.panel_home_labels), labels, note = R.string.panel_note_home_labels) {
        onEvent(if (modern) LayoutSettingsEvent.SetModernPosterLabelsEnabled(!labels) else LayoutSettingsEvent.SetPosterLabelsEnabled(!labels))
    }
    val ratings = s.homeImdbRatingsVisibility.showRatings
    PanelSwitch(stringResource(R.string.panel_home_ratings), ratings, note = R.string.panel_note_home_ratings) {
        onEvent(LayoutSettingsEvent.SetHomeImdbRatingsVisibility(if (ratings) HomeImdbRatingsVisibility.HIDE_ALL else HomeImdbRatingsVisibility.SHOW_ALL))
    }
    PanelSwitch(stringResource(R.string.panel_home_unreleased), s.hideUnreleasedContent, note = R.string.panel_note_home_unreleased) {
        onEvent(LayoutSettingsEvent.SetHideUnreleasedContent(!s.hideUnreleasedContent))
    }
}

/** The rest of Home, in the groups it has in Settings on a phone (LayoutSettingsScreen.kt). */
@Composable
internal fun HomeMoreRows(s: LayoutSettingsUiState, onEvent: (LayoutSettingsEvent) -> Unit) {
    NarrowSettingsGroup(stringResource(R.string.panel_group_size)) { LayoutHomeLayoutSection(s, onEvent) }
    NarrowSettingsGroup(stringResource(R.string.panel_group_rows)) { LayoutHomeContentSection(s, onEvent) }
    NarrowSettingsGroup(stringResource(LayoutSection.CONTINUE_WATCHING.title)) { LayoutContinueWatchingSection(s, onEvent) }
    if (s.focusedPosterHasOptions()) NarrowSettingsGroup(stringResource(LayoutSection.FOCUSED_POSTER.title)) { LayoutFocusedPosterSection(s, onEvent) }
    NarrowSettingsGroup(stringResource(LayoutSection.POSTER_CARD.title)) { LayoutPosterCardSection(s, onEvent) }
}

@Composable
private fun DiscoverRows(first: FocusRequester, onOpen: (String) -> Unit, viewModel: DiscoverRatingViewModel = hiltViewModel()) {
    val profile by viewModel.loadedProfile.collectAsStateWithLifecycle()
    PanelRow(stringResource(R.string.discover_your_taste), Modifier.focusRequester(first), note = R.string.panel_note_taste) {
        onOpen(Screen.DiscoverTaste.route)
    }
    PanelRow(stringResource(R.string.discover_picks_quick_title), note = R.string.panel_note_pick_five) { onOpen(Screen.DiscoverQuickStart.route) }
    val s = profile?.settings ?: return
    PanelSwitch(stringResource(R.string.panel_discover_country), s.countryShelf, note = R.string.panel_note_country) {
        viewModel.updateSettings { it.copy(countryShelf = !it.countryShelf) }
    }
    PanelSwitch(stringResource(R.string.discover_row_picked), s.pickedRow, note = R.string.panel_note_picked) {
        viewModel.updateSettings { it.copy(pickedRow = !it.pickedRow) }
    }
    PanelSwitch(stringResource(R.string.panel_discover_because), s.becauseRow, note = R.string.panel_note_picked) {
        viewModel.updateSettings { it.copy(becauseRow = !it.becauseRow) }
    }
    PanelSwitch(stringResource(R.string.discover_ratings_enabled), s.ratingsEnabled, note = R.string.panel_note_ratings) {
        viewModel.updateSettings { it.copy(ratingsEnabled = !it.ratingsEnabled) }
    }
    val trackers by viewModel.trackerSignedIn.collectAsStateWithLifecycle()
    if (s.ratingsEnabled) DiscoverRatingRows(s, trackers, viewModel)
    DiscoverHomeGroup(s, viewModel)
    DiscoverTuneGroup(s, viewModel)
}

@Composable
private fun AppsRows(first: FocusRequester) {
    val context = LocalContext.current
    val tileShape = rememberAppTileShape()
    val menuShape = rememberAppTileShape(menu = true)
    val nameMode = rememberAppNameMode()
    val size = rememberAppsRowSize()
    var onHome by remember { mutableStateOf(AppsRowVisibility.shown(context)) }
    remember(context) { AppsRowOrientation.ensureLoaded(context); AppsRowBackdropStore.ensureLoaded(context) }
    val orientation by AppsRowOrientation.value.collectAsState()
    val background by AppsRowBackdropStore.mode.collectAsState()
    var pickingStyleFor by remember { mutableStateOf<Boolean?>(null) } // As in Settings: true this page, false Home's row
    PanelRow(stringResource(R.string.panel_apps_page_style), Modifier.focusRequester(first), menuShape.label()) { pickingStyleFor = true }
    PanelSwitch(stringResource(R.string.panel_apps_on_home), onHome, note = R.string.panel_note_apps_on_home) {
        onHome = !onHome
        AppsRowVisibility.set(context, onHome)
    }
    if (onHome) {
        PanelRow(stringResource(R.string.panel_apps_home_style), value = tileShape.label()) { pickingStyleFor = false }
        if (tileShape.usesIcon && tileShape != AppTileShape.PILL) PanelRow(
            stringResource(R.string.launcher_settings_app_names), value = nameMode.label(),
        ) { AppNameModeStore.set(context, AppNameMode.entries.after(nameMode)) }
        PanelRow(stringResource(R.string.panel_apps_size), value = size.label()) { AppsRowSize.set(context, AppsRowSize.entries.after(size)) }
        PanelRow(
            stringResource(R.string.launcher_settings_row_orientation),
            value = stringResource(
                if (orientation.landscape) R.string.launcher_settings_row_orientation_landscape else R.string.launcher_settings_row_orientation_portrait
            ),
        ) { AppsRowOrientation.set(context, AppsRowOrientation.entries.after(orientation)) }
    }
    PanelRow(stringResource(R.string.panel_apps_background), value = background.label()) {
        AppsRowBackdropStore.setMode(context, AppsBackdropMode.entries.after(background))
    }
    pickingStyleFor?.let { menu ->
        AppTileStyleDialog(
            title = stringResource(if (menu) R.string.launcher_settings_menu_tile_style else R.string.launcher_settings_tile_style),
            options = TILE_STYLES,
            selected = if (menu) menuShape else tileShape,
            label = { it.label() },
            onSelect = { AppTileShapeStore.set(context, it, menu); pickingStyleFor = null },
            onDismiss = { pickingStyleFor = null }
        )
    }
}

@Composable
private fun LiveTvRows(first: FocusRequester, viewModel: LiveTvSettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val s by viewModel.settings.collectAsStateWithLifecycle()
    PanelRow(
        stringResource(R.string.panel_live_opens_on), Modifier.focusRequester(first),
        stringResource(when (s.openLiveTvTab) { "channels" -> R.string.mui_channels; "last" -> R.string.mui_set_open_tab_last; else -> R.string.mui_guide }),
    ) { viewModel.update { it.copy(openLiveTvTab = modernNext(it.openLiveTvTab, listOf("guide", "channels", "last"))) } }
    PanelRow(stringResource(R.string.panel_live_size), value = modernOptionLabel(context, s.modernSize)) {
        viewModel.update { it.copy(modernSize = modernNext(it.modernSize, listOf("compact", "default", "large", "xlarge"))) }
    }
    PanelSwitch(stringResource(R.string.panel_live_info), s.showProgramDetails, note = R.string.panel_note_live_info) {
        viewModel.update { it.copy(showProgramDetails = !it.showProgramDetails) }
    }
    PanelSwitch(stringResource(R.string.panel_live_preview), s.showPreview, note = R.string.panel_note_live_preview) {
        viewModel.update { it.copy(showPreview = !it.showPreview) }
    }
    PanelSwitch(stringResource(R.string.panel_live_last), s.resumeLastInPreview, note = R.string.panel_note_live_last) {
        viewModel.update { it.copy(resumeLastInPreview = !it.resumeLastInPreview) }
    }
    PanelSwitch(stringResource(R.string.panel_live_on_home), s.keepLiveOnHome, note = R.string.panel_note_live_on_home) {
        viewModel.update { it.copy(keepLiveOnHome = !it.keepLiveOnHome) }
    }
    LiveTvGuideLayoutRows(s, viewModel::update)
    LiveTvWatchingRows(s, viewModel::update)
}

@Composable
private fun MusicRows(first: FocusRequester, radio: Boolean) {
    val session = LocalMediaAccess.current?.music ?: return
    val open by MusicRuntime.open.collectAsStateWithLifecycle()
    Column(Modifier.focusRequester(first).focusGroup()) {
        key(session) {
            com.nuvio.tv.music.MusicSettingsBody(
                profile = session.profile,
                runtime = open?.takeIf { it.profile == session.profile },
                quick = radio, // A station has no need for what is about songs
                radio = radio,
                choice = { title, _, options, selected, onSelect ->
                    PanelRow(title, value = options.getOrElse(selected) { "" }) { if (options.isNotEmpty()) onSelect((selected + 1) % options.size) }
                },
                action = { title, _, value, modifier, onClick -> PanelRow(title, modifier, value, onClick = onClick) },
                group = { title, content -> NarrowSettingsGroup(title.takeUnless { radio }, content) },
            )
        }
    }
}

private fun <T> List<T>.after(current: T): T = this[(indexOf(current) + 1) % size]
