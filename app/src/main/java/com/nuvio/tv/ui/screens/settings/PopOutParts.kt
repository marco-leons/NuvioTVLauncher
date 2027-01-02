package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.launcher.LocalCameFrom
import com.nuvio.tv.launcher.PopOutPart
import com.nuvio.tv.launcher.ScrollingRows
import com.nuvio.tv.launcher.look
import com.nuvio.tv.launcher.popOutEntries
import com.nuvio.tv.livetv.calendar.SideMenuPages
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
    To(R.string.iptv_side_menu_menu_features, PopOutPart.SIDEBAR.icon, PopOutPart.SIDEBAR.id)
    To(R.string.popout_quick_settings, PopOutPart.QUICK_SETTINGS.icon, PopOutPart.QUICK_SETTINGS.id)
    To(R.string.nav_home, Icons.Default.Home, SideMenuPages.HOME)
    To(R.string.iptv_settings_live_tv, Icons.Default.LiveTv, SideMenuPages.LIVE_TV)
    To(R.string.layout_section_detail, Icons.Default.Description, SettingsCategory.LAYOUT.name)
    To(R.string.settings_playback, Icons.Default.PlayCircle, SettingsCategory.PLAYBACK.name)
    PopOutPartRows(SettingsCategory.APPEARANCE.name, first, onEntry)
}

/** Everything one [part] has. */
@Composable
internal fun PopOutPartSettings(part: PopOutPart, first: FocusRequester) {
    val narrowPage = Modifier.fillMaxSize().padding(horizontal = NuvioTheme.spacing.sm).padding(top = NuvioTheme.spacing.sm)
    when (part) {
        PopOutPart.SIDEBAR -> Box(narrowPage) { SideMenuSettingsContent(first) }
        PopOutPart.QUICK_SETTINGS -> ScrollingRows { NarrowSettingsGroup(null) { LauncherClockWeatherSettings(Modifier.focusRequester(first)) } }
        PopOutPart.NOW_PLAYING -> ScrollingRows { NarrowSettingsGroup(null) { NowPlayingRows(Modifier.focusRequester(first)) } }
        PopOutPart.CARDS -> ScrollingRows {
            SettingsNote(stringResource(R.string.popout_cards_note))
            CardPage.entries.forEachIndexed { i, page ->
                Box(if (i == 0) Modifier.focusRequester(first).focusGroup() else Modifier) { NarrowSettingsGroup(pageName(page)) { OwnCardRows(page) } }
            }
        }
        PopOutPart.CARD_DEPTH -> Box(narrowPage) { LayoutSettingsContent(initialFocusRequester = first, only = listOf(LayoutSection.CARD_DEPTH)) }
        PopOutPart.CUSTOM_POSTERS -> Box(narrowPage) { LayoutSettingsContent(initialFocusRequester = first, only = listOf(LayoutSection.CUSTOM_POSTERS)) }
        PopOutPart.LIVE_SETUP -> LivePart(LiveTvPage.MAIN, first, narrowPage)
        PopOutPart.LIVE_GUIDE -> LivePart(LiveTvPage.GUIDE, first, narrowPage)
        PopOutPart.LIVE_WATCHING -> LivePart(LiveTvPage.PLAYBACK, first, narrowPage)
        PopOutPart.LIVE_HOME -> LivePart(LiveTvPage.INTEGRATION, first, narrowPage)
        PopOutPart.LIVE_SAFETY -> LivePart(LiveTvPage.SAFETY, first, narrowPage)
    }
}

@Composable
private fun LivePart(page: LiveTvPage, first: FocusRequester, modifier: Modifier) =
    CompositionLocalProvider(LocalRowsOnPages provides rowsOnPages(SettingsCategory.LIVE_TV)) {
        Box(modifier) {
            LiveTvSettingsContent(page = page, initialFocusRequester = first, onOpenSharing = { SharingLaunch.pending.value = SharingLaunch.Mode.SYNC })
        }
    }

/** The one thing in Home's settings that opens a page of its own, so it stands alone and in the theme's colour. */
@Composable
internal fun EditHomeRow(first: Modifier, onClick: () -> Unit) = NarrowSettingsGroup(null, accent = true) {
    NarrowSettingsRow(stringResource(R.string.edit_home_title), onClick, first, value = stringResource(R.string.popout_edit_home_about), icon = Icons.Default.Edit)
}

/** What is behind the arrow, while the arrow itself is highlighted. */
@Composable
internal fun PopOutMorePreview(visible: List<SettingsCategory>) = Column(
    Modifier.fillMaxSize().padding(horizontal = NuvioTheme.spacing.md + NuvioTheme.spacing.sm), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
) {
    Text(stringResource(R.string.popout_more_about), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
    remember(visible) { popOutEntries(emptyList(), visible).filter { it.low } }.forEach { entry ->
        val look = entry.look()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            look.icon?.let { Icon(it, contentDescription = null, tint = NuvioTheme.colors.TextTertiary, modifier = Modifier.size(NuvioTheme.spacing.lg)) }
            Text(look.name, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 1)
        }
    }
}

/** Downloads over the whole screen: where they are saved, in which quality, and their backup. */
@Composable
internal fun DownloadsSettingsPage(first: FocusRequester) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
    SettingsDetailHeader(stringResource(R.string.dls_title), stringResource(R.string.dls_subtitle))
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(bottom = 18.dp)) {
        SettingsGroupCard { DownloadsSettingsSection(everything = true, first = first) }
    }
}
