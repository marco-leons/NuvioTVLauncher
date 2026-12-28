package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.sports.SportsLaunch
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.SportsViewModel
import com.nuvio.tv.ui.theme.NuvioTheme

private enum class ChannelCheckMode(val title: Int, val shortLabel: Int, val description: Int) {
    OFF(R.string.sportsui_sx_check_off, R.string.sportsui_sx_check_off, R.string.sportsui_sx_check_off_desc),
    IDLE(R.string.sportsui_sx_check_idle, R.string.sportsui_sx_check_idle_short, R.string.sportsui_sx_check_idle_desc),
    WHILE_WATCHING(R.string.sportsui_sx_check_preview, R.string.sportsui_sx_check_preview_short, R.string.sportsui_sx_check_preview_desc)
}

/** One channel-check policy and picker for Sports and grouped Live TV stations. */
@Composable
internal fun ChannelChecksSetting(repo: com.nuvio.tv.livetv.sports.SportsRepository) {
    val s by repo.settings.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val channelCheckMode = when {
        !s.autoCheckChannels -> ChannelCheckMode.OFF
        s.checkChannelsDuringPlayback -> ChannelCheckMode.WHILE_WATCHING
        else -> ChannelCheckMode.IDLE
    }
    SettingsActionRow(
        title = stringResource(R.string.sportsui_settings_channel_checks),
        subtitle = stringResource(R.string.sportsui_settings_checks_channel_availability_resolution_and_fps),
        value = stringResource(channelCheckMode.shortLabel),
        leadingIcon = Icons.Default.Tune,
        onClick = { open = true }
    )
    if (open) SettingsSingleChoiceDialog(
        title = stringResource(R.string.sportsui_settings_channel_checks),
        options = ChannelCheckMode.entries.map { SettingsPickerOption(it, stringResource(it.title), description = stringResource(it.description)) },
        selectedValue = channelCheckMode,
        onOptionSelected = { mode ->
            repo.updateSettings {
                it.copy(
                    autoCheckChannels = mode != ChannelCheckMode.OFF,
                    checkChannelsDuringPlayback = mode == ChannelCheckMode.WHILE_WATCHING
                )
            }
            open = false
        },
        onDismiss = { open = false },
        subtitle = stringResource(R.string.sportsui_settings_checks_run_on_game_pages_and_on_grouped)
    )
}

/** Sports, in Nuvio's settings (next to Live TV). */
@Composable
fun SportsSettingsContent(
    onOpenTeams: () -> Unit = {},
    initialFocusRequester: FocusRequester? = null,
    viewModel: SportsViewModel = hiltViewModel()
) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val movedToPage = movedToPage()
    fun update(t: (SportsSettings) -> SportsSettings) = viewModel.repo.updateSettings(t)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.sportsui_sports),
            subtitle = stringResource(R.string.sportsui_settings_scores_and_schedules_and_which_of_your_channels)
        )
        PagePanelLinks()
        LazyColumn(
            state = rememberSettingsSearchListState(),
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            if (!s.showInSidebar) item(key = "off") {
                SettingsGroupCard {
                    SettingsActionRow(
                        title = stringResource(R.string.sportsui_settings_sports_is_turned_off),
                        subtitle = stringResource(R.string.sportsui_settings_the_sports_page_game_reminders_and_scores_on),
                        value = stringResource(R.string.sportsui_sx_turn_on),
                        onClick = { update { it.copy(showInSidebar = true) } }
                    )
                }
            }
            if (!movedToPage) item(key = "teams") {
                SportsTeamsGroup(
                    viewModel,
                    onTeams = { arrange -> if (arrange) SportsLaunch.openArrange(); onOpenTeams() },
                    first = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
                )
            }
            if (!movedToPage) item(key = "watching") { SportsWatchingGroup(viewModel) }
            if (!movedToPage) item(key = "reminders") { SportsRemindersGroup(viewModel) }
            if (!movedToPage) item(key = "channels") { SportsChannelsGroup(viewModel) }
            if (!movedToPage) item(key = "replays") { SportsReplaysGroup(viewModel) }
            item(key = "about") {
                Text(
                    text = stringResource(R.string.sportsui_sx_about),
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextTertiary,
                    modifier = Modifier.padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.lg)
                )
            }
        }
    }
}
