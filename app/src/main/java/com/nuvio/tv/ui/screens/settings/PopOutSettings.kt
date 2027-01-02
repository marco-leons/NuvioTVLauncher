package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.nuvio.tv.R
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.launcher.LAUNCHER_ENTRY
import com.nuvio.tv.launcher.POP_OUT_FIND
import com.nuvio.tv.launcher.POP_OUT_MORE
import com.nuvio.tv.launcher.PopOutEntry
import com.nuvio.tv.launcher.ScrollingRows
import com.nuvio.tv.launcher.SettingsCategoryLaunch
import com.nuvio.tv.launcher.popOutEntryOf
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.sports.SportsLaunch
import com.nuvio.tv.settings.sharing.SharingLaunch
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.YouTubeAccountViewModel

/** What the settings beside the side menu's icons need to know first, and what they keep while they are open. */
internal class PopOutState(val visible: List<SettingsCategory>, val depth: SettingsDepth, val experience: ExperienceModeSettingsViewModel, val search: Search) {
    class Search {
        var query by mutableStateOf("")
        var jump by mutableStateOf<SettingsSearchJump?>(null)
    }
}

/** Null until it's known how much of Settings this profile shows. */
@Composable
internal fun rememberPopOutSettings(experience: ExperienceModeSettingsViewModel = hiltViewModel()): PopOutState? {
    val mode by experience.mode.collectAsStateWithLifecycle(initialValue = UNKNOWN)
    val search = remember { PopOutState.Search() }
    if (mode === UNKNOWN) return null
    val essential = mode == ExperienceMode.ESSENTIAL
    val depth = rememberSettingsDepth(experience, essential)
    val visible = remember(essential) { visibleSettingsCategories(isEssentialMode = essential, isDebugBuild = BuildConfig.IS_DEBUG_BUILD) }
    return remember(visible, depth) { PopOutState(visible, depth, experience, search) }
}

private val UNKNOWN: Any = Any()

/** These are the settings that come out of the side menu, where some have a page of their own that Settings folds away. */
internal val LocalInPopOut = staticCompositionLocalOf { false }

/**
 * Every setting of one [entry] of the side menu. A page's own rows come first ([SideMenuPageSettings]) and what else
 * Settings has for it under them, drawn small (LocalNarrowMenu); behind the arrow are the pages of Settings as they are. [entered]: they have
 * been gone into, so [first] takes the highlight. [onEntry] goes to another entry, [onOpen] to a screen of its own.
 */
@Composable
internal fun PopOutSettings(
    entry: PopOutEntry,
    state: PopOutState,
    entered: Boolean,
    first: FocusRequester,
    pageOwner: ViewModelStoreOwner?,
    onEntry: (String) -> Unit,
    onOpen: (go: (NavHostController) -> Unit) -> Unit,
    onLeave: (then: () -> Unit) -> Unit
) = CompositionLocalProvider(LocalSettingsDepth provides state.depth, LocalSettingsSearchJump provides state.search.jump, LocalInPopOut provides true) {
    val sharing by SharingLaunch.pending.collectAsStateWithLifecycle()
    LaunchedEffect(sharing) { if (sharing != null && entry.category != SettingsCategory.SHARING) onEntry(SettingsCategory.SHARING.name) }
    val page = entry.page
    val category = entry.category
    @Composable
    fun Category(first: FocusRequester?) {
        if (category != null) CategorySettings(category, state, first, onEntry, onOpen)
    }
    when {
        entry.part != null -> PopOutPartSettings(entry.part, first)
        entry.id == LAUNCHER_ENTRY -> ScrollingRows { NarrowSettingsGroup(null) { PopOutPartRows(LAUNCHER_ENTRY, first, onEntry) } }
        entry.id == POP_OUT_MORE.id -> PopOutMorePreview()
        entry.id == POP_OUT_FIND.id -> PopOutNote(R.string.popout_find_about)
        page == SideMenuPages.LIBRARY -> PopOutNote(R.string.popout_library_none)
        page == SideMenuPages.RADIO -> PopOutNote(R.string.popout_radio_none)
        page == SideMenuPages.RECORDINGS -> LivePart(LiveTvPage.RECORDINGS, first)
        page != null -> ScrollingRows { room ->
            val account = remember { FocusRequester() }
            SideMenuPageSettings(page, first, pageOwner, onOpen = { route -> onOpen { it.navigate(route) { launchSingleTop = true } } }, onAccount = { runCatching { account.requestFocus() } }, onEntry = onEntry, onLeave = onLeave)
            // These scroll by themselves, in as much room as the panel has.
            if (category != null) Box(Modifier.fillMaxWidth().height(room - NuvioTheme.spacing.xl)) { Category(account.takeIf { page == SideMenuPages.YOUTUBE }) }
        }
        category == SettingsCategory.APPEARANCE -> ScrollingRows { AppearanceRows(first, onEntry) }
        // Home and Appearance have the rest of Layout
        category == SettingsCategory.LAYOUT -> LayoutSettingsContent(initialFocusRequester = first, only = listOf(LayoutSection.DETAIL_PAGE, LayoutSection.STREAMS))
        else -> Category(first.takeIf { entered })
    }
}

