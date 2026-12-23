package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import com.nuvio.tv.R

/** [title] is the heading over the group; a group without one gets a plain divider. */
internal enum class SettingsRailGroup(@param:StringRes val title: Int? = null) {
    SEARCH,
    ACCOUNT(R.string.settings_group_account),
    HOME(R.string.settings_group_home),
    LOOK(R.string.settings_group_look),
    PLAYBACK(R.string.settings_playback),
    SOURCES(R.string.settings_group_sources),
    LIVE(R.string.settings_group_live),
    MUSIC(R.string.settings_group_music),
    REMOTE(R.string.settings_group_remote),
    SYSTEM(R.string.settings_group_system)
}

internal enum class SettingsCategory(val group: SettingsRailGroup) {
    SEARCH(SettingsRailGroup.SEARCH),
    ACCOUNT(SettingsRailGroup.ACCOUNT), // Account & Profiles
    SHARING(SettingsRailGroup.ACCOUNT), // Sync
    PROFILES(SettingsRailGroup.ACCOUNT),
    WATCH_PARTY(SettingsRailGroup.ACCOUNT),
    HOME_HEADER(SettingsRailGroup.HOME),
    HOME_APPS(SettingsRailGroup.HOME), // Launcher
    HOME_CONTINUE_WATCHING(SettingsRailGroup.HOME),
    HOME_ROWS(SettingsRailGroup.HOME),
    HOME_POSTERS(SettingsRailGroup.HOME),
    APPEARANCE(SettingsRailGroup.LOOK), // Theme
    SIDE_MENU(SettingsRailGroup.LOOK), // Live TV fork
    DETAIL_PAGE(SettingsRailGroup.LOOK), // A movie or show's own page
    STREAM_LIST(SettingsRailGroup.LOOK),
    AMBIENT(SettingsRailGroup.LOOK),
    PLAYBACK(SettingsRailGroup.PLAYBACK), // Player; Essential mode has everything of playback here
    STREAM_SELECTION(SettingsRailGroup.PLAYBACK),
    AUDIO(SettingsRailGroup.PLAYBACK),
    SUBTITLES(SettingsRailGroup.PLAYBACK),
    SKIP_UP_NEXT(SettingsRailGroup.PLAYBACK),
    PICTURE(SettingsRailGroup.PLAYBACK),
    PLAYBACK_ADVANCED(SettingsRailGroup.PLAYBACK),
    ADDONS(SettingsRailGroup.SOURCES), // Addons & Plugins
    MEDIA_SERVERS(SettingsRailGroup.SOURCES),
    DEBRID(SettingsRailGroup.SOURCES), // Debrid & Cloud
    USENET(SettingsRailGroup.SOURCES),
    P2P(SettingsRailGroup.SOURCES),
    INFO_RATINGS(SettingsRailGroup.SOURCES),
    TRACKING(SettingsRailGroup.SOURCES),
    LIVE_TV(SettingsRailGroup.LIVE), // Playlists & Guides
    LIVE_CHANNELS(SettingsRailGroup.LIVE), // Channels & Groups
    LIVE_GUIDE(SettingsRailGroup.LIVE),
    LIVE_WATCHING(SettingsRailGroup.LIVE),
    RECORDINGS(SettingsRailGroup.LIVE),
    ON_DEMAND(SettingsRailGroup.LIVE),
    SPORTS(SettingsRailGroup.LIVE),
    CALENDAR(SettingsRailGroup.LIVE),
    PARENTAL(SettingsRailGroup.LIVE),
    YOUTUBE(SettingsRailGroup.MUSIC), // nuTube
    MUSIC(SettingsRailGroup.MUSIC),
    MUSIC_ACCOUNTS(SettingsRailGroup.MUSIC),
    DEFAULT_LAUNCHER(SettingsRailGroup.REMOTE), // Home Button
    LAUNCHER_BUTTONS(SettingsRailGroup.REMOTE), // Button Mapper
    GENERAL(SettingsRailGroup.SYSTEM),
    VPN(SettingsRailGroup.SYSTEM), // Network & VPN
    PERFORMANCE(SettingsRailGroup.SYSTEM),
    UPDATES(SettingsRailGroup.SYSTEM),
    ABOUT(SettingsRailGroup.SYSTEM), // About & Diagnostics
    DEBUG(SettingsRailGroup.SYSTEM)
}

internal fun visibleSettingsCategories(
    isPrimaryProfile: Boolean,
    isEssentialMode: Boolean,
    isDebugBuild: Boolean,
    isWatchPartyAvailable: Boolean = false,
    isMobileView: Boolean = false,
    hasInAppUpdates: Boolean = true
): List<SettingsCategory> = SettingsCategory.entries.filter { category ->
    when (category) {
        SettingsCategory.ACCOUNT -> isPrimaryProfile
        // Manage Profiles lives on Account & Profiles now.
        SettingsCategory.PROFILES -> false
        // The TV opens it from Home's gear panel, which a phone doesn't have.
        SettingsCategory.WATCH_PARTY -> isWatchPartyAvailable && isMobileView
        SettingsCategory.HOME_POSTERS, SettingsCategory.DETAIL_PAGE, SettingsCategory.STREAM_LIST,
        SettingsCategory.STREAM_SELECTION, SettingsCategory.AUDIO, SettingsCategory.SUBTITLES, SettingsCategory.SKIP_UP_NEXT,
        SettingsCategory.PICTURE, SettingsCategory.PLAYBACK_ADVANCED, SettingsCategory.P2P, SettingsCategory.PERFORMANCE -> !isEssentialMode
        SettingsCategory.UPDATES -> hasInAppUpdates
        SettingsCategory.DEBUG -> isDebugBuild && !isEssentialMode
        else -> true
    }
}

internal fun List<SettingsCategory>.startsNewGroup(index: Int): Boolean =
    index > 0 && this[index - 1].group != this[index].group

/** What the settings menu lists: every page, or with tabs one item per group (its first page stands for it). */
internal fun List<SettingsCategory>.menuItems(tabs: Boolean): List<SettingsCategory> =
    if (tabs) distinctBy { it.group } else this

/** The menu's item that [category] is under. */
internal fun List<SettingsCategory>.menuItemOf(category: SettingsCategory, tabs: Boolean): SettingsCategory =
    if (tabs) firstOrNull { it.group == category.group } ?: category else category

/** The pages shown as tabs with [category]: its whole group, or none when it's alone in it. */
internal fun List<SettingsCategory>.tabsWith(category: SettingsCategory, tabs: Boolean): List<SettingsCategory> =
    if (tabs) filter { it.group == category.group }.takeIf { it.size > 1 }.orEmpty() else emptyList()
