/*
 * Nuvio One by zoga2o3-ops, samde and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.mui.MuiChrome
import com.nuvio.tv.livetv.mui.MuiTopClock
import com.nuvio.tv.livetv.mui.muiNavPillInset
import com.nuvio.tv.livetv.mui.muiTopBarInset
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.podcast.rememberPodcastsOn
import com.nuvio.tv.ui.components.MenuBar
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NUVIO_TAB_ROUND
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.NuvioTabRow
import com.nuvio.tv.ui.components.rowEdgeFade
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.youtube.NuTubeSearchBox
import com.nuvio.tv.youtube.NuTubeSearchState
import com.nuvio.tv.youtube.NuTubeSearchSuggestions

private val MusicTopTabs = listOf(
    MusicTab.HOME to R.string.music_tab_home,
    MusicTab.DISCOVER to R.string.music_tab_discover,
    MusicTab.LIBRARY to R.string.music_tab_library,
    MusicTab.LOCAL to R.string.music_tab_local,
    MusicTab.RADIO to R.string.radio_nav_label,
    MusicTab.PODCASTS to R.string.podcasts,
)

/** The tabs and the room they need to grow when focused. */
private val TopBarHeight = NUVIO_TAB_ROUND + NUVIO_TAB_LIFT_ROOM * 2

/** How wide the search box opens, and what an upright phone keeps beside it for the microphone. */
private val OpenSearchWidth = 420.dp
private val UprightSearchRoom = 96.dp

