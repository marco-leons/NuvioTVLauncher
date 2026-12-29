package com.nuvio.tv.settings.sharing

import com.nuvio.tv.livetv.sync.SyncPart
import com.nuvio.tv.livetv.sync.SyncParts

/**
 * The topics on Settings › Sync. Every setting belongs to exactly one, whichever way it travels (Nuvio's account
 * sync or Setup Sync), so one switch covers the whole topic.
 */
internal enum class SyncGroup {
    LOOK, HOME, PLAYBACK, LIVE_TV, SPORTS, SERVICES, LAUNCHER, LOGINS, VPN, APP;

    /** The topic's settings, in the catalogue's order. */
    val fields: List<SharingField> by lazy { SharingCatalog.fields.filter { it.syncGroup == this } }

    /** Some of it travels with the Nuvio account itself, so it syncs with Setup Sync off too. */
    val followsAccount: Boolean by lazy { fields.any { it.coreFeature != null } }

    companion object {
        fun of(field: SharingField): SyncGroup {
            val part = SharingMessages.partOf(field)
            return when {
                part == SyncPart.LOGINS -> LOGINS
                part == SyncPart.VPN || field.category == SharingCategory.NETWORK -> VPN
                field.owner == "live" && field.key.startsWith("calendar_") -> SPORTS
                else -> when (field.category) {
                    SharingCategory.APPEARANCE -> LOOK
                    SharingCategory.HOME -> HOME
                    SharingCategory.PLAYBACK -> PLAYBACK
                    SharingCategory.SPORTS -> SPORTS
                    SharingCategory.SERVICES -> SERVICES
                    SharingCategory.CHANNELS, SharingCategory.GUIDE, SharingCategory.ON_DEMAND, SharingCategory.RECORDINGS -> LIVE_TV
                    else -> APP
                }
            }
        }

        /** Where a part of the setup goes for entries that aren't in the settings catalogue (sign-ins, reminders, app tiles). */
        fun of(part: SyncPart): SyncGroup = when (part) {
            SyncPart.LOGINS -> LOGINS
            SyncPart.VPN -> VPN
            SyncPart.LAUNCHER -> LAUNCHER
            SyncPart.HOME_ROWS -> HOME
            SyncPart.SPORTS, SyncPart.CALENDAR -> SPORTS
            SyncPart.FAVORITES, SyncPart.BEHAVIOR, SyncPart.LOOK -> LIVE_TV
        }

        /** The topic a saved setup's entry belongs to, or null when it always syncs. */
        fun ofKey(key: String): SyncGroup? {
            val field = SharingTransfer.fieldOf(key)
            return if (field != null) field.syncGroup.takeUnless { field.ownerManaged } else SyncParts.partOf(key)?.let(::of)
        }
    }
}
