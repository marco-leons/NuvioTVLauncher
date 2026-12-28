package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.SettingsUiStyle
import com.nuvio.tv.launcher.PanelTitle
import com.nuvio.tv.launcher.sidebarPanelWidth
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * On a TV the list of settings is a side menu of its own, where the app's side menu stands on other pages: the pages in
 * the side menu's order, then everything that has no page. The app's menu opens over it (Left or Back).
 */

/** Whether Settings has a side menu of its own: on a TV, unless its pages are tabs along the top (Horizon). */
@Composable
internal fun settingsHaveOwnMenu(): Boolean =
    NuvioTheme.settingsUiStyle != SettingsUiStyle.HORIZON && !com.nuvio.tv.mobile.rememberIsMobileView() && !com.nuvio.tv.mobile.rememberIsPhoneDevice()

/** Search first, then the pages in the order of the side menu ([menu], their ids), the ones taken off it after them, then the rest. */
internal fun List<SettingsCategory>.inMenuOrder(menu: List<String>): List<SettingsCategory> {
    val order = menu.ifEmpty { SideMenuPages.DEFAULT_ORDER }
    val (pages, others) = filter { it != SettingsCategory.SEARCH }.partition { it.page != null }
    val (shown, off) = pages.partition { it.page in order }
    return filter { it == SettingsCategory.SEARCH } + shown.sortedBy { order.indexOf(it.page) } + off.filter { !it.linkOnly } + others
}

/** The page whose settings picking this opens straight away, beside it: nothing of it is left in Settings. */
internal fun SettingsCategory.opensPage(menu: List<String>): String? =
    page?.takeIf { linkOnly || (this == SettingsCategory.CALENDAR || this == SettingsCategory.SPORTS) && it in menu }

/** With the icon the side menu has for it. */
internal fun SettingsSectionSpec.withMenuIcon(): SettingsSectionSpec = when (category) {
    SettingsCategory.CALENDAR -> copy(icon = Icons.Default.CalendarMonth)
    SettingsCategory.ON_DEMAND -> copy(icon = Icons.Default.VideoLibrary)
    SettingsCategory.MUSIC -> copy(icon = Icons.Default.LibraryMusic)
    SettingsCategory.YOUTUBE -> copy(icon = null, rawIconRes = R.raw.sidebar_nutube)
    SettingsCategory.DEFAULT_LAUNCHER -> copy(icon = Icons.Default.RocketLaunch) // Home has the house
    else -> this
}

/** What the list shows for a page that has all of its settings beside it. */
@Composable
internal fun pageSectionSpec(category: SettingsCategory): SettingsSectionSpec = when (category) {
    SettingsCategory.APPS_PAGE -> SettingsSectionSpec(category, stringResource(R.string.apps_title), Icons.Default.Apps)
    SettingsCategory.RECORDINGS_PAGE -> SettingsSectionSpec(category, stringResource(R.string.iptv_recordings_recordings), Icons.Default.RadioButtonChecked)
    SettingsCategory.DOWNLOADS_PAGE -> SettingsSectionSpec(category, stringResource(R.string.iptv_od_downloads), Icons.Default.Download)
    SettingsCategory.RADIO_PAGE -> SettingsSectionSpec(category, stringResource(R.string.radio_nav_label), Icons.Default.Radio)
    else -> SettingsSectionSpec(category, stringResource(R.string.nav_home), Icons.Default.Home)
}

/** The page of Settings for a page that has all of its settings beside it: the way there. */
@Composable
internal fun PageLinkSettingsContent(category: SettingsCategory, initialFocusRequester: FocusRequester?) {
    val panel = PAGE_PANELS.first { it.page == category.page }
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(title = pageSectionSpec(category).title, subtitle = stringResource(R.string.settings_menu_page_sub))
        PagePanelLink(panel, if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier)
    }
}

/** The side menu itself, round its [list]: as wide and at the same edge as the settings beside a page. [own] off (a tablet): just the list. */
@Composable
internal fun SettingsMenuPanel(own: Boolean, list: @Composable ColumnScope.() -> Unit) {
    if (!own) return Column(Modifier.width(SETTINGS_LIST_WIDTH).fillMaxHeight(), content = list)
    val corner = NuvioTheme.skin.parts.dialogCorner
    Column(
        Modifier.width(sidebarPanelWidth()).fillMaxHeight()
            .skinPanel(RoundedCornerShape(topEnd = corner, bottomEnd = corner), fill = NuvioTheme.colors.Background)
            .padding(top = NuvioTheme.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        PanelTitle(stringResource(R.string.nav_settings))
        list()
    }
}

private val SETTINGS_LIST_WIDTH = 220.dp

/** Lower than in the wide list, so more of them show, as in the app's side menu. */
internal val SettingsMenuItemHeight = 42.dp