/** Music's top bar: Search, its tabs, then what is playing, Party, the account, settings and the time. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun MusicTopNavigation(
    selectedTab: MusicTab,
    onTabSelected: (MusicTab) -> Unit,
    playback: MusicPlayerStore.State,
    accountName: String?,
    accountAvatar: String?,
    partyRunning: Boolean,
    onOpenNowPlaying: () -> Unit,
    /** Holding Now Playing stops the music and clears the queue. */
    onStopAndClear: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenParty: () -> Unit,
    onOpenNuvioMenu: () -> Unit,
    barButtons: MusicBarButtons,
    initialFocus: FocusRequester,
    /** Quick settings while they are open, given the bar's buttons they close round. */
    settings: (@Composable (MenuBar) -> Unit)? = null,
    search: NuTubeSearchState = remember { NuTubeSearchState() },
    /** Recent searches, or what to search for while typing. */
    suggestions: List<String> = emptyList(),
    onSuggest: (String) -> Unit = {},
    onSearch: (String) -> Unit = {},
    onClearSearches: () -> Unit = {},
    /** Leaves the album, playlist or list that is open: upright, Back takes the place of Search and the tabs. */
    onBack: (() -> Unit)? = null,
    /** The Search page's name, in place of the tabs. */
    pageTitle: String? = null,
    downTarget: FocusRequester? = null
) {
    val upright = rememberIsMobileView()
    val podcasts = rememberPodcastsOn()
    val shownTabs = MusicTopTabs.filter { (tab) -> podcasts || tab != MusicTab.PODCASTS }
    // Down from any top-bar button goes into the suggestions while they show, and on the Search page to the picked filter.
    val downFocus = search.downFocus(suggestions, downTarget)
    val toPage = if (downFocus != null) Modifier.focusProperties { down = downFocus } else Modifier
    val tabScroll = rememberScrollState()
    val playing = playback.song != null
    // Beside the navigation pill or with a song on, the tabs can run out of room. Until every tab is in full view, the bar
    // gives up, in turn: the song's name (its cover stays), the clock, and only then the tabs' size (docs/THEME.md: one size).
    var squeeze by remember(playing, LocalConfiguration.current) { mutableIntStateOf(0) }
    val coverOnly = squeeze >= 1
    val compact = squeeze >= 3
    if (!upright && !search.shown) LaunchedEffect(tabScroll.maxValue, playing, squeeze) {
        repeat(2) { withFrameNanos { } } // The last step is laid out before the room is judged again.
        if (squeeze < 3 && tabScroll.maxValue in 1 until Int.MAX_VALUE) squeeze = if (playing) squeeze + 1 else maxOf(squeeze + 1, 2) // No song: its name is no step.
    }
    val tabs: @Composable (Modifier) -> Unit = { width ->
        // Up from the page lands on the tab you're on, not on whichever is right above; Search is to its left.
        val entry = Modifier.focusProperties {
            enter = {
                when {
                    it != FocusDirection.Up -> FocusRequester.Default
                    pageTitle != null || search.shown -> search.iconFocus
                    else -> initialFocus
                }
            }
        }.focusGroup()
        Row(width.then(entry), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(NUVIO_TAB_LIFT_ROOM))
            NuTubeSearchBox(
                search, suggestions, downTarget, onSuggest, onSearch,
                label = R.string.music_tab_search,
                // An upright phone has room for the box and its microphone, and nothing else.
                openWidth = if (upright) minOf(OpenSearchWidth, LocalConfiguration.current.screenWidthDp.dp - UprightSearchRoom) else OpenSearchWidth,
                // Left from Search opens Nuvio's menu, like the other pages.
                iconModifier = Modifier.onPreviewKeyEvent { event ->
                    (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft).also { if (it) onOpenNuvioMenu() }
                }
            )
            if (pageTitle != null) Text(
                pageTitle,
                color = NuvioTheme.colors.TextPrimary,
                style = androidx.tv.material3.MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.spokenHeading().weight(1f).padding(start = NuvioTheme.spacing.md)
            ) else
            // Room inside the scrolling strip, so a focused tab's lift isn't cut at its edges.
            NuvioTabRow(Modifier.weight(1f).rowEdgeFade(tabScroll, NUVIO_TAB_LIFT_ROOM).horizontalScroll(tabScroll).padding(NUVIO_TAB_LIFT_ROOM), compact = compact) {
                shownTabs.forEach { (tab, label) ->
                    NuvioTab(
                        stringResource(label),
                        selected = selectedTab == tab,
                        onClick = { search.collapse(); onTabSelected(tab) },
                        modifier = toPage
                            .focusProperties { up = search.iconFocus }
                            .then(if (selectedTab == tab) Modifier.focusRequester(initialFocus) else Modifier),
                        compact = compact
                    )
                }
            }
        }
    }
    val chip: @Composable (Modifier) -> Unit = { to ->
        if (playing) NowPlayingChip(playback, onOpenNowPlaying, onLongClick = onStopAndClear, modifier = to, coverOnly = coverOnly)
    }
    // [copy]: drawn again in the quick settings panel, where the bar's own focus targets don't apply.
    val buttons: @Composable (Boolean) -> Unit = { copy ->
        fun to(focus: FocusRequester) = if (copy) Modifier else toPage.focusRequester(focus)
        // Party stays lit while a party is running.
        MusicRoundButton(Icons.Default.Groups, stringResource(R.string.guest_mode), onOpenParty, to(barButtons.party), active = partyRunning)
        MusicRoundButton(
            Icons.Default.AccountCircle, accountName ?: stringResource(R.string.music_p2_sign_in_to_youtube_music),
            onOpenAccount, to(barButtons.account), picture = accountAvatar
        )
        MusicRoundButton(Icons.Default.Tune, stringResource(R.string.music_settings_content_description), onOpenSettings, to(barButtons.settings))
    }
    val bar: @Composable (Boolean, Modifier) -> Unit = { copy, place ->
        MusicNuvioSize {
            Row(place, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                if (!upright) chip(if (copy) Modifier else toPage)
                buttons(copy)
            }
        }
    }
    var barAt by remember { mutableStateOf(Rect.Zero) }
    val barPlace = Modifier.onGloballyPositioned { barAt = Rect(it.positionOnScreen(), it.size.toSize()) }
    settings?.invoke(MenuBar(barAt) { bar(true, Modifier) })
    MusicNuvioSize {
        Column {
            if (upright) Column(Modifier.padding(horizontal = NuvioTheme.spacing.sm)) {
                // One line, as on every page of a phone (MobileTopLine); the open search box takes all of it.
                Row(
                    Modifier.fillMaxWidth().padding(end = NUVIO_TAB_LIFT_ROOM),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                ) {
                    if (onBack != null && !search.shown) Box(Modifier.weight(1f).padding(NUVIO_TAB_LIFT_ROOM)) { MusicBackButton(onBack) }
                    else tabs(Modifier.weight(1f))
                    if (!search.shown) bar(false, barPlace)
                }
            } else Row(
                // Level with the navigation pill when there is one, like the other pages' top bars.
                Modifier.muiTopBarInset(MuiChrome.reserveNavPill, NuvioTheme.spacing.sm, TopBarHeight)
                    .padding(start = NuvioTheme.spacing.sm, end = NuvioTheme.spacing.xl)
                    .fillMaxWidth()
                    .height(TopBarHeight)
                    .muiNavPillInset(MuiChrome.reserveNavPill, NuvioTheme.spacing.sm, gap = NuvioTheme.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
            ) {
                tabs(Modifier.weight(1f))
                bar(false, barPlace)
                if (squeeze < 2) MuiTopClock()
            }
            Box(Modifier.padding(start = NuvioTheme.spacing.sm)) {
                NuTubeSearchSuggestions(search, suggestions, downTarget, onSearch, onClearSearches)
            }
        }
    }
}


/** The top bar's round buttons, so closing the window one opened can go back to it. */
internal class MusicBarButtons {
    val party = FocusRequester()
    val account = FocusRequester()
    val settings = FocusRequester()
}
