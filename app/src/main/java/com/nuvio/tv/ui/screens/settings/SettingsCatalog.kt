package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import com.nuvio.tv.R

/** [title] is the heading over the group; a group without one gets a plain divider. */
internal enum class SettingsRailGroup(@param:StringRes val title: Int? = null) {
    SEARCH,
    ACCOUNT(R.string.settings_group_account),
    LOOK,
    WATCH,
    EXTRAS,
    SERVICES,
    SYSTEM
}

internal enum class SettingsCategory(val group: SettingsRailGroup) {
    SEARCH(SettingsRailGroup.SEARCH),
    ACCOUNT(SettingsRailGroup.ACCOUNT), // Account & Profiles
    SHARING(SettingsRailGroup.ACCOUNT), // Sync
    PROFILES(SettingsRailGroup.ACCOUNT),
    WATCH_PARTY(SettingsRailGroup.ACCOUNT),
    APPEARANCE(SettingsRailGroup.LOOK),
    LAYOUT(SettingsRailGroup.LOOK),
    SIDE_MENU(SettingsRailGroup.LOOK), // Live TV fork
    CONTENT_DISCOVERY(SettingsRailGroup.WATCH),
    PLAYBACK(SettingsRailGroup.WATCH),
    LIVE_TV(SettingsRailGroup.EXTRAS), // Live TV fork
    ON_DEMAND(SettingsRailGroup.EXTRAS), // Live TV fork
    SPORTS(SettingsRailGroup.EXTRAS), // Live TV fork
    YOUTUBE(SettingsRailGroup.EXTRAS), // YouTube fork
    CALENDAR(SettingsRailGroup.EXTRAS), // Live TV fork
    VPN(SettingsRailGroup.EXTRAS),
    INTEGRATION(SettingsRailGroup.SERVICES),
    TRACKING(SettingsRailGroup.SERVICES),
    DEFAULT_LAUNCHER(SettingsRailGroup.SYSTEM), // Launcher
    LAUNCHER_BUTTONS(SettingsRailGroup.SYSTEM), // Launcher
    ADVANCED(SettingsRailGroup.SYSTEM),
    ABOUT(SettingsRailGroup.SYSTEM),
    DEBUG(SettingsRailGroup.SYSTEM),
    EXPERIENCE(SettingsRailGroup.SYSTEM)
}

internal fun visibleSettingsCategories(
    isPrimaryProfile: Boolean,
    isEssentialMode: Boolean,
    isDebugBuild: Boolean,
    isWatchPartyAvailable: Boolean = false,
    isMobileView: Boolean = false
): List<SettingsCategory> = SettingsCategory.entries.filter { category ->
    when (category) {
        SettingsCategory.ACCOUNT -> isPrimaryProfile
        // Manage Profiles lives on Account & Profiles now.
        SettingsCategory.PROFILES -> false
        // The TV opens it from Home's gear panel, which a phone doesn't have.
        SettingsCategory.WATCH_PARTY -> isWatchPartyAvailable && isMobileView
        SettingsCategory.DEBUG -> isDebugBuild && !isEssentialMode
        SettingsCategory.EXPERIENCE -> false
        else -> true
    }
}

internal fun List<SettingsCategory>.startsNewGroup(index: Int): Boolean =
    index > 0 && this[index - 1].group != this[index].group
