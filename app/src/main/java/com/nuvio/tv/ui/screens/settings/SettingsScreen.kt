@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.VideoSettings
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import com.nuvio.tv.ui.util.isRtlLayout
import com.nuvio.tv.ui.screens.party.PartyViewModel
import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.activity.compose.BackHandler
import androidx.annotation.RawRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.domain.model.SettingsUiStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

internal enum class SettingsSectionDestination {
    Inline,
    External
}

internal data class SettingsSectionSpec(
    val category: SettingsCategory,
    val title: String,
    val icon: ImageVector? = null,
    @param:RawRes val rawIconRes: Int? = null,
    val destination: SettingsSectionDestination
)

private const val SETTINGS_DETAIL_FOCUS_DELAY_MS = 120L
// The rail gets the same treatment as the options pane: bring the item into view, then keep
// asking for a short while as it settles.
private const val SETTINGS_RAIL_FOCUS_RETRY_WINDOW_MS = 200L

/**
 * Stands for "no attempt handed focus to the rail container". Attempts are numbered from one, so
 * this has to sit outside that range: at zero it matches the number the counter starts on, and the
 * first time the rail takes focus the mark reads as set and the restoration is skipped.
 */
private const val NO_RAIL_FALLBACK = -1L
private const val SETTINGS_RAIL_SELECT_SETTLE_MS = 250L // Fork: see the rail's select effect
private const val SETTINGS_DETAIL_ANIM_IN_DURATION_MS = 200
private const val SETTINGS_DETAIL_ANIM_OUT_DURATION_MS = 180

// The focus window has two parts: SETTINGS_DETAIL_FOCUS_DELAY_MS before the first request, then
// this long retrying once per frame (stopping as soon as it lands), before focus falls back to a
// directional move. At least the enter animation, and long enough for a page's first opening
// (OneTube, Launcher), which can take longer than that to lay out: the fallback move then landed
// on the rail's next section. Timed rather than counted in frames since that assumes a refresh rate.
// Fork: a slow TV box can take several seconds to lay out a page on its first opening (issue: Launcher
// Settings landing on Remote & Buttons), so wait longer, stop as soon as the user presses a key, and never
// fall back to a guessed direction for a page that has its own focus target.
private const val SETTINGS_DETAIL_FOCUS_RETRY_WINDOW_MS = 4000 // well past SETTINGS_DETAIL_ANIM_IN_DURATION_MS
private const val SETTINGS_SEARCH_JUMP_TIMEOUT_MS = 2500L

private sealed interface ExperienceModeLoadState {
    data object Loading : ExperienceModeLoadState
    data class Loaded(val mode: ExperienceMode?) : ExperienceModeLoadState
}

