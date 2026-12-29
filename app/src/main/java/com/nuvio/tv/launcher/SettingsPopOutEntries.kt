package com.nuvio.tv.launcher

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.NUTUBE_LABEL
import com.nuvio.tv.R
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.ui.screens.settings.settingsSectionSpec

/*
 * The icons of the settings that pop out of the side menu (SidebarSettingsPanel.kt): the menu's own pages in the menu's
 * own order, and round them everything that has no page.
 */

/** One icon there. [page]: a [SideMenuPages] id; [category]: what Settings has for it, under the page's own rows if it is a page. */
internal data class PopOutEntry(
    val id: String,
    val page: String? = null,
    val category: SettingsCategory? = null,
    /** Comes in with the settings: the side menu itself has no such icon. */
    val added: Boolean = true,
    /** There is a thin line above it, as in the menu, or a new group of settings starts with it. */
    val line: Boolean = false,
    /** There is one under it: the menu's own icons come next. */
    val lineBelow: Boolean = false,
    /** An app pinned to the menu: it goes away as the settings come in. */
    val app: DrawerItem? = null
)

/** What a new TV needs first and people look for most, above the pages: who you are, how it looks, how it plays, what it plays. */
private val FIRST_CATEGORIES = listOf(
    SettingsCategory.SHARING, SettingsCategory.APPEARANCE, SettingsCategory.PLAYBACK, SettingsCategory.CONTENT_DISCOVERY, SettingsCategory.INTEGRATION
)

/** Under the pages, from what more people change to what hardly anyone does. What isn't here comes before the last two. */
private val LAST_CATEGORIES = listOf(
    SettingsCategory.LAYOUT, SettingsCategory.SIDE_MENU, SettingsCategory.DEFAULT_LAUNCHER, SettingsCategory.LAUNCHER_BUTTONS,
    SettingsCategory.VPN, SettingsCategory.WATCH_PARTY
)
private val VERY_LAST_CATEGORIES = listOf(SettingsCategory.ADVANCED, SettingsCategory.ABOUT)

/** The part of Settings each page brings with it. */
private val PAGE_CATEGORIES = mapOf(
    SideMenuPages.DISCOVER to SettingsCategory.DISCOVER,
    SideMenuPages.CALENDAR to SettingsCategory.CALENDAR,
    SideMenuPages.LIVE_TV to SettingsCategory.LIVE_TV,
    SideMenuPages.SPORTS to SettingsCategory.SPORTS,
    SideMenuPages.ON_DEMAND to SettingsCategory.ON_DEMAND,
    SideMenuPages.YOUTUBE to SettingsCategory.YOUTUBE,
    SideMenuPages.MUSIC to SettingsCategory.MUSIC,
)

/** The page's own rows ([com.nuvio.tv.ui.screens.settings.SideMenuPageSettings]) are all there is of these. */
private val ALL_ON_PAGE = setOf(SettingsCategory.CALENDAR, SettingsCategory.SPORTS)

/** The icon that has [category]'s settings. */
internal fun popOutEntryOf(category: SettingsCategory): String =
    PAGE_CATEGORIES.entries.firstOrNull { it.value == category }?.key ?: category.name

/**
 * The icons from top to bottom, with a thin line between them: the first of the settings without a page, the pages as they
 * are in the side [menu] with the ones taken off it (not Radio, see [radioInMenu]), then the rest of the settings ([visible]: what Settings shows on this TV). Search has the gear's place.
 */
internal fun popOutEntries(menu: List<DrawerItem>, visible: List<SettingsCategory>): List<PopOutEntry> {
    fun page(id: String, item: DrawerItem?) = PopOutEntry(
        id, page = id, category = PAGE_CATEGORIES[id]?.takeIf { it in visible && it !in ALL_ON_PAGE }, added = item == null, line = item?.sectionStart == true
    )
    val inMenu = menu.mapNotNull { item ->
        val id = SidebarPageMenuRequest.idOf(item) ?: return@mapNotNull null
        if (item.appPackage != null) PopOutEntry(id, added = false, line = item.sectionStart, app = item) else page(id, item)
    }
    val off = SideMenuPages.DEFAULT_ORDER.filter { id ->
        id != SideMenuPages.RADIO && inMenu.none { it.id == id } && (id != SideMenuPages.DISCOVER || SettingsCategory.DISCOVER in visible)
    }
    val others = visible - FIRST_CATEGORIES.toSet() - PAGE_CATEGORIES.values.toSet() - SettingsCategory.SEARCH
    val rest = LAST_CATEGORIES.filter { it in others } + (others - LAST_CATEGORIES.toSet() - VERY_LAST_CATEGORIES.toSet()) + VERY_LAST_CATEGORIES.filter { it in others }
    val firsts = FIRST_CATEGORIES.filter { it in visible }
    return firsts.map { PopOutEntry(it.name, category = it, lineBelow = it == firsts.last()) } + inMenu + off.map { page(it, null) } +
        rest.map { PopOutEntry(it.name, category = it, line = it == rest.first()) }
}

