package com.nuvio.tv.settings.sharing

import androidx.annotation.StringRes
import com.nuvio.tv.R

/** The name and one-line description of each topic on Settings › Sync. */
internal object SyncGroupStrings {
    @StringRes fun title(group: SyncGroup): Int = when (group) {
        SyncGroup.LOOK -> R.string.sync_topic_look
        SyncGroup.HOME -> R.string.sync_topic_home
        SyncGroup.PLAYBACK -> R.string.sync_topic_playback
        SyncGroup.LIVE_TV -> R.string.sync_topic_live_tv
        SyncGroup.SPORTS -> R.string.sync_topic_sports
        SyncGroup.SERVICES -> R.string.sync_topic_services
        SyncGroup.LAUNCHER -> R.string.sync_topic_launcher
        SyncGroup.LOGINS -> R.string.sync_topic_logins
        SyncGroup.VPN -> R.string.sync_topic_vpn
        SyncGroup.APP -> R.string.sync_topic_app
    }

    @StringRes fun description(group: SyncGroup): Int = when (group) {
        SyncGroup.LOOK -> R.string.sync_topic_look_description
        SyncGroup.HOME -> R.string.sync_topic_home_description
        SyncGroup.PLAYBACK -> R.string.sync_topic_playback_description
        SyncGroup.LIVE_TV -> R.string.sync_topic_live_tv_description
        SyncGroup.SPORTS -> R.string.sync_topic_sports_description
        SyncGroup.SERVICES -> R.string.sync_topic_services_description
        SyncGroup.LAUNCHER -> R.string.sync_topic_launcher_description
        SyncGroup.LOGINS -> R.string.sync_topic_logins_description
        SyncGroup.VPN -> R.string.sync_topic_vpn_description
        SyncGroup.APP -> R.string.sync_topic_app_description
    }
}