@Composable
internal fun settingsSectionSpec(category: SettingsCategory, essentialMode: Boolean): SettingsSectionSpec = when (category) {
    SettingsCategory.SEARCH -> SettingsSectionSpec(category, stringResource(R.string.main_settings_search_title), Icons.Default.Search, destination = SettingsSectionDestination.Inline)
    SettingsCategory.ACCOUNT -> SettingsSectionSpec(category, stringResource(R.string.settings_account_profiles_title), Icons.Default.Person, destination = SettingsSectionDestination.Inline)
    SettingsCategory.PROFILES -> SettingsSectionSpec(category, stringResource(R.string.settings_profiles), Icons.Default.People, destination = SettingsSectionDestination.Inline)
    SettingsCategory.SHARING -> SettingsSectionSpec(category, stringResource(R.string.settings_sync_title), Icons.Default.Sync, destination = SettingsSectionDestination.Inline)
    SettingsCategory.WATCH_PARTY -> SettingsSectionSpec(category, stringResource(R.string.party_title), Icons.Rounded.Groups, destination = SettingsSectionDestination.Inline)
    SettingsCategory.APPEARANCE -> SettingsSectionSpec(category, stringResource(R.string.settings_theme), Icons.Default.Palette, destination = SettingsSectionDestination.Inline)
    SettingsCategory.HOME_HEADER -> SettingsSectionSpec(category, stringResource(R.string.settings_home_header), Icons.Default.Dashboard, destination = SettingsSectionDestination.Inline)
    SettingsCategory.HOME_APPS -> SettingsSectionSpec(category, stringResource(R.string.settings_home_apps), Icons.Default.Apps, destination = SettingsSectionDestination.Inline)
    SettingsCategory.HOME_CONTINUE_WATCHING -> SettingsSectionSpec(category, stringResource(R.string.layout_section_continue_watching), Icons.Default.History, destination = SettingsSectionDestination.Inline)
    SettingsCategory.HOME_ROWS -> SettingsSectionSpec(category, stringResource(R.string.settings_home_rows), Icons.Default.Reorder, destination = SettingsSectionDestination.Inline)
    SettingsCategory.HOME_POSTERS -> SettingsSectionSpec(category, stringResource(R.string.settings_home_posters), Icons.Default.PhotoLibrary, destination = SettingsSectionDestination.Inline)
    SettingsCategory.DETAIL_PAGE -> SettingsSectionSpec(category, stringResource(R.string.settings_detail_page), Icons.Default.Description, destination = SettingsSectionDestination.Inline)
    SettingsCategory.STREAM_LIST -> SettingsSectionSpec(category, stringResource(R.string.settings_stream_list), Icons.AutoMirrored.Filled.ViewList, destination = SettingsSectionDestination.Inline)
    SettingsCategory.AMBIENT -> SettingsSectionSpec(category, stringResource(R.string.ambient_mode_title), Icons.Default.Wallpaper, destination = SettingsSectionDestination.Inline)
    SettingsCategory.ADDONS -> SettingsSectionSpec(category, stringResource(R.string.settings_addons_plugins), Icons.Default.Extension, destination = SettingsSectionDestination.Inline)
    SettingsCategory.MEDIA_SERVERS -> SettingsSectionSpec(category, stringResource(R.string.settings_media_servers), Icons.Default.Dns, destination = SettingsSectionDestination.Inline)
    SettingsCategory.DEBRID -> SettingsSectionSpec(category, stringResource(R.string.settings_debrid_cloud), Icons.Default.CloudDownload, destination = SettingsSectionDestination.Inline)
    SettingsCategory.USENET -> SettingsSectionSpec(category, stringResource(R.string.usenet_title), Icons.Default.Storage, destination = SettingsSectionDestination.Inline)
    SettingsCategory.INFO_RATINGS -> SettingsSectionSpec(category, stringResource(R.string.settings_info_ratings), Icons.Default.Star, destination = SettingsSectionDestination.Inline)
    SettingsCategory.PLAYBACK -> SettingsSectionSpec(category, stringResource(if (essentialMode) R.string.settings_playback else R.string.playback_section_player_title), Icons.Rounded.PlayArrow, destination = SettingsSectionDestination.Inline)
    SettingsCategory.STREAM_SELECTION -> SettingsSectionSpec(category, stringResource(R.string.playback_section_stream_selection), Icons.AutoMirrored.Filled.PlaylistPlay, destination = SettingsSectionDestination.Inline)
    SettingsCategory.AUDIO -> SettingsSectionSpec(category, stringResource(R.string.audio_section), Icons.AutoMirrored.Filled.VolumeUp, destination = SettingsSectionDestination.Inline)
    SettingsCategory.SUBTITLES -> SettingsSectionSpec(category, stringResource(R.string.playback_section_subtitles), Icons.Default.Subtitles, destination = SettingsSectionDestination.Inline)
    SettingsCategory.SKIP_UP_NEXT -> SettingsSectionSpec(category, stringResource(R.string.settings_skip_up_next), Icons.Default.FastForward, destination = SettingsSectionDestination.Inline)
    SettingsCategory.PICTURE -> SettingsSectionSpec(category, stringResource(R.string.settings_picture), Icons.Default.VideoSettings, destination = SettingsSectionDestination.Inline)
    SettingsCategory.PLAYBACK_ADVANCED -> SettingsSectionSpec(category, stringResource(R.string.settings_playback_advanced), Icons.Default.Memory, destination = SettingsSectionDestination.Inline)
    SettingsCategory.P2P -> SettingsSectionSpec(category, stringResource(R.string.settings_p2p_title), Icons.Default.Hub, destination = SettingsSectionDestination.Inline)
    SettingsCategory.TRACKING -> SettingsSectionSpec(category, stringResource(R.string.settings_tracking_title), Icons.Default.Sync, destination = SettingsSectionDestination.Inline)
    SettingsCategory.DEFAULT_LAUNCHER -> SettingsSectionSpec(category, stringResource(R.string.launcher_settings_section_home), Icons.Default.Home, destination = SettingsSectionDestination.Inline)
    SettingsCategory.YOUTUBE -> SettingsSectionSpec(category, "nuTube", Icons.Default.PlayCircle, destination = SettingsSectionDestination.Inline)
    SettingsCategory.MUSIC -> SettingsSectionSpec(category, stringResource(R.string.settings_music), Icons.Default.MusicNote, destination = SettingsSectionDestination.Inline)
    SettingsCategory.MUSIC_ACCOUNTS -> SettingsSectionSpec(category, stringResource(R.string.settings_music_accounts), Icons.Default.Link, destination = SettingsSectionDestination.Inline)
    SettingsCategory.LAUNCHER_BUTTONS -> SettingsSectionSpec(category, stringResource(R.string.settings_button_mapper), Icons.Default.SettingsRemote, destination = SettingsSectionDestination.Inline)
    SettingsCategory.VPN -> SettingsSectionSpec(category, stringResource(R.string.settings_network_vpn), Icons.Default.Shield, destination = SettingsSectionDestination.Inline)
    SettingsCategory.GENERAL -> SettingsSectionSpec(category, stringResource(R.string.settings_advanced_general), Icons.Default.Tune, destination = SettingsSectionDestination.Inline)
    SettingsCategory.PERFORMANCE -> SettingsSectionSpec(category, stringResource(R.string.settings_performance), Icons.Default.Speed, destination = SettingsSectionDestination.Inline)
    SettingsCategory.UPDATES -> SettingsSectionSpec(category, stringResource(R.string.settings_updates), Icons.Default.SystemUpdate, destination = SettingsSectionDestination.Inline)
    SettingsCategory.ABOUT -> SettingsSectionSpec(category, stringResource(R.string.settings_about_diagnostics), Icons.Default.Info, destination = SettingsSectionDestination.Inline)
    SettingsCategory.DEBUG -> SettingsSectionSpec(category, stringResource(R.string.settings_debug), Icons.Default.BugReport, destination = SettingsSectionDestination.Inline)
    // Live TV fork
    SettingsCategory.LIVE_TV -> SettingsSectionSpec(category, stringResource(R.string.iptv_settings_playlists_guides), Icons.Default.LiveTv, destination = SettingsSectionDestination.Inline)
    SettingsCategory.LIVE_CHANNELS -> SettingsSectionSpec(category, stringResource(R.string.settings_live_channels), Icons.Default.Folder, destination = SettingsSectionDestination.Inline)
    SettingsCategory.LIVE_GUIDE -> SettingsSectionSpec(category, stringResource(R.string.iptv_settings_guide), Icons.Default.GridView, destination = SettingsSectionDestination.Inline)
    SettingsCategory.LIVE_WATCHING -> SettingsSectionSpec(category, stringResource(R.string.settings_live_watching), Icons.Default.Tv, destination = SettingsSectionDestination.Inline)
    SettingsCategory.RECORDINGS -> SettingsSectionSpec(category, stringResource(R.string.iptv_settings_recordings), Icons.Default.FiberManualRecord, destination = SettingsSectionDestination.Inline)
    SettingsCategory.PARENTAL -> SettingsSectionSpec(category, stringResource(R.string.iptv_settings_parental_controls), Icons.Default.Lock, destination = SettingsSectionDestination.Inline)
    SettingsCategory.ON_DEMAND -> SettingsSectionSpec(category, stringResource(R.string.iptv_settings_on_demand), Icons.Default.Movie, destination = SettingsSectionDestination.Inline)
    SettingsCategory.SPORTS -> SettingsSectionSpec(category, "Sports", Icons.Default.EmojiEvents, destination = SettingsSectionDestination.Inline)
    SettingsCategory.SIDE_MENU -> SettingsSectionSpec(category, stringResource(R.string.settings_side_menu), Icons.Default.Menu, destination = SettingsSectionDestination.Inline)
    SettingsCategory.CALENDAR -> SettingsSectionSpec(category, "Calendar", Icons.Default.DateRange, destination = SettingsSectionDestination.Inline)
}

/** The menu's item for a whole group, when its pages are tabs. */
@Composable
private fun settingsGroupSpec(page: SettingsSectionSpec): SettingsSectionSpec {
    val group = page.category.group
    val icon = when (group) {
        SettingsRailGroup.SEARCH -> return page
        SettingsRailGroup.ACCOUNT -> Icons.Default.Person
        SettingsRailGroup.HOME -> Icons.Default.Home
        SettingsRailGroup.LOOK -> Icons.Default.Palette
        SettingsRailGroup.PLAYBACK -> Icons.Default.PlayCircle
        SettingsRailGroup.SOURCES -> Icons.Default.Extension
        SettingsRailGroup.LIVE -> Icons.Default.LiveTv
        SettingsRailGroup.MUSIC -> Icons.Default.LibraryMusic
        SettingsRailGroup.REMOTE -> Icons.Default.SettingsRemote
        SettingsRailGroup.SYSTEM -> Icons.Default.Settings
    }
    return SettingsSectionSpec(page.category, group.title?.let { stringResource(it) } ?: page.title, icon, destination = SettingsSectionDestination.Inline)
}

