package com.nuvio.tv.launcher

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.NUTUBE_LABEL
import com.nuvio.tv.R
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.ui.screens.settings.LayoutSection
import com.nuvio.tv.ui.screens.settings.LiveTvPage
import com.nuvio.tv.ui.screens.settings.PlaybackSection
import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.ui.screens.settings.SettingsSearchDestination
import com.nuvio.tv.ui.screens.settings.settingsSectionSpec

/*
 * The icons of the settings that pop out of the side menu (SidebarSettingsPanel.kt): Launcher and Appearance, the pages
 * that are in the menu in the menu's own order, and a down arrow. Behind that is a second row of icons, for everything that
 * isn't about a page and, in a group of their own, for the pages that aren't in the menu: those open over the whole screen.
 */

/** One icon there, or a page of settings that one of them leads to ([parent]). */
internal data class PopOutEntry(
    val id: String,
    /** A [SideMenuPages] id. */
    val page: String? = null,
    /** What Settings has for it, under the page's own rows if it is a page. */
    val category: SettingsCategory? = null,
    /** Comes in with the settings: the side menu itself has no such icon. A page like that can be added to it. */
    val added: Boolean = true,
    /** There is a thin line above it, as in the menu, or a new group of settings starts with it. */
    val line: Boolean = false,
    /** There is one under it: the menu's own icons come next. */
    val lineBelow: Boolean = false,
    /** It has no settings here and goes away as they come in: an app pinned to the menu, or a page whose settings are elsewhere. */
    val app: DrawerItem? = null,
    /** Behind the down arrow, so its settings have the whole screen. */
    val low: Boolean = false,
    /** It has no icon: a row in the settings of this entry opens it. */
    val parent: String? = null,
    val part: PopOutPart? = null
)

/** It has the whole screen as a page of Settings draws itself; a menu's page or a part of one has its own rows there, as wide as it needs. */
internal val PopOutEntry.isSettings: Boolean get() = low && page == null && part == null

/** The pages of settings that have a row in another entry's settings instead of an icon. */
internal enum class PopOutPart(
    val parent: String,
    @param:StringRes val title: Int,
    @param:StringRes val about: Int,
    val icon: ImageVector,
    /** What it is called elsewhere in the app, if that is a category of Settings. */
    val category: SettingsCategory? = null
) {
    SIDEBAR(LAUNCHER_ENTRY, R.string.iptv_side_menu_menu_features, R.string.popout_sidebar_about, Icons.Default.Menu, SettingsCategory.SIDE_MENU),
    QUICK_SETTINGS(LAUNCHER_ENTRY, R.string.popout_quick_settings, R.string.popout_quick_settings_about, Icons.Default.Tune),
    NOW_PLAYING(LAUNCHER_ENTRY, R.string.launcher_settings_section_now_playing, R.string.popout_now_playing_about, Icons.Default.PlayCircle),
    HOME_BUTTON(LAUNCHER_ENTRY, R.string.launcher_settings_home_button, R.string.popout_home_button_about, Icons.Default.Home, SettingsCategory.DEFAULT_LAUNCHER),
    CARDS(APPEARANCE_ENTRY, R.string.popout_cards, R.string.popout_cards_about, Icons.Default.AspectRatio),
    CARD_DEPTH(APPEARANCE_ENTRY, R.string.settings_card_depth_title, R.string.layout_section_card_depth_desc, Icons.Default.Layers),
    CUSTOM_POSTERS(APPEARANCE_ENTRY, R.string.layout_custom_poster_title, R.string.layout_section_custom_poster_desc, Icons.Default.PhotoLibrary),
    LIVE_SETUP(SideMenuPages.LIVE_TV, R.string.iptv_settings_setup, R.string.popout_live_setup_about, Icons.Default.Tune),
    LIVE_GUIDE(SideMenuPages.LIVE_TV, R.string.iptv_settings_guide, R.string.popout_live_guide_about, Icons.Default.LiveTv),
    LIVE_INFO(SideMenuPages.LIVE_TV, R.string.popout_live_info, R.string.popout_live_info_about, Icons.Default.Info),
    LIVE_WATCHING(SideMenuPages.LIVE_TV, R.string.popout_live_watching, R.string.popout_live_watching_about, Icons.Default.PlayCircle),
    LIVE_HOME(SideMenuPages.LIVE_TV, R.string.iptv_settings_home_screen_nuvio, R.string.popout_live_home_about, Icons.Default.Home),
    LIVE_SAFETY(SideMenuPages.LIVE_TV, R.string.popout_live_safety, R.string.popout_live_safety_about, Icons.Default.Lock);

    /** Its [PopOutEntry.id]. */
    val id: String get() = category?.name ?: name
}

/** What everything here belongs to: the launcher itself. Its rows lead to the parts of it. */
internal const val LAUNCHER_ENTRY = "LAUNCHER"
private const val APPEARANCE_ENTRY = "APPEARANCE"

