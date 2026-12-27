package com.nuvio.tv.launcher

import com.nuvio.tv.data.local.ExperienceModeDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.setStillWatchingEnabled
import com.nuvio.tv.data.local.setStreamAutoPlayNextEpisodeEnabled
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.domain.model.HomeLayout
import javax.inject.Inject

/**
 * The setup a new profile starts with: Essential, and the settings we recommend where they differ from the app's own
 * defaults. To recommend another setting, add a line to [apply]. Profiles that already have a setup never get it.
 */
class RecommendedSetup @Inject constructor(
    private val experience: ExperienceModeDataStore,
    private val layout: LayoutPreferenceDataStore,
    private val player: PlayerSettingsDataStore,
) {
    suspend fun apply() {
        // Playback: the next episode starts by itself, and it asks if you're still there after a few.
        player.setStreamAutoPlayNextEpisodeEnabled(true)
        player.setStillWatchingEnabled(true)

        // Last: these mark the profile as set up.
        experience.setMode(ExperienceMode.ESSENTIAL)
        layout.setLayout(HomeLayout.MODERN)
    }
}