@Composable
fun SettingsScreen(
    showBuiltInHeader: Boolean = true,
    onNavigateToSportsTeams: () -> Unit = {},
    onNavigateToAddons: () -> Unit = {},
    onNavigateToPlugins: () -> Unit = {},
    onNavigateToCollections: () -> Unit = {},
    onNavigateToAuthQrSignIn: () -> Unit = {},
    onNavigateToManageProfiles: () -> Unit = {},
    onNavigateToSupportersContributors: () -> Unit = {},
    onNavigateToLicensesAttributions: () -> Unit = {},
    onNavigateToWatchParty: () -> Unit = {},
    profileViewModel: ProfileSettingsViewModel = hiltViewModel(),
    experienceModeViewModel: ExperienceModeSettingsViewModel = hiltViewModel(),
    themeViewModel: ThemeSettingsViewModel = hiltViewModel(),
    partyViewModel: PartyViewModel = hiltViewModel()
) {
    val isPrimaryProfileActive by profileViewModel.isPrimaryProfileActive.collectAsStateWithLifecycle()
    val isAddonManagementReadOnly by profileViewModel.isAddonManagementReadOnly.collectAsStateWithLifecycle()
    val isWatchPartyAvailable by partyViewModel.party.available.collectAsStateWithLifecycle()
    val experienceModeState by remember(experienceModeViewModel) {
        experienceModeViewModel.mode.map<ExperienceMode?, ExperienceModeLoadState> {
            ExperienceModeLoadState.Loaded(it)
        }
    }.collectAsStateWithLifecycle(initialValue = ExperienceModeLoadState.Loading)
    val loadedExperienceMode = (experienceModeState as? ExperienceModeLoadState.Loaded)?.mode
    val experienceModeLoaded = experienceModeState is ExperienceModeLoadState.Loaded

    val settingsTabs by themeViewModel.settingsTabs.collectAsStateWithLifecycle(initialValue = null)

    if (!experienceModeLoaded || settingsTabs == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NuvioTheme.colors.Background)
        )
        return
    }

    val isEssentialMode = loadedExperienceMode == ExperienceMode.ESSENTIAL

    val mobileSettingsView = com.nuvio.tv.mobile.rememberIsMobileView()
    val visibleCategories = remember(isPrimaryProfileActive, isEssentialMode, isWatchPartyAvailable, mobileSettingsView) {
        visibleSettingsCategories(
            isPrimaryProfile = isPrimaryProfileActive,
            isEssentialMode = isEssentialMode,
            isDebugBuild = BuildConfig.IS_DEBUG_BUILD,
            isWatchPartyAvailable = isWatchPartyAvailable,
            isMobileView = mobileSettingsView,
            hasInAppUpdates = AppFeaturePolicy.inAppUpdatesEnabled
        ).filter { !mobileSettingsView || it != SettingsCategory.DEFAULT_LAUNCHER && it != SettingsCategory.LAUNCHER_BUTTONS && it != SettingsCategory.SIDE_MENU && it != SettingsCategory.HOME_APPS } // A phone has no launcher role or remote buttons
    }
    val visibleSections = visibleCategories.map { category -> settingsSectionSpec(category, isEssentialMode) }
    // The phone keeps its own list of every page.
    val tabsLayout = settingsTabs == true && !mobileSettingsView
    val menuSections = visibleCategories.menuItems(tabsLayout)
        .map { category -> visibleSections.first { it.category == category } }
        .map { if (tabsLayout) settingsGroupSpec(it) else it }
    fun menuItemOf(category: SettingsCategory) = visibleCategories.menuItemOf(category, tabsLayout)

    val isRtl = isRtlLayout()
    val isHorizonStyle = NuvioTheme.settingsUiStyle == SettingsUiStyle.HORIZON || com.nuvio.tv.mobile.rememberIsMobileView() // Phone uses the top tab rail
    // A page that sent the user here for one section (OneTube's gear, Home's Launcher settings) opens on it
    // from the first frame, rather than showing the first section and then moving.
    val launchCategory = remember {
        com.nuvio.tv.launcher.SettingsCategoryLaunch.pending.value?.takeIf { wanted -> visibleSections.any { it.category == wanted } }
    }
    var selectedCategory by rememberSaveable {
        mutableStateOf(
            launchCategory
                ?: visibleSections.firstOrNull { it.category != SettingsCategory.SEARCH }?.category ?: SettingsCategory.APPEARANCE
        )
    }
    // Settings kept from an earlier visit (the section last open) would win over the requested one for the first
    // frames: put the requested one in before anything is drawn.
    remember(launchCategory) { if (launchCategory != null) selectedCategory = launchCategory }
    var mobileDetailOpen by rememberSaveable { mutableStateOf(false) } // Phone shows a list first
    // One per section for the screen's life: made again when a section appeared late (Watch Party, on the first
    // visit), a focus attempt still holding the old ones missed and the rail stepped on to the section below.
    val railFocusRequesters = remember { SettingsCategory.entries.associateWith { FocusRequester() } }
    val contentFocusRequesters = remember {
        mapOf(
            SettingsCategory.SEARCH to FocusRequester(),
            SettingsCategory.APPEARANCE to FocusRequester(),
            SettingsCategory.PROFILES to FocusRequester(),
            SettingsCategory.SHARING to FocusRequester(),
            SettingsCategory.WATCH_PARTY to FocusRequester(),
            SettingsCategory.HOME_HEADER to FocusRequester(),
            SettingsCategory.HOME_APPS to FocusRequester(),
            SettingsCategory.HOME_CONTINUE_WATCHING to FocusRequester(),
            SettingsCategory.HOME_ROWS to FocusRequester(),
            SettingsCategory.HOME_POSTERS to FocusRequester(),
            SettingsCategory.DETAIL_PAGE to FocusRequester(),
            SettingsCategory.STREAM_LIST to FocusRequester(),
            SettingsCategory.AMBIENT to FocusRequester(),
            SettingsCategory.ADDONS to FocusRequester(),
            SettingsCategory.MEDIA_SERVERS to FocusRequester(),
            SettingsCategory.DEBRID to FocusRequester(),
            SettingsCategory.USENET to FocusRequester(),
            SettingsCategory.INFO_RATINGS to FocusRequester(),
            SettingsCategory.TRACKING to FocusRequester(),
            SettingsCategory.LIVE_TV to FocusRequester(),
            SettingsCategory.LIVE_CHANNELS to FocusRequester(),
            SettingsCategory.LIVE_GUIDE to FocusRequester(),
            SettingsCategory.LIVE_WATCHING to FocusRequester(),
            SettingsCategory.RECORDINGS to FocusRequester(),
            SettingsCategory.PARENTAL to FocusRequester(),
            SettingsCategory.ON_DEMAND to FocusRequester(),
            SettingsCategory.SPORTS to FocusRequester(),
            SettingsCategory.VPN to FocusRequester(),
            SettingsCategory.SIDE_MENU to FocusRequester(),
            SettingsCategory.CALENDAR to FocusRequester(),
            SettingsCategory.LAUNCHER_BUTTONS to FocusRequester(),
            SettingsCategory.YOUTUBE to FocusRequester(),
            SettingsCategory.PLAYBACK to FocusRequester(),
            SettingsCategory.STREAM_SELECTION to FocusRequester(),
            SettingsCategory.AUDIO to FocusRequester(),
            SettingsCategory.SUBTITLES to FocusRequester(),
            SettingsCategory.SKIP_UP_NEXT to FocusRequester(),
            SettingsCategory.PICTURE to FocusRequester(),
            SettingsCategory.PLAYBACK_ADVANCED to FocusRequester(),
            SettingsCategory.P2P to FocusRequester(),
            SettingsCategory.DEFAULT_LAUNCHER to FocusRequester(),
            SettingsCategory.MUSIC to FocusRequester(),
            SettingsCategory.MUSIC_ACCOUNTS to FocusRequester(),
            SettingsCategory.GENERAL to FocusRequester(),
            SettingsCategory.PERFORMANCE to FocusRequester(),
            SettingsCategory.UPDATES to FocusRequester(),
            SettingsCategory.ABOUT to FocusRequester(),
            SettingsCategory.ACCOUNT to FocusRequester()
        )
    }
    val railContainerFocusRequester = remember { FocusRequester() }
    var pendingContentFocusCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var pendingContentFocusRequestId by remember { mutableLongStateOf(0L) }
    // The request that goes to the group's tabs instead of into the page: entering a group from the menu.
    var pendingTabsRequestId by remember { mutableLongStateOf(-1L) }
    val tabFocusRequester = remember { FocusRequester() }
    var tabsHaveFocus by remember { mutableStateOf(false) }
    // The tab focus is on until its page shows, a moment later.
    var restingTab by remember { mutableStateOf<SettingsCategory?>(null) }
    val pageHeaders = remember { SettingsCategory.entries.associateWith { SettingsPageHeader() } }
    // Saveable so it survives a trip out to one of the screens a category opens. The pane bounces
    // focus back to the rail whenever it gains focus while this is false, so a plain remember made
    // every return from those screens land on the rail rather than where the user had been.
    var allowDetailAutofocus by rememberSaveable { mutableStateOf(false) }
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    // From the first frame when Settings was opened for one setting (a gear panel tile).
    var searchJump by remember {
        mutableStateOf(com.nuvio.tv.launcher.SettingsCategoryLaunch.pendingJump?.takeIf { it.destination.category == launchCategory })
    }
    var returnToSearch by remember { mutableStateOf(false) }
    val openCategory: (SettingsCategory) -> Unit = { category ->
        searchJump = null
        returnToSearch = false
        allowDetailAutofocus = true
        selectedCategory = category
        pendingContentFocusCategory = category
        pendingContentFocusRequestId += 1L
    }
    val openSearchResult: (SettingsSearchResult) -> Unit = { result ->
        searchJump = result.destination?.let { SettingsSearchJump(it, result.title) }
        returnToSearch = true
        allowDetailAutofocus = true
        selectedCategory = result.category
        pendingContentFocusCategory = result.category.takeIf { searchJump == null }
        pendingContentFocusRequestId += 1L
    }
    val searchPane: @Composable () -> Unit = {
        MainSettingsSearch(
            query = settingsQuery,
            onQueryChange = { settingsQuery = it },
            categories = visibleSections.filter { it.category != SettingsCategory.SEARCH }.associate { it.category to it.title },
            essentialMode = isEssentialMode,
            initialFocusRequester = contentFocusRequesters.getValue(SettingsCategory.SEARCH),
            onResult = openSearchResult
        )
    }
    var detailHasFocus by remember { mutableStateOf(false) }
    // The rail item that last had focus. Not the same as the selected category: an external
    // category such as tracking never becomes the selected one, and moving along the rail without
    // opening anything does not change it either. Saveable so returning from the sidebar, or from
    // a screen a category opened, comes back to the item the user left from.
    var railFocusCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    // The rail's item kept from the last visit (Remotes & Buttons, say) would otherwise be the one focus goes back
    // to, and focusing it opens it: the requested section is the rail's item too.
    remember(launchCategory) { if (launchCategory != null) railFocusCategoryName = launchCategory.name }
    // A section asked for by another page is held, by name, until the user presses a key: until then focus landing on
    // another rail item (however it gets there) can't open that item, and is sent back to the asked-for one.
    var launchHold by remember { mutableStateOf(launchCategory) }
    val keyPresses = remember { longArrayOf(0L) } // Fork: counts the user's key presses; a focus wait stops on one
    val railFocusCategory = railFocusCategoryName
        ?.let { name -> SettingsCategory.entries.firstOrNull { it.name == name } }
        // The name surviving is not enough. Which categories the rail shows depends on the profile
        // and on essential mode, so the one that was left can be gone by the time it is returned
        // to. Restoring to it would spend the whole retry window on an item that is not there.
        ?.takeIf { category -> visibleSections.any { it.category == category } }
        .let { menuItemOf(it ?: selectedCategory) }
    // Already scrolled to that section's place in the list, so nothing scrolls on the way in.
    val railListState = rememberLazyListState(
        initialFirstVisibleItemIndex = launchCategory?.let { c -> (menuSections.indexOfFirst { it.category == menuItemOf(c) } - 3).coerceAtLeast(0) } ?: 0
    )
    val railScope = rememberCoroutineScope()
    // Same for the side list's kept scroll position.
    remember(launchCategory) {
        launchCategory?.let { c -> railListState.requestScrollToItem((menuSections.indexOfFirst { it.category == menuItemOf(c) } - 3).coerceAtLeast(0)) }
    }

    // The rail is a lazy list, so an item that has scrolled out of view has no attached requester
    // and cannot take focus. Bring it back into view first, then ask, retrying while it composes.
    // Without this, restoring to a scrolled out item silently failed and focus was left to the
    // geometric search, which is how coming back from the sidebar landed on the wrong item.
    var railHadFocus by remember { mutableStateOf(false) }
    var railFocusJob by remember { mutableStateOf<Job?>(null) }
    // The attempt whose fallback handed focus to the rail container, or 0. The container gaining
    // focus is what triggers a restoration, so without this the fallback asks for the same
    // unavailable item again instead of ending the attempt. Numbered rather than a flag so a
    // newer attempt cannot inherit an older one's mark.
    var railFallbackAttempt by remember { mutableLongStateOf(NO_RAIL_FALLBACK) }
    // The category an attempt is currently working towards, so that item can end the attempt when
    // it takes focus by any route. Only that item: cancelling on any other is how an earlier
    // version let the rail's own choice of child kill a restoration and drift away from the user.
    var railRestoringCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    // Identifies an attempt. Cancellation is cooperative, so a stopped attempt can still run as
    // far as its next suspension point, and without this its cleanup would clear state belonging
    // to the attempt that replaced it.
    var railFocusAttempt by remember { mutableLongStateOf(0L) }
    val focusRailCategory: (SettingsCategory) -> Unit = { category ->
        railFocusJob?.cancel()
        railFocusJob = null
        // Cleared here, not only by the attempt that set it. A cancelled attempt is forbidden from
        // clearing it once the number has moved on, and an attempt that lands straight away never
        // sets one, so without this a target could outlive every attempt behind it.
        railRestoringCategory = null
        railFocusAttempt += 1L
        val attempt = railFocusAttempt
        // Try straight away first, without a coroutine: a suspension point before the request
        // leaves a gap for the rail to settle on a child of its own, and that child then records
        // itself as the item to come back to.
        //
        // The rail's own focusRestorer covers the ordinary case, where the item being returned to
        // is still composed and is the one the rail last had focus on. This is for what it cannot
        // do: a target that is off screen and so has no node to restore to, and a target that is
        // not the child the rail last held, such as the category a Back press names. Only those
        // reach the scroll and retry below.
        val landed = railFocusRequesters[category]
            ?.let { runCatching { it.requestFocus() }.getOrDefault(false) } ?: false
        if (!landed) {
            // Set before launching, so the attempt advertises its target from the start.
            railRestoringCategory = category
            railFocusJob = railScope.launch {
                try {
                    val index = menuSections.indexOfFirst { it.category == category }
                    // Only when it is not on screen at all. An item that is even partly on screen
                    // can usually take focus as it is, and scrollToItem would drag it to the start
                    // of the viewport and move the whole rail under the user for nothing.
                    // Visibility is not the same as having an attached requester, which is what
                    // the retry below is for.
                    if (index >= 0 && !railListState.isItemVisible(index)) {
                        runCatching { railListState.scrollToItem(index) }
                    }
                    val deadline =
                        System.nanoTime() + SETTINGS_RAIL_FOCUS_RETRY_WINDOW_MS * 1_000_000L
                    var focused = false
                    while (!focused && attempt == railFocusAttempt && System.nanoTime() < deadline) {
                        focused = railFocusRequesters[category]
                            ?.let { runCatching { it.requestFocus() }.getOrDefault(false) } ?: false
                        if (!focused) withFrameNanos { }
                    }
                    // Only when the rail does not already hold focus. If it does, focus is
                    // somewhere sensible in it already, and asking the container again would
                    // neither move anything nor produce the transition that clears the mark.
                    if (!focused && !railHadFocus && attempt == railFocusAttempt) {
                        val handedOver = runCatching {
                            railContainerFocusRequester.requestFocus()
                        }.getOrDefault(false)
                        if (handedOver) railFallbackAttempt = attempt
                    }
                } finally {
                    // Also on cancellation, so a stopped attempt does not leave its target or its
                    // job behind, and only if this is still the current attempt.
                    if (attempt == railFocusAttempt) {
                        railRestoringCategory = null
                        railFocusJob = null
                    }
                }
            }
        }
    }

    // Back inside the options pane returns to the category rail before it leaves settings, the
    // way back inside a row returns to the start of that row. Anything the pane declares itself,
    // such as one media server's page, composes later and so is asked first.
    BackHandler(enabled = detailHasFocus) {
        // Cleared up front rather than after the request. The rail reports its own focus a frame
        // later, and until it does a second quick press would be consumed here again instead of
        // leaving settings. The result of the request is deliberately not read: either way this
        // press was the step back, and with the flag already cleared the next one carries on out.
        detailHasFocus = false
        if (returnToSearch) {
            searchJump = null
            returnToSearch = false
            selectedCategory = SettingsCategory.SEARCH
            pendingContentFocusCategory = SettingsCategory.SEARCH
            pendingContentFocusRequestId += 1L
        } else {
            focusRailCategory(railFocusCategory)
        }
    }

    val focusManager = LocalFocusManager.current

    val sharingLaunch by com.nuvio.tv.settings.sharing.SharingLaunch.pending.collectAsStateWithLifecycle()
    LaunchedEffect(sharingLaunch) {
        val mode = sharingLaunch ?: return@LaunchedEffect
        // The copy steps are on Account & Profiles; everything else, and a profile without that page, goes to Sync.
        val wanted = SettingsCategory.ACCOUNT.takeIf { c -> mode == com.nuvio.tv.settings.sharing.SharingLaunch.Mode.COPY && visibleSections.any { it.category == c } }
            ?: SettingsCategory.SHARING
        if (visibleSections.any { it.category == wanted }) {
            searchJump = null
            returnToSearch = false
            allowDetailAutofocus = true
            selectedCategory = wanted
            pendingContentFocusCategory = wanted
            pendingContentFocusRequestId += 1L
        }
    }

    // A page that sent the user here for one section (OneTube's gear): open on it.
    val requestedCategory by com.nuvio.tv.launcher.SettingsCategoryLaunch.pending.collectAsStateWithLifecycle()
    LaunchedEffect(requestedCategory, visibleSections) {
        val wanted = requestedCategory ?: return@LaunchedEffect
        if (visibleSections.any { it.category == wanted }) {
            searchJump = com.nuvio.tv.launcher.SettingsCategoryLaunch.pendingJump?.takeIf { it.destination.category == wanted }
            returnToSearch = false
            allowDetailAutofocus = true
            selectedCategory = wanted
            railFocusCategoryName = wanted.name
            launchHold = wanted
            pendingContentFocusCategory = wanted.takeIf { searchJump == null }
            pendingContentFocusRequestId += 1L
        }
        com.nuvio.tv.launcher.SettingsCategoryLaunch.clear()
    }

    // A VPN file opened from a file manager: show the VPN page, which imports it.
    val openedVpnFile by VpnOpenedFile.pending.collectAsStateWithLifecycle()
    LaunchedEffect(openedVpnFile) {
        if (openedVpnFile != null && visibleSections.any { it.category == SettingsCategory.VPN }) {
            searchJump = null
            returnToSearch = false
            allowDetailAutofocus = true
            selectedCategory = SettingsCategory.VPN
            pendingContentFocusCategory = SettingsCategory.VPN
            pendingContentFocusRequestId += 1L
        }
    }

    LaunchedEffect(visibleSections) {
        if (visibleSections.none { it.category == selectedCategory }) {
            selectedCategory = visibleSections.firstOrNull { it.category != SettingsCategory.SEARCH }?.category ?: SettingsCategory.APPEARANCE
        }
    }

    LaunchedEffect(Unit) {
        // Categories such as plugins and addons open a destination of their own, so Settings leaves
        // composition and comes back with nothing asking for the options pane: the rail is simply
        // the first thing able to take focus. Landing there loses the user's place for a trip they
        // did not take through the rail. The saved flag says the pane was where they were, so aim
        // for it and leave the rail to the case where it really was the last thing focused.
        if (allowDetailAutofocus) {
            // A setting being jumped to takes the focus itself.
            pendingContentFocusCategory = selectedCategory.takeIf { searchJump == null }
            pendingContentFocusRequestId += 1L
        } else {
            runCatching { railContainerFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(searchJump) {
        val jump = searchJump ?: return@LaunchedEffect
        // Not from the search page: Settings itself is only now opening, which takes a slow box longer.
        val opened = withTimeoutOrNull(if (returnToSearch) SETTINGS_SEARCH_JUMP_TIMEOUT_MS else SETTINGS_DETAIL_FOCUS_RETRY_WINDOW_MS.toLong()) {
            snapshotFlow { jump.landed }.first { it }
        } ?: false
        if (!opened && searchJump === jump) {
            searchJump = null
            pendingContentFocusCategory = selectedCategory
            pendingContentFocusRequestId += 1L
        }
    }

    LaunchedEffect(pendingContentFocusRequestId) {
        val category = pendingContentFocusCategory ?: return@LaunchedEffect
        delay(SETTINGS_DETAIL_FOCUS_DELAY_MS)
        // Asked once per frame until the pane takes focus or the window closes, rather than
        // betting on one fixed delay. The pane is not always laid out when the delay expires,
        // and the fallback below moves by direction, which lands wherever is nearest the rail
        // row the user came from, usually the middle of the options.
        var requested = false
        val target = if (pendingTabsRequestId == pendingContentFocusRequestId) tabFocusRequester else contentFocusRequesters[category]
        val pressesAtStart = keyPresses[0]
        val deadline = System.nanoTime() + SETTINGS_DETAIL_FOCUS_RETRY_WINDOW_MS * 1_000_000L
        while (target != null && !requested && keyPresses[0] == pressesAtStart && System.nanoTime() < deadline) {
            requested = runCatching { target.requestFocus() }.getOrDefault(false)
            if (!requested) withFrameNanos { }
        }
        if (!requested && keyPresses[0] == pressesAtStart) {
            // The detail pane sits at the END of the rail: to its right in LTR, to its left in RTL.
            focusManager.moveFocus(
                when {
                    isHorizonStyle -> FocusDirection.Down
                    isRtl -> FocusDirection.Left
                    else -> FocusDirection.Right
                }
            )
            // Fork: a move made before the page is laid out can land on the rail's next section instead
            // (Launcher Settings opening on Remote & Buttons). Then keep the user on the section they asked for.
            withFrameNanos { }
            if (!detailHasFocus && keyPresses[0] == pressesAtStart) focusRailCategory(category)
        }
        // A key press while the page was loading means the user moved on: focus stays where they put it.
        pendingContentFocusCategory = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) { launchHold = null; keyPresses[0]++ }; false }
            .background(NuvioTheme.colors.Background)
            .padding(
                start = com.nuvio.tv.mobile.mobileDp(NuvioTheme.spacing.xxl, 0.dp), // Full width on the phone
                end = com.nuvio.tv.mobile.mobileDp(NuvioTheme.spacing.xxl, 0.dp),
                top = com.nuvio.tv.mobile.mobileDp(if (showBuiltInHeader) NuvioTheme.spacing.xl else 68.dp, 0.dp),
                bottom = com.nuvio.tv.mobile.mobileDp(NuvioTheme.spacing.xl, 0.dp)
            )
    ) {
        SettingsWorkspaceSurface(
            modifier = Modifier
                .fillMaxSize()
        ) {

            val onSectionClick: (SettingsSectionSpec) -> Unit = { section ->
                searchJump = null
                returnToSearch = false
                if (section.destination == SettingsSectionDestination.External) {
                    // These have no options of their own to come back to: the rail row is the
                    // whole category, and it is the rail the user is leaving from. Without this
                    // the flag keeps whatever an earlier visit to the pane left in it, and the
                    // return aims at the options of a category that was never opened.
                    allowDetailAutofocus = false
                    when (section.category) {
                        SettingsCategory.ACCOUNT -> onNavigateToAuthQrSignIn()
                        else -> Unit
                    }
                } else {
                    allowDetailAutofocus = true
                    // A group's item keeps the tab that was open in it.
                    if (menuItemOf(selectedCategory) != section.category) selectedCategory = section.category
                    pendingContentFocusCategory = selectedCategory
                    pendingContentFocusRequestId += 1L
                    if (visibleCategories.tabsWith(selectedCategory, tabsLayout).isNotEmpty()) pendingTabsRequestId = pendingContentFocusRequestId
                }
            }

            var focusedTabCategory by remember { mutableStateOf<SettingsCategory?>(null) }
            val selectFocusedTab: (SettingsCategory) -> Unit = { category ->
                val held = launchHold
                if (held != null && category != menuItemOf(held)) {
                    runCatching { railFocusRequesters[menuItemOf(held)]?.requestFocus() }
                } else if (menuItemOf(selectedCategory) != category) {
                    searchJump = null
                    returnToSearch = false
                    allowDetailAutofocus = false
                    selectedCategory = category
                }
            }

            LaunchedEffect(focusedTabCategory) {
                val category = focusedTabCategory ?: return@LaunchedEffect
                // Fork: always wait for focus to rest. Opening a page straight away after a slow step (every step on
                // a low-powered box) built each page passed through and held up the next key presses.
                delay(SETTINGS_RAIL_SELECT_SETTLE_MS)
                selectFocusedTab(category)
            }

            LaunchedEffect(tabsLayout) { // Switched while Settings is open: the menu is another list now
                val index = menuSections.indexOfFirst { it.category == menuItemOf(selectedCategory) }
                if (index >= 0 && !railListState.isItemVisible(index)) railListState.scrollToItem((index - 3).coerceAtLeast(0))
            }

            val groupTabs = visibleCategories.tabsWith(selectedCategory, tabsLayout)
            LaunchedEffect(restingTab) {
                val category = restingTab ?: return@LaunchedEffect
                delay(SETTINGS_RAIL_SELECT_SETTLE_MS) // As in the menu: don't build every page passed through
                if (category.group == selectedCategory.group) {
                    searchJump = null
                    returnToSearch = false
                    selectedCategory = category
                }
                restingTab = null
            }
            val groupHeader: @Composable () -> Unit = {
                if (groupTabs.isNotEmpty()) {
                    val shownTab = restingTab?.takeIf { it in groupTabs } ?: selectedCategory
                    SettingsGroupHeader(
                        group = selectedCategory.group.title?.let { stringResource(it) }.orEmpty(),
                        header = pageHeaders.getValue(selectedCategory),
                        tabs = visibleSections.filter { it.category in groupTabs }.map { SettingsTab(it.category, it.title) },
                        selected = shownTab,
                        focusRequester = tabFocusRequester,
                        onFocusChanged = { tabsHaveFocus = it },
                        onTabFocused = { restingTab = it.takeIf { tab -> tab != selectedCategory } },
                        onOpen = { category ->
                            restingTab = null
                            openCategory(category)
                        },
                        isShowing = { it == selectedCategory }
                    )
                }
            }
            // While focus is on the tabs, a page appearing under them must not take it.
            val pageMayTakeFocus = allowDetailAutofocus && if (pendingContentFocusCategory != null) {
                pendingTabsRequestId != pendingContentFocusRequestId
            } else {
                !tabsHaveFocus
            }

            if (com.nuvio.tv.mobile.rememberIsMobileView() && !mobileDetailOpen) { // The phone's Settings list (mobile/MobileSettingsList.kt)
                com.nuvio.tv.mobile.MobileSettingsList(
                    entries = visibleSections.mapIndexed { index, section ->
                        com.nuvio.tv.mobile.MobileSettingsEntry(
                            title = section.title, icon = section.icon, rawIconRes = section.rawIconRes,
                            startsGroup = visibleCategories.startsNewGroup(index),
                            onClick = { onSectionClick(section); mobileDetailOpen = true },
                        )
                    },
                )
            } else if (isHorizonStyle) {
                var topBarCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
                var focusedTabBounds by remember { mutableStateOf<Rect?>(null) }
                val density = LocalDensity.current

                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (com.nuvio.tv.mobile.rememberIsMobileView()) Modifier.size(0.dp) else Modifier) // No tab rail on the phone
                            .onGloballyPositioned { topBarCoordinates = it }
                    ) {
                        focusedTabBounds?.let { bounds ->
                            val glideSpec = tween<Float>(durationMillis = 250, easing = FastOutSlowInEasing)
                            val pillLeft by animateFloatAsState(bounds.left, glideSpec, label = "pillLeft")
                            val pillTop by animateFloatAsState(bounds.top, glideSpec, label = "pillTop")
                            val pillWidth by animateFloatAsState(bounds.width, glideSpec, label = "pillWidth")
                            val pillHeight by animateFloatAsState(bounds.height, glideSpec, label = "pillHeight")
                            val pillAlpha by animateFloatAsState(
                                targetValue = if (railHadFocus) 1f else 0f,
                                animationSpec = tween(durationMillis = 200),
                                label = "pillAlpha"
                            )
                            Box(
                                modifier = Modifier
                                    .align(AbsoluteAlignment.TopLeft)
                                    .absoluteOffset { IntOffset(pillLeft.roundToInt(), pillTop.roundToInt()) }
                                    .size(
                                        width = with(density) { pillWidth.toDp() },
                                        height = with(density) { pillHeight.toDp() }
                                    )
                                    .graphicsLayer { alpha = pillAlpha }
                                    .clip(RoundedCornerShape(SettingsPillRadius))
                                    .background(NuvioTheme.colors.Secondary)
                            )
                        }
                        LazyRow(
                            state = railListState,
                            modifier = Modifier
                                .focusRequester(railContainerFocusRequester)
                                // Lets the rail resolve its own focus enter to the item that was on it when
                                // it last lost focus. Without this the enter is resolved by stepping on from
                                // whatever holds focus, which lands an item further along and drags the rail
                                // with it. It agrees with focusRailCategory rather than competing with it:
                                // both name the item the rail was left on. It cannot restore an item that is
                                // no longer composed, which is what the retry there is for.
                                .focusRestorer()
                                .fillMaxWidth()
                                .onFocusChanged { state ->
                                    val justGainedFocus = !railHadFocus && state.hasFocus
                                    railHadFocus = state.hasFocus
                                    if (justGainedFocus) {
                                        if (railFallbackAttempt == railFocusAttempt) {
                                            railFallbackAttempt = NO_RAIL_FALLBACK
                                        } else {
                                            // Fork: posted, not called inside this focus callback. A request made while Android is still
                                            // handing focus in made it count that hand-in as failed and search on to the next row (Launcher
                                            // Settings landing on Remote & Buttons). It still runs before the next frame.
                                            railScope.launch { focusRailCategory(railFocusCategory) }
                                        }
                                    }
                                }
                                .onPreviewKeyEvent { event ->
                                    // The user moving is the one signal that is unambiguously
                                    // theirs, unlike a focus change, which the rail also produces
                                    // on its own. Stop a restoration still retrying.
                                    if (event.type == KeyEventType.KeyDown && event.key.isDirection()) {
                                        // Retired by number as well as cancelled. The loops check the
                                        // attempt number rather than isActive, so bumping it is what
                                        // actually stops them; the cancel is just the quicker of the
                                        // two.
                                        railFocusAttempt += 1L
                                        railFocusJob?.cancel()
                                        railFocusJob = null
                                        railRestoringCategory = null
                                    }
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                        val group = menuSections.firstOrNull { tabsLayout && it.category == focusedTabCategory }
                                        if (group != null) {
                                            onSectionClick(group)
                                            return@onPreviewKeyEvent true
                                        }
                                        focusedTabCategory?.let(selectFocusedTab)
                                        allowDetailAutofocus = true
                                    }
                                    false
                                },
                            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm, Alignment.CenterHorizontally),
                            contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.xs)
                        ) {
                            itemsIndexed(
                                items = menuSections,
                                key = { _, section -> section.category }
                            ) { index, section ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!tabsLayout && visibleCategories.startsNewGroup(index)) {
                                        SettingsTopBarDivider()
                                    }
                                    SettingsTopBarTab(
                                        title = section.title,
                                        icon = section.icon,
                                        rawIconRes = section.rawIconRes,
                                        isSelected = menuItemOf(selectedCategory) == section.category,
                                        focusRequester = railFocusRequesters[section.category],
                                        onClick = { onSectionClick(section) },
                                        onFocused = {
                                            val restoringTo = railRestoringCategory
                                            if (section.category == restoringTo) {
                                                // Cleared here rather than waiting for the attempt to
                                                // reach its next suspension point. The attempt is left
                                                // running: it ends on its own once the request lands, and
                                                // a directional press stops it early.
                                                railRestoringCategory = null
                                                railFocusCategoryName = section.category.name
                                            } else if (restoringTo == null) {
                                                railFocusCategoryName = section.category.name
                                            }
                                            if (section.destination == SettingsSectionDestination.Inline) {
                                                focusedTabCategory = section.category
                                            }
                                        },
                                        onFocusedTabPositioned = { tabCoordinates ->
                                            topBarCoordinates?.let { container ->
                                                focusedTabBounds = container.localBoundingBoxOf(tabCoordinates, clipBounds = false)
                                            }
                                        },
                                        suppressSelectedVisual = railHadFocus
                                            && focusedTabCategory != null
                                            && focusedTabCategory != section.category
                                    )
                                }
                            }
                        }
                        SettingsHorizontalScrollIndicators(state = railListState)
                    }

                    if (com.nuvio.tv.mobile.rememberIsMobileView()) { // Back arrow and section name above the opened section
                        com.nuvio.tv.mobile.MobileSettingsHeader(
                            title = visibleSections.firstOrNull { it.category == selectedCategory }?.title ?: "",
                            onBack = { mobileDetailOpen = false },
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .onFocusChanged { state ->
                                detailHasFocus = state.hasFocus
                                if (state.hasFocus && !allowDetailAutofocus) {
                                    focusRailCategory(railFocusCategory)
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                    ) {
                        if (groupTabs.isNotEmpty()) Box(Modifier.widthIn(max = 880.dp)) { groupHeader() }
                        AnimatedContent(
                            targetState = selectedCategory,
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(max = 880.dp)
                                .fillMaxWidth(),
                            transitionSpec = {
                                val order = visibleSections.map { it.category }
                                val forward = order.indexOf(targetState) >= order.indexOf(initialState)
                                val toStart = forward != isRtl
                                (slideInHorizontally(
                                    animationSpec = tween(SETTINGS_DETAIL_ANIM_IN_DURATION_MS, easing = FastOutSlowInEasing)
                                ) { fullWidth -> if (toStart) fullWidth / 4 else -fullWidth / 4 } +
                                    fadeIn(tween(SETTINGS_DETAIL_ANIM_IN_DURATION_MS)))
                                    .togetherWith(
                                        slideOutHorizontally(
                                            animationSpec = tween(SETTINGS_DETAIL_ANIM_OUT_DURATION_MS, easing = FastOutSlowInEasing)
                                        ) { fullWidth -> if (toStart) -fullWidth / 4 else fullWidth / 4 } +
                                            fadeOut(tween(SETTINGS_DETAIL_ANIM_OUT_DURATION_MS))
                                    )
                            },
                            label = "settingsDetailTransition"
                        ) { animatedCategory ->
                            SettingsDetailPane(
                                selectedCategory = animatedCategory,
                                searchPane = searchPane,
                                pageHeader = pageHeaders[animatedCategory].takeIf { visibleCategories.tabsWith(animatedCategory, tabsLayout).isNotEmpty() },
                                searchJump = searchJump?.takeIf { it.destination.category == animatedCategory },
                                isEssentialMode = isEssentialMode,
                                isAddonManagementReadOnly = isAddonManagementReadOnly,
                                allowDetailAutofocus = pageMayTakeFocus,
                                contentFocusRequesters = contentFocusRequesters,
                                experienceModeViewModel = experienceModeViewModel,
                                onOpenCategory = openCategory,
                                onNavigateToManageProfiles = onNavigateToManageProfiles,
                                onNavigateToAddons = onNavigateToAddons,
                                onNavigateToPlugins = onNavigateToPlugins,
                                onNavigateToCollections = onNavigateToCollections,
                                onNavigateToAuthQrSignIn = onNavigateToAuthQrSignIn,
                                onNavigateToSupportersContributors = onNavigateToSupportersContributors,
                                onNavigateToLicensesAttributions = onNavigateToLicensesAttributions,
                                onNavigateToWatchParty = onNavigateToWatchParty,
                                onNavigateToSportsTeams = onNavigateToSportsTeams
                            )
                        }
                    }
                }
            } else {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
            ) {
                Box(
                    modifier = Modifier
                        .width(244.dp) // Room for the longest name
                        .fillMaxHeight()
                ) {
                    LazyColumn(
                        state = railListState,
                        modifier = Modifier
                            .focusRequester(railContainerFocusRequester)
                            // Lets the rail resolve its own focus enter to the item that was on it when
                            // it last lost focus. Without this the enter is resolved by stepping on from
                            // whatever holds focus, which lands an item further along and drags the rail
                            // with it. It agrees with focusRailCategory rather than competing with it:
                            // both name the item the rail was left on. It cannot restore an item that is
                            // no longer composed, which is what the retry there is for.
                            .focusRestorer()
                            // Fork: the launcher's longer rail scrolls, so keep its scroll arrows (32dp + 2dp
                            // inset) in a strip of their own instead of over the first and last item.
                            .padding(vertical = 34.dp)
                            .fillMaxSize()
                            .onFocusChanged { state ->
                                val justGainedFocus = !railHadFocus && state.hasFocus
                                railHadFocus = state.hasFocus
                                if (justGainedFocus) {
                                    if (railFallbackAttempt == railFocusAttempt) {
                                        railFallbackAttempt = NO_RAIL_FALLBACK
                                    } else {
                                        // Fork: posted, not called inside this focus callback. A request made while Android is still
                                        // handing focus in made it count that hand-in as failed and search on to the next row (Launcher
                                        // Settings landing on Remote & Buttons). It still runs before the next frame.
                                        railScope.launch { focusRailCategory(railFocusCategory) }
                                    }
                                }
                            }
                            .onPreviewKeyEvent { event ->
                                // The user moving is the one signal that is unambiguously theirs,
                                // unlike a focus change, which the rail also produces on its own.
                                // Stop a restoration still retrying.
                                if (event.type == KeyEventType.KeyDown && event.key.isDirection()) {
                                    // Retired by number as well as cancelled. The loops check the
                                    // attempt number rather than isActive, so bumping it is what
                                    // actually stops them; the cancel is just the quicker of the
                                    // two.
                                    railFocusAttempt += 1L
                                    railFocusJob?.cancel()
                                    railFocusJob = null
                                    railRestoringCategory = null
                                }
                                val toDetailKey = if (isRtl) Key.DirectionLeft else Key.DirectionRight
                                if (event.type == KeyEventType.KeyDown && event.key == toDetailKey) {
                                    val pendingSection = focusedTabCategory
                                        ?.takeIf { it != menuItemOf(selectedCategory) || !allowDetailAutofocus || groupTabs.isNotEmpty() }
                                        ?.let { category -> menuSections.firstOrNull { it.category == category } }
                                    if (pendingSection != null) {
                                        onSectionClick(pendingSection)
                                        true
                                    } else {
                                        allowDetailAutofocus = true
                                        false
                                    }
                                } else {
                                    false
                                }
                            },
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
                    ) {
                        itemsIndexed(
                            items = menuSections,
                            key = { _, section -> section.category }
                        ) { index, section ->
                            Column {
                                if (!tabsLayout && visibleCategories.startsNewGroup(index)) {
                                    SettingsRailDivider()
                                    section.category.group.title?.let { SettingsSectionLabel(stringResource(it)) }
                                }
                                SettingsRailButton(
                                    onFocused = {
                                        val restoringTo = railRestoringCategory
                                        if (section.category == restoringTo) {
                                            // Cleared here rather than waiting for the attempt to
                                            // reach its next suspension point. The attempt is left
                                            // running: it ends on its own once the request lands, and
                                            // a directional press stops it early.
                                            railRestoringCategory = null
                                            railFocusCategoryName = section.category.name
                                        } else if (restoringTo == null) {
                                            railFocusCategoryName = section.category.name
                                        }
                                        if (section.destination == SettingsSectionDestination.Inline) {
                                            focusedTabCategory = section.category
                                        }
                                    },
                                    title = section.title,
                                    icon = section.icon,
                                    rawIconRes = section.rawIconRes,
                                    isSelected = menuItemOf(selectedCategory) == section.category,
                                    focusRequester = railFocusRequesters[section.category],
                                    onClick = { onSectionClick(section) },
                                    suppressSelectedVisual = railHadFocus
                                        && focusedTabCategory != null
                                        && focusedTabCategory != section.category
                                )
                            }
                        }
                    }
                    SettingsVerticalScrollIndicators(state = railListState)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onKeyEvent { event ->
                            val toRailKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft
                            if (event.type == KeyEventType.KeyDown && event.key == toRailKey) {
                                val movedLeft = focusManager.moveFocus(if (isRtl) FocusDirection.Right else FocusDirection.Left)
                                if (!movedLeft) {
                                    allowDetailAutofocus = false
                                    focusRailCategory(railFocusCategory)
                                }
                                true
                            } else {
                                false
                            }
                        }
                        .onFocusChanged { state ->
                            detailHasFocus = state.hasFocus
                            if (state.hasFocus && !allowDetailAutofocus) {
                                focusRailCategory(railFocusCategory)
                            }
                        },
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                ) {
                    groupHeader()
                    Box(Modifier.weight(1f)) {
                        SettingsDetailPane(
                            selectedCategory = selectedCategory,
                            searchPane = searchPane,
                            pageHeader = pageHeaders[selectedCategory].takeIf { groupTabs.isNotEmpty() },
                            searchJump = searchJump?.takeIf { it.destination.category == selectedCategory },
                            isEssentialMode = isEssentialMode,
                            isAddonManagementReadOnly = isAddonManagementReadOnly,
                            allowDetailAutofocus = pageMayTakeFocus,
                            contentFocusRequesters = contentFocusRequesters,
                            experienceModeViewModel = experienceModeViewModel,
                            onOpenCategory = openCategory,
                            onNavigateToManageProfiles = onNavigateToManageProfiles,
                            onNavigateToAddons = onNavigateToAddons,
                            onNavigateToPlugins = onNavigateToPlugins,
                            onNavigateToCollections = onNavigateToCollections,
                            onNavigateToAuthQrSignIn = onNavigateToAuthQrSignIn,
                            onNavigateToSupportersContributors = onNavigateToSupportersContributors,
                            onNavigateToLicensesAttributions = onNavigateToLicensesAttributions,
                            onNavigateToWatchParty = onNavigateToWatchParty,
                            onNavigateToSportsTeams = onNavigateToSportsTeams
                        )
                    }
                }
            }
            }
        }
    }
}

/**
 * Whether the item at [index] is on screen at all. Used to decide whether the rail has to be
 * scrolled before an item can be reached, not whether the item can take focus: being listed here
 * does not promise an attached requester, which is what the retry after the scroll is for.
 */
private fun LazyListState.isItemVisible(index: Int): Boolean =
    layoutInfo.visibleItemsInfo.any { it.index == index }

/** Whether [this] is one of the directional keys, so a press of it means the user is moving. */
private fun Key.isDirection(): Boolean =
    this == Key.DirectionUp ||
        this == Key.DirectionDown ||
        this == Key.DirectionLeft ||
        this == Key.DirectionRight