/** Behind the arrow, from what more people change to what hardly anyone does, in groups. */
private val LOW_GROUPS: List<List<SettingsCategory>> = listOf(
    listOf(SettingsCategory.SHARING, SettingsCategory.PLAYBACK, SettingsCategory.CONTENT_DISCOVERY, SettingsCategory.INTEGRATION, SettingsCategory.LAYOUT),
    listOf(SettingsCategory.LAUNCHER_BUTTONS, SettingsCategory.VPN, SettingsCategory.WATCH_PARTY)
)
private val VERY_LAST_CATEGORIES = listOf(SettingsCategory.ADVANCED, SettingsCategory.ABOUT)

/** Pages without settings of their own: Radio's are with Music's, and Library has none yet. They only have an icon when they can be added to the menu. */
private val NO_ENTRY = setOf(SideMenuPages.RADIO, SideMenuPages.LIBRARY)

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

/** The page's own rows ([com.nuvio.tv.ui.screens.settings.SideMenuPageSettings]) are all there is of these, with what they lead to. */
private val ALL_ON_PAGE = setOf(SettingsCategory.CALENDAR, SettingsCategory.SPORTS, SettingsCategory.LIVE_TV)

/** The entry that has [category]'s settings, or the part of them that [destination] is in. */
internal fun popOutEntryOf(category: SettingsCategory, destination: SettingsSearchDestination? = null): String = when (category) {
    SettingsCategory.LAYOUT -> when (destination?.section) {
        LayoutSection.HOME_LAYOUT.name, LayoutSection.HOME_CONTENT.name, LayoutSection.CONTINUE_WATCHING.name, LayoutSection.FOCUSED_POSTER.name -> SideMenuPages.HOME
        LayoutSection.POSTER_CARD.name -> PopOutPart.CARDS.id
        LayoutSection.CARD_DEPTH.name -> PopOutPart.CARD_DEPTH.id
        LayoutSection.CUSTOM_POSTERS.name -> PopOutPart.CUSTOM_POSTERS.id
        else -> category.name
    }
    SettingsCategory.LIVE_TV -> when {
        destination?.section in LIVE_SAFETY_SECTIONS -> PopOutPart.LIVE_SAFETY.id
        destination?.livePage == LiveTvPage.MAIN -> PopOutPart.LIVE_SETUP.id
        destination?.livePage == LiveTvPage.GUIDE -> PopOutPart.LIVE_GUIDE.id
        destination?.livePage == LiveTvPage.PLAYBACK -> PopOutPart.LIVE_WATCHING.id
        destination?.livePage == LiveTvPage.INTEGRATION -> PopOutPart.LIVE_HOME.id
        destination?.livePage == LiveTvPage.RECORDINGS -> SideMenuPages.RECORDINGS
        else -> SideMenuPages.LIVE_TV
    }
    SettingsCategory.PLAYBACK -> if (destination?.section == PlaybackSection.DOWNLOADS.name) SideMenuPages.DOWNLOADS else category.name
    else -> PAGE_CATEGORIES.entries.firstOrNull { it.value == category }?.key ?: category.name
}

/** The sections of Live TV's settings that [PopOutPart.LIVE_SAFETY] has. */
private val LIVE_SAFETY_SECTIONS = setOf("parental", "reminders", "help")

/**
 * The icons from top to bottom, with a thin line between their groups: Launcher and Appearance, then the pages as they are in
 * the side [menu]. Those behind the arrow come after them ([PopOutEntry.low]), the pages that aren't in the menu last but one
 * group, and then the [PopOutPart]s, which have no icon. [visible]: what Settings shows on this TV. Search has the gear's place.
 */
internal fun popOutEntries(menu: List<DrawerItem>, visible: List<SettingsCategory>): List<PopOutEntry> {
    fun page(id: String, item: DrawerItem?) = PopOutEntry(
        id, page = id, category = PAGE_CATEGORIES[id]?.takeIf { it in visible && it !in ALL_ON_PAGE }, added = item == null, line = item?.sectionStart == true
    )
    val inMenu = menu.mapNotNull { item ->
        val id = SidebarPageMenuRequest.idOf(item) ?: return@mapNotNull null
        if (item.appPackage != null || id in NO_ENTRY) PopOutEntry("menu:$id", added = false, line = item.sectionStart, app = item) else page(id, item)
    }
    val off = SideMenuPages.DEFAULT_ORDER.filter { id ->
        menu.none { SidebarPageMenuRequest.idOf(it) == id } && (id != SideMenuPages.DISCOVER || SettingsCategory.DISCOVER in visible)
    }
    val named = LOW_GROUPS.flatten() + VERY_LAST_CATEGORIES + PAGE_CATEGORIES.values +
        PopOutPart.entries.mapNotNull { it.category } + SettingsCategory.APPEARANCE + SettingsCategory.SEARCH
    fun low(categories: List<SettingsCategory>) = categories.filter { it in visible }
        .mapIndexed { i, it -> PopOutEntry(it.name, category = it, line = i == 0, low = true) }
    val low = LOW_GROUPS.flatMap(::low) + off.mapIndexed { i, it -> page(it, null).copy(category = PAGE_CATEGORIES[it]?.takeIf { c -> c in visible }, line = i == 0, low = true) } +
        low((visible - named.toSet()) + VERY_LAST_CATEGORIES)
    return listOf(PopOutEntry(LAUNCHER_ENTRY), PopOutEntry(APPEARANCE_ENTRY, category = SettingsCategory.APPEARANCE, lineBelow = true)) + inMenu +
        low + PopOutPart.entries.map { PopOutEntry(it.id, category = it.category, low = it.parent in off, parent = it.parent, part = it) }
}

