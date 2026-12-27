package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.mediaextras.LocalMediaAccess
import com.nuvio.tv.mediaextras.MediaAccess
import com.nuvio.tv.mediaextras.MusicSettingsCategoryContent
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.map

/** The side menu's pages with settings of their own ([SideMenuPageSettings]); Search and Library have none. */
internal val PAGES_WITH_SETTINGS = setOf(
    SideMenuPages.HOME, SideMenuPages.DISCOVER, SideMenuPages.APPS, SideMenuPages.CALENDAR, SideMenuPages.LIVE_TV,
    SideMenuPages.RECORDINGS, SideMenuPages.SPORTS, SideMenuPages.ON_DEMAND, SideMenuPages.DOWNLOADS,
    SideMenuPages.YOUTUBE, SideMenuPages.MUSIC, SideMenuPages.RADIO
)

/**
 * The settings of one page of the side menu ([page], a [SideMenuPages] id) and nothing else, for its panel there. They are
 * the same ones as in Settings. [onOpen]: a row leads to a screen of its own (a route; null: Music opens by itself), so
 * the panel closes.
 */
@Composable
internal fun SideMenuPageSettings(page: String, first: FocusRequester, onOpen: (String?) -> Unit) {
    val experience: ExperienceModeSettingsViewModel = hiltViewModel()
    val essential by remember(experience) { experience.mode.map { it == ExperienceMode.ESSENTIAL } }
        .collectAsStateWithLifecycle(initialValue = null)
    val depth = rememberSettingsDepth(experience, essential ?: return) // Not all of it for a moment first
    CompositionLocalProvider(
        LocalSettingsDepth provides depth,
        LocalSettingsHeaderShown provides false,
        LocalMediaAccess provides LocalMediaAccess.current?.let { access ->
            MediaAccess(access.profile, access.music, access.openVideos, { onOpen(null); access.openMusic() }, access.openMusicVideo)
        }
    ) {
        when (page) {
            SideMenuPages.HOME -> {
                val profile: ProfileSettingsViewModel = hiltViewModel()
                val readOnly by profile.isAddonManagementReadOnly.collectAsStateWithLifecycle()
                LayoutSettingsContent(
                    initialFocusRequester = first,
                    homeOnly = true,
                    onNavigateToCatalogOrder = { onOpen(Screen.CatalogOrder.route) }.takeIf { !readOnly },
                    onNavigateToCollections = { onOpen(Screen.Collections.route) }
                )
            }
            SideMenuPages.DISCOVER -> DiscoverSettingsContent(first, onOpenTaste = { onOpen(Screen.DiscoverTaste.route) }, onOpenRoute = onOpen)
            SideMenuPages.APPS -> DefaultLauncherSettingsContent(first, only = "apps")
            SideMenuPages.CALENDAR -> CalendarSettingsContent(first)
            SideMenuPages.LIVE_TV -> LiveTvSettingsContent(page = LiveTvPage.HUB, initialFocusRequester = first)
            SideMenuPages.RECORDINGS -> LiveTvSettingsContent(page = LiveTvPage.RECORDINGS, initialFocusRequester = first)
            SideMenuPages.ON_DEMAND -> LiveTvSettingsContent(page = LiveTvPage.ON_DEMAND, initialFocusRequester = first)
            SideMenuPages.SPORTS -> SportsSettingsContent(
                onOpenTeams = {
                    com.nuvio.tv.livetv.sports.SportsLaunch.openPicker()
                    onOpen(Screen.Sports.route)
                },
                initialFocusRequester = first
            )
            SideMenuPages.DOWNLOADS -> DownloadsOnly(first)
            SideMenuPages.YOUTUBE -> YouTubeSettingsContent(initialFocusRequester = first)
            SideMenuPages.MUSIC, SideMenuPages.RADIO -> MusicSettingsCategoryContent(first)
        }
    }
}

@Composable
private fun DownloadsOnly(first: FocusRequester) {
    val state = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().settingsArrowRoom(state), state) {
        item {
            Column(Modifier.focusRequester(first).focusGroup(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                DownloadsSettingsSection()
            }
        }
        item { Spacer(Modifier.height(NuvioTheme.spacing.lg)) }
    }
}