@Composable
private fun CategorySettings(
    category: SettingsCategory,
    state: PopOutState,
    first: FocusRequester?,
    onEntry: (String) -> Unit,
    onOpen: (go: (NavHostController) -> Unit) -> Unit,
    profile: ProfileSettingsViewModel = hiltViewModel()
) {
    val isPrimary by profile.isPrimaryProfileActive.collectAsStateWithLifecycle()
    val readOnly by profile.isAddonManagementReadOnly.collectAsStateWithLifecycle()
    var section by remember { mutableStateOf(IntegrationSettingsSection.Hub) }
    var cameFrom by remember { mutableStateOf(IntegrationSettingsSection.Hub) }
    val focus = remember { List(6) { FocusRequester() } }
    val context = LocalContext.current
    val wanted = remember { SettingsCategoryLaunch.pendingSection.takeIf { category == SettingsCategory.PLAYBACK } }
    val wantedJump = remember { wanted?.let { SettingsSearchJump(SettingsSearchDestination(category, it.name), context.getString(it.title)) } }
    LaunchedEffect(wanted) { if (wanted != null) SettingsCategoryLaunch.pendingSection = null }
    val none = remember { FocusRequester() }
    fun open(route: String): () -> Unit = { onOpen { it.navigate(route) } }
    SettingsDetailPane(
        selectedCategory = category,
        searchPane = { PopOutSearch(state, first ?: none, onEntry) },
        searchJump = state.search.jump?.takeIf { it.destination.category == category } ?: wantedJump,
        depth = state.depth,
        allowDetailAutofocus = first != null,
        contentFocusRequesters = mapOf(category to (first ?: none)),
        experienceModeViewModel = state.experience,
        integrationSection = section,
        onSelectIntegrationSection = { if (it != IntegrationSettingsSection.Hub) cameFrom = it; section = it },
        integrationHubReturnSection = cameFrom,
        integrationHubFocusRequester = focus[0],
        integrationDebridFocusRequester = focus[1],
        integrationUsenetFocusRequester = focus[2],
        integrationTmdbFocusRequester = focus[3],
        integrationMdbListFocusRequester = focus[4],
        integrationAnimeSkipFocusRequester = focus[5],
        onSharingBack = {},
        onNavigateToManageProfiles = open(Screen.ManageProfiles.route),
        onNavigateToAddons = open(Screen.AddonManager.route),
        onNavigateToPlugins = open(Screen.Plugins.route),
        onNavigateToCatalogOrder = open(Screen.CatalogOrder.route),
        onNavigateToCollections = open(Screen.Collections.route),
        onNavigateToDiscoverTaste = open(Screen.DiscoverTaste.route),
        onNavigateToDiscoverRoute = { route -> onOpen { it.navigate(route) } },
        isAddonManagementReadOnly = readOnly,
        isPrimaryProfile = isPrimary,
        onNavigateToAuthQrSignIn = open(Screen.AuthQrSignIn.route),
        onNavigateToSupportersContributors = open(Screen.SupportersContributors.route),
        onNavigateToLicensesAttributions = open(Screen.LicensesAttributions.route),
        onNavigateToWatchParty = open(Screen.WatchParty.createRoute())
    )
}

/** Whose nuTube it is, beside its name. */
@Composable
internal fun PopOutPicture(entry: PopOutEntry) {
    if (entry.page != SideMenuPages.YOUTUBE) return
    val state by hiltViewModel<YouTubeAccountViewModel>().state.collectAsStateWithLifecycle()
    val account = state.accounts.firstOrNull { it.selected } ?: return
    val picture = account.avatar?.takeIf { it.isNotBlank() } ?: return
    ProfileAvatarCircle(account.name, "", size = NuvioTheme.sizes.avatars.sm, avatarImageUrl = picture)
}

/** Finds a setting, and goes to it at its own icon. */
@Composable
private fun PopOutSearch(state: PopOutState, first: FocusRequester, onEntry: (String) -> Unit) {
    val context = LocalContext.current
    val titles = state.visible.filter { it != SettingsCategory.SEARCH }.associateWith { settingsSectionSpec(it).title }
    val catalogue = remember(titles, state.depth) { settingsSearchCatalogue(titles, state.depth, false, context::getString) }
    val query = state.search.query
    val results = remember(catalogue, query) { if (query.isBlank()) emptyList() else findSettings(catalogue, query) }
    val open = rememberUnlockingOpener(state.depth) { result ->
        val page = panelOf(result, context::getString)
        state.search.jump = result.destination?.let { SettingsSearchJump(it, result.title) }
        onEntry(page ?: popOutEntryOf(result.category, result.destination))
    }
    MainSettingsSearch(query, { state.search.query = it }, results, focusIndex = 0, initialFocusRequester = first, onResult = { open(results[it]) })
}