/** The entry that has the settings of the page [id]: Music for Radio, which is one of its tabs; Library can only be moved or hidden. */
internal fun popOutEntryAt(id: String): String = when (id) {
    SideMenuPages.RADIO -> SideMenuPages.MUSIC
    SideMenuPages.LIBRARY -> PopOutPart.SIDEBAR.id
    else -> id
}

/** The arrow in the gear's place, to the icons of all other settings, and the one back from there. */
internal val POP_OUT_MORE = PopOutEntry("MORE")
internal val POP_OUT_LESS = PopOutEntry("LESS", lineBelow = true, low = true)

/** At the bottom of the icons: it finds a setting, over the whole screen. Above the arrow it is [POP_OUT_FIND], so it only does that once it is picked. */
internal val POP_OUT_FIND = PopOutEntry("FIND")
internal val POP_OUT_SEARCH = PopOutEntry(SettingsCategory.SEARCH.name, category = SettingsCategory.SEARCH, low = true)

/** What is drawn for an entry: its name, and the icon the side menu has for it. */
internal class PopOutLook(val name: String, val icon: ImageVector? = null, val iconRes: Int? = null)

@Composable
internal fun PopOutEntry.look(): PopOutLook = when {
    app != null -> PopOutLook(app.label, app.icon, app.iconRes)
    page != null -> pageLook(page)
    part != null -> PopOutLook(stringResource(part.title), part.icon)
    id == LAUNCHER_ENTRY -> PopOutLook(stringResource(R.string.settings_default_launcher), Icons.Default.RocketLaunch)
    id == POP_OUT_MORE.id -> PopOutLook(stringResource(R.string.popout_more), Icons.Default.ExpandMore)
    id == POP_OUT_LESS.id -> PopOutLook(stringResource(R.string.popout_less), Icons.Default.ExpandLess)
    id == POP_OUT_FIND.id || category == SettingsCategory.SEARCH -> PopOutLook(stringResource(R.string.main_settings_search_title), Icons.Default.ManageSearch)
    category == SettingsCategory.LAYOUT -> PopOutLook(stringResource(R.string.popout_title_pages), Icons.Default.Description)
    else -> settingsSectionSpec(checkNotNull(category)).let { spec ->
        PopOutLook(
            spec.title,
            if (category == SettingsCategory.CONTENT_DISCOVERY) Icons.Default.Extension else spec.icon, // Discover has the compass here
            spec.rawIconRes
        )
    }
}

@Composable
internal fun pageLook(page: String): PopOutLook = when (page) {
    SideMenuPages.HOME -> PopOutLook(stringResource(R.string.nav_home), Icons.Default.Home)
    SideMenuPages.DISCOVER -> PopOutLook(stringResource(R.string.nav_discover), Icons.Default.Explore)
    SideMenuPages.SEARCH -> PopOutLook(stringResource(R.string.nav_search), iconRes = R.raw.sidebar_search)
    SideMenuPages.LIBRARY -> PopOutLook(stringResource(R.string.nav_library), iconRes = R.raw.sidebar_library)
    SideMenuPages.APPS -> PopOutLook(stringResource(R.string.apps_title), Icons.Default.Apps)
    SideMenuPages.CALENDAR -> PopOutLook(stringResource(R.string.nav_calendar), Icons.Default.CalendarMonth)
    SideMenuPages.DOWNLOADS -> PopOutLook(stringResource(R.string.iptv_od_downloads), Icons.Default.Download)
    SideMenuPages.YOUTUBE -> PopOutLook(NUTUBE_LABEL, iconRes = R.raw.sidebar_nutube)
    SideMenuPages.MUSIC -> PopOutLook(stringResource(R.string.music_nav_label), Icons.Default.LibraryMusic)
    SideMenuPages.RADIO -> PopOutLook(stringResource(R.string.radio_nav_label), Icons.Default.Radio)
    else -> liveMenuNames().let { names ->
        when (page) {
            SideMenuPages.LIVE_TV -> PopOutLook(names.liveTv, Icons.Default.LiveTv)
            SideMenuPages.SPORTS -> PopOutLook(names.sports, Icons.Default.EmojiEvents)
            SideMenuPages.ON_DEMAND -> PopOutLook(names.onDemand, Icons.Default.VideoLibrary)
            else -> PopOutLook(names.recordings, Icons.Default.RadioButtonChecked)
        }
    }
}
