package com.nuvio.tv.ui.screens.experimental

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.color.COLOR_HELP
import com.nuvio.tv.core.phonesound.LISTEN_ON_PHONE
import com.nuvio.tv.core.player.LIGHTER_SOURCES
import com.nuvio.tv.data.repository.MARK_FILLER
import com.nuvio.tv.livetv.ondemand.NEW_EPISODE_DOWNLOADS
import com.nuvio.tv.livetv.ondemand.NewEpisodeShowsRow
import com.nuvio.tv.ui.screens.player.CAST_WITH_PHOTOS
import com.nuvio.tv.ui.screens.player.PlayerButtonsEditor
import com.nuvio.tv.ui.screens.player.RECAP_IN_PLAYER
import com.nuvio.tv.ui.screens.player.SUBTITLES_ON_SKIP_BACK
import com.nuvio.tv.ui.screens.player.TRANSLATED_SUBTITLES
import com.nuvio.tv.ui.screens.settings.CheckMyDeviceRow
import com.nuvio.tv.ui.screens.settings.SettingsActionRow

/** Experimental › Settings: what is new in the player. */
val PLAYER_EXPERIMENTS = ExperimentalSection(
    R.string.experimental_section_player,
    listOf(SUBTITLES_ON_SKIP_BACK, TRANSLATED_SUBTITLES, RECAP_IN_PLAYER, CAST_WITH_PHOTOS, MARK_FILLER, LIGHTER_SOURCES, NEW_EPISODE_DOWNLOADS, LISTEN_ON_PHONE)
) {
    NewEpisodeShowsRow()
    PlayerButtonsSetting()
    ExperimentalChoiceRow(COLOR_HELP) { stringResource(it.label) }
    CheckMyDeviceRow()
}

@Composable
private fun PlayerButtonsSetting() {
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(title = stringResource(R.string.player_buttons), subtitle = stringResource(R.string.player_buttons_sub), onClick = { open = true })
    if (open) PlayerButtonsEditor(onDone = { open = false })
}
