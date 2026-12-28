package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.livetv.calendar.SideMenuPages

/** A faint line in the rail separates the groups. */
internal enum class SettingsRailGroup {
    /** You, and how the app looks. */
    PERSONAL,
    /** Where things come from and how they play. */
    SOURCES,
    /** The app's own pages. */
    PAGES,
    SYSTEM
}

/** [page]: the side menu's page it is about, if any. [linkOnly]: all of that page's settings are beside it, on a TV. */
internal enum class SettingsCategory(val group: SettingsRailGroup, val page: String? = null, val linkOnly: Boolean = false) {
    SEARCH(SettingsRailGroup.PERSONAL),
    // Account & Profiles: profiles, sync to other devices, backups and the Nuvio account on one page.
    SHARING(SettingsRailGroup.PERSONAL),
    WATCH_PARTY(SettingsRailGroup.PERSONAL),
    APPEARANCE(SettingsRailGroup.PERSONAL),
    LAYOUT(SettingsRailGroup.PERSONAL),
    NOTIFICATIONS(SettingsRailGroup.PERSONAL), // Phones and tablets only
    SIDE_MENU(SettingsRailGroup.PERSONAL), // Live TV fork
    DEFAULT_LAUNCHER(SettingsRailGroup.PERSONAL), // Launcher
    CONTENT_DISCOVERY(SettingsRailGroup.SOURCES),
    INTEGRATION(SettingsRailGroup.SOURCES), // Integrations, with Tracking first
    PLAYBACK(SettingsRailGroup.SOURCES), // Downloads is one of its sections
    HOME_PAGE(SettingsRailGroup.PAGES, SideMenuPages.HOME, linkOnly = true),
    APPS_PAGE(SettingsRailGroup.PAGES, SideMenuPages.APPS, linkOnly = true),
    RECORDINGS_PAGE(SettingsRailGroup.PAGES, SideMenuPages.RECORDINGS, linkOnly = true),
    DOWNLOADS_PAGE(SettingsRailGroup.PAGES, SideMenuPages.DOWNLOADS, linkOnly = true),
    RADIO_PAGE(SettingsRailGroup.PAGES, SideMenuPages.RADIO, linkOnly = true),
    DISCOVER(SettingsRailGroup.PAGES, SideMenuPages.DISCOVER),
    LIVE_TV(SettingsRailGroup.PAGES, SideMenuPages.LIVE_TV), // Live TV fork
    SPORTS(SettingsRailGroup.PAGES, SideMenuPages.SPORTS), // Live TV fork
    YOUTUBE(SettingsRailGroup.PAGES, SideMenuPages.YOUTUBE),
    MUSIC(SettingsRailGroup.PAGES, SideMenuPages.MUSIC),
    ON_DEMAND(SettingsRailGroup.PAGES, SideMenuPages.ON_DEMAND), // Live TV fork
    CALENDAR(SettingsRailGroup.PAGES, SideMenuPages.CALENDAR), // Live TV fork
    LAUNCHER_BUTTONS(SettingsRailGroup.SYSTEM), // Launcher
    VPN(SettingsRailGroup.SYSTEM),
    ADVANCED(SettingsRailGroup.SYSTEM),
    ABOUT(SettingsRailGroup.SYSTEM),
    DEBUG(SettingsRailGroup.SYSTEM),
    EXPERIENCE(SettingsRailGroup.SYSTEM)
}

internal fun visibleSettingsCategories(
    isEssentialMode: Boolean,
    isDebugBuild: Boolean,
    isWatchPartyAvailable: Boolean = false,
    isPhone: Boolean = false
): List<SettingsCategory> = SettingsCategory.entries.filter { category ->
    when (category) {
        SettingsCategory.DISCOVER -> com.nuvio.tv.domain.model.DiscoverFeature.available
        SettingsCategory.WATCH_PARTY -> isWatchPartyAvailable
        SettingsCategory.NOTIFICATIONS -> isPhone
        SettingsCategory.DEBUG -> isDebugBuild && !isEssentialMode
        SettingsCategory.EXPERIENCE -> false
        else -> !category.linkOnly || !isPhone
    }
}

internal fun List<SettingsCategory>.startsNewGroup(index: Int): Boolean =
    index > 0 && this[index - 1].group != this[index].group
