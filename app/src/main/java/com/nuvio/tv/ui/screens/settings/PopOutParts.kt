package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.launcher.LocalCameFrom
import com.nuvio.tv.launcher.LocalPopOutEntries
import com.nuvio.tv.launcher.PopOutPart
import com.nuvio.tv.launcher.ScrollingRows
import com.nuvio.tv.launcher.look
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.ui.LiveTvSettingsViewModel
import com.nuvio.tv.settings.sharing.SharingLaunch
import com.nuvio.tv.ui.components.CardPage
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * The settings in the side menu that aren't a page's own rows or a page of Settings: what Launcher, Appearance and Live TV
 * lead to (PopOutPart), and the rows that lead there.
 */

/** Rows to the parts of [parent]. The one that was just open takes [first], or else the first row if [first] is theirs to take. */
@Composable
internal fun PopOutPartRows(parent: String, first: FocusRequester?, onEntry: (String) -> Unit) {
    val cameFrom = LocalCameFrom.current
    val parts = PopOutPart.entries.filter { it.parent == parent }
    parts.forEachIndexed { i, part ->
        val lit = if (cameFrom == null) i == 0 else part.id == cameFrom
        PartRow(stringResource(part.title), stringResource(part.about), part.icon, if (lit && first != null) Modifier.focusRequester(first) else Modifier) { onEntry(part.id) }
    }
}

/** A row that opens a page of settings, with a few words on what is there. */
@Composable
private fun PartRow(name: String, about: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) =
    NarrowSettingsRow(name, onClick, modifier, value = about, icon = icon)

/** Under Appearance: how each part of the app looks, here or on the part's own page. */
@Composable
internal fun AppearancePartsGroup(first: FocusRequester?, onEntry: (String) -> Unit) = NarrowSettingsGroup(stringResource(R.string.popout_parts)) {
    @Composable
    fun To(title: Int, icon: ImageVector, id: String) = NarrowSettingsRow(stringResource(title), { onEntry(id) }, icon = icon)
    To(R.string.nav_home, Icons.Default.Home, SideMenuPages.HOME)
    To(R.string.iptv_settings_live_tv, Icons.Default.LiveTv, SideMenuPages.LIVE_TV)
    To(R.string.popout_title_pages, Icons.Default.Description, SettingsCategory.LAYOUT.name)
    To(R.string.settings_playback, Icons.Default.PlayCircle, SettingsCategory.PLAYBACK.name)
    PopOutPartRows(SettingsCategory.APPEARANCE.name, first, onEntry)
}

/** Everything one [part] has. */
@Composable
internal fun PopOutPartSettings(part: PopOutPart, first: FocusRequester) {
    val narrowPage = pageInPanel()
    when (part) {
        PopOutPart.SIDEBAR -> Box(narrowPage) { SideMenuSettingsContent(first) }
        PopOutPart.QUICK_SETTINGS -> ScrollingRows { NarrowSettingsGroup(null) { LauncherClockWeatherSettings(Modifier.focusRequester(first)) } }
        PopOutPart.NOW_PLAYING -> ScrollingRows { NarrowSettingsGroup(null) { NowPlayingRows(Modifier.focusRequester(first)) } }
        PopOutPart.HOME_BUTTON -> Box(narrowPage) { DefaultLauncherSettingsContent(first, homeButton = true) }
        PopOutPart.CARDS -> ScrollingRows {
            SettingsNote(stringResource(R.string.popout_cards_note))
            CardPage.entries.forEachIndexed { i, page ->
                Box(if (i == 0) Modifier.focusRequester(first).focusGroup() else Modifier) { NarrowSettingsGroup(pageName(page)) { OwnCardRows(page) } }
            }
        }
        PopOutPart.CARD_DEPTH -> Box(narrowPage) { LayoutSettingsContent(initialFocusRequester = first, only = listOf(LayoutSection.CARD_DEPTH)) }
        PopOutPart.CUSTOM_POSTERS -> Box(narrowPage) { LayoutSettingsContent(initialFocusRequester = first, only = listOf(LayoutSection.CUSTOM_POSTERS)) }
        PopOutPart.LIVE_SETUP -> LivePart(LiveTvPage.MAIN, first)
        PopOutPart.LIVE_GUIDE -> LivePart(LiveTvPage.GUIDE, first)
        PopOutPart.LIVE_INFO -> ScrollingRows {
            val live: LiveTvSettingsViewModel = hiltViewModel()
            val settings by live.settings.collectAsStateWithLifecycle()
            NarrowSettingsGroup(null) { LiveTvInfoPanelRows(settings, live::update, Modifier.focusRequester(first)) }
        }
        PopOutPart.LIVE_WATCHING -> LivePart(LiveTvPage.PLAYBACK, first)
        PopOutPart.LIVE_HOME -> LivePart(LiveTvPage.INTEGRATION, first)
        PopOutPart.LIVE_SAFETY -> LivePart(LiveTvPage.SAFETY, first)
    }
}

@Composable
private fun pageInPanel() = Modifier.fillMaxSize().padding(horizontal = NuvioTheme.spacing.sm).padding(top = NuvioTheme.spacing.sm)

/** One page of Settings › Live TV, which scrolls by itself. */
@Composable
internal fun LivePart(page: LiveTvPage, first: FocusRequester) =
    CompositionLocalProvider(LocalRowsOnPages provides if (page == LiveTvPage.RECORDINGS) rowsOnPanel() else rowsOnPages(SettingsCategory.LIVE_TV)) {
        Box(pageInPanel()) {
            LiveTvSettingsContent(page = page, initialFocusRequester = first, onOpenSharing = { SharingLaunch.pending.value = SharingLaunch.Mode.SYNC })
        }
    }

/** What is behind the arrow, while the arrow itself is highlighted. */
@Composable
internal fun PopOutMorePreview() = Column(
    Modifier.fillMaxSize().padding(horizontal = NuvioTheme.spacing.md + NuvioTheme.spacing.sm), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
) {
    Text(stringResource(R.string.popout_more_about), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
    Spacer(Modifier.height(NuvioTheme.spacing.xs))
    LocalPopOutEntries.current.filter { it.low && it.parent == null }.forEach { entry ->
        val look = entry.look()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            look.icon?.let { Icon(it, contentDescription = null, tint = NuvioTheme.colors.TextTertiary, modifier = Modifier.size(NuvioTheme.spacing.lg)) }
            Text(look.name, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 1)
        }
    }
}

/** A few words where an entry has nothing to change. */
@Composable
internal fun PopOutNote(@StringRes text: Int) = Text(
    stringResource(text), Modifier.padding(horizontal = NuvioTheme.spacing.md + NuvioTheme.spacing.sm), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary
)