/** Whether Radio is a page of its own in the side [menu]. If not it is a tab of Music, and its settings are with Music's. */
internal fun radioInMenu(menu: List<DrawerItem>): Boolean = menu.any { SidebarPageMenuRequest.idOf(it) == SideMenuPages.RADIO }

/** The icon that has the settings of [id]: Music for Radio, unless that is in the side [menu]. */
internal fun popOutEntryAt(id: String, menu: List<DrawerItem>): String =
    if (id == SideMenuPages.RADIO && !radioInMenu(menu)) SideMenuPages.MUSIC else id

/** The gear, which stays at the bottom: it finds a setting. */
internal val POP_OUT_GEAR = PopOutEntry(SettingsCategory.SEARCH.name, category = SettingsCategory.SEARCH, added = false)

/** What is drawn for an entry: its name, and the icon the side menu has for it. */
internal class PopOutLook(val name: String, val icon: ImageVector? = null, val iconRes: Int? = null)

@Composable
internal fun PopOutEntry.look(): PopOutLook = when {
    app != null -> PopOutLook(app.label, app.icon, app.iconRes)
    page != null -> pageLook(page)
    category == SettingsCategory.SEARCH -> PopOutLook(stringResource(R.string.main_settings_search_title), iconRes = R.raw.sidebar_settings)
    else -> settingsSectionSpec(checkNotNull(category)).let { spec ->
        PopOutLook(
            spec.title,
            when (category) { // Home has the house here, and Discover the compass
                SettingsCategory.DEFAULT_LAUNCHER -> Icons.Default.RocketLaunch
                SettingsCategory.CONTENT_DISCOVERY -> Icons.Default.Extension
                else -> spec.icon
            },
            spec.rawIconRes
        )
    }
}

@Composable
private fun pageLook(page: String): PopOutLook = when (page) {
    SideMenuPages.HOME -> PopOutLook(stringResource(R.string.nav_home), Icons.Default.Home)
    SideMenuPages.DISCOVER -> PopOutLook(stringResource(R.string.nav_discover), Icons.Default.Explore)
    SideMenuPages.SEARCH -> PopOutLook(stringResource(R.string.nav_search), iconRes = R.raw.sidebar_search)
    SideMenuPages.LIBRARY -> PopOutLook(stringResource(R.string.nav_library), iconRes = R.raw.sidebar_library)
    SideMenuPages.APPS -> PopOutLook(stringResource(R.string.apps_title), Icons.Default.Apps)
    SideMenuPages.CALENDAR -> PopOutLook(stringResource(R.string.nav_calendar), Icons.Default.CalendarMonth)
    SideMenuPages.DOWNLOADS -> PopOutLook(stringResource(R.string.iptv_od_downloads), Icons.Default.Download)
    SideMenuPages.YOUTUBE -> PopOutLook(NUTUBE_LABEL, iconRes = R.raw.sidebar_nutube)
    SideMenuPages.MUSIC -> PopOutLook(stringResource(R.string.music_nav_label), Icons.Default.LibraryMusic)
    else -> liveMenuNames().let { names ->
        when (page) {
            SideMenuPages.LIVE_TV -> PopOutLook(names.liveTv, Icons.Default.LiveTv)
            SideMenuPages.SPORTS -> PopOutLook(names.sports, Icons.Default.EmojiEvents)
            SideMenuPages.ON_DEMAND -> PopOutLook(names.onDemand, Icons.Default.VideoLibrary)
            SideMenuPages.RECORDINGS -> PopOutLook(names.recordings, Icons.Default.RadioButtonChecked)
            else -> PopOutLook(names.radio, Icons.Default.Radio)
        }
    }
}
