package com.nuvio.tv.settings.sharing

import androidx.annotation.StringRes
import com.nuvio.tv.R
import com.nuvio.tv.livetv.sync.SyncPart

/** The name and one-line description of each part on Settings › Sync. */
internal object SyncPartStrings {
    @StringRes fun title(part: SyncPart): Int = when (part) {
        SyncPart.LOGINS -> R.string.iptv_settings_sync_logins
        SyncPart.VPN -> R.string.iptv_settings_sync_vpn
        SyncPart.FAVORITES -> R.string.iptv_settings_sync_favorites
        SyncPart.HOME_ROWS -> R.string.iptv_settings_sync_home_rows
        SyncPart.SPORTS -> R.string.iptv_settings_sports
        SyncPart.CALENDAR -> R.string.iptv_settings_sync_calendar
        SyncPart.BEHAVIOR -> R.string.iptv_settings_sync_behavior
        SyncPart.LOOK -> R.string.iptv_settings_sync_look
        SyncPart.LAUNCHER -> R.string.launcher_settings_sync_part
    }

    @StringRes fun description(part: SyncPart): Int = when (part) {
        SyncPart.LOGINS -> R.string.iptv_settings_sync_logins_description
        SyncPart.VPN -> R.string.iptv_settings_sync_vpn_description
        SyncPart.FAVORITES -> R.string.iptv_settings_sync_favorites_description
        SyncPart.HOME_ROWS -> R.string.iptv_settings_sync_home_rows_description
        SyncPart.SPORTS -> R.string.iptv_settings_sync_sports_description
        SyncPart.CALENDAR -> R.string.iptv_settings_sync_calendar_description
        SyncPart.BEHAVIOR -> R.string.iptv_settings_sync_behavior_description
        SyncPart.LOOK -> R.string.iptv_settings_sync_look_description
        SyncPart.LAUNCHER -> R.string.launcher_settings_sync_part_description
    }
}
