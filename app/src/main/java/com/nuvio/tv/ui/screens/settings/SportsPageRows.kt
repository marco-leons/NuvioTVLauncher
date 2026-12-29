package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.livetv.sports.ChannelRegions
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsScoreDelay
import com.nuvio.tv.livetv.sports.SportsAutoplay
import com.nuvio.tv.livetv.sports.SportsAutoplayMode
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.SportsViewModel
import com.nuvio.tv.livetv.ui.LiveDialog
import com.nuvio.tv.livetv.ui.LiveFocusRow
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.MenuItem
import com.nuvio.tv.livetv.ui.focusedTextColor
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import com.nuvio.tv.livetv.sports.channelLinks
import com.nuvio.tv.livetv.sports.channelsForPicker
import com.nuvio.tv.livetv.sports.clearFixes
import com.nuvio.tv.livetv.sports.liveStreamAddonNames
import com.nuvio.tv.livetv.sports.refreshNow
import com.nuvio.tv.livetv.sports.removeLink

/*
 * Sports' settings in groups: a TV has them on the page's own panel (SideMenuPageSettings.kt), a phone in Settings
 * (SportsSettingsContent.kt).
 */

private val REMIND_TIMES = listOf(0, 5, 10, 15, 30, 60)

@Composable
private fun remindLabel(m: Int): String =
    if (m <= 0) stringResource(R.string.sportsui_sx_when_it_starts) else pluralStringResource(R.plurals.sportsui_sx_minutes_before, m, m)

/** Who you follow, and where you are. [first]: on the first row. [onTeams] opens the page to follow teams, or the one to arrange them. */
@Composable
internal fun SportsTeamsGroup(viewModel: SportsViewModel, onTeams: (arrange: Boolean) -> Unit, first: Modifier = Modifier) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    fun update(t: (SportsSettings) -> SportsSettings) = viewModel.repo.updateSettings(t)
    var dialog by remember { mutableStateOf<String?>(null) }
    val close = { dialog = null }
    val f by viewModel.follows.collectAsStateWithLifecycle()
    val region = SportsCatalog.regionOf(s)
    SettingsGroupCard(title = stringResource(R.string.sportsui_settings_your_teams)) {
        val names = (f.teams.map { it.name } + f.pins.mapNotNull { SportsCatalog.league(it)?.name } + f.words.map { "\"$it\"" })
        SettingsActionRow(
            title = stringResource(R.string.sportsui_settings_teams_and_leagues_i_follow),
            subtitle = if (names.isEmpty()) stringResource(R.string.sportsui_sx_follow_nothing)
            else names.take(6).joinToString(", ") + if (names.size > 6) stringResource(R.string.sportsui_sx_and_more, names.size - 6) else "",
            value = if (names.isEmpty()) null else names.size.toString(),
            leadingIcon = Icons.Default.Star,
            onClick = { onTeams(false) },
            modifier = first
        )
        SettingsActionRow(
            title = stringResource(R.string.sportsui_arrange_my_sports),
            subtitle = stringResource(R.string.sportsui_settings_the_order_of_your_teams_and_leagues_rows),
            leadingIcon = Icons.Default.Tune,
            onClick = { onTeams(true) }
        )
        SettingsActionRow(
            title = stringResource(R.string.iptv_sports_your_region),
            subtitle = stringResource(R.string.iptv_sports_your_region_hint),
            value = if (s.region.isBlank()) stringResource(R.string.iptv_sports_region_name_this_tv, stringResource(SportsCatalog.regionNameRes(region))) else stringResource(SportsCatalog.regionNameRes(region)),
            leadingIcon = Icons.Default.Public,
            onClick = { dialog = "region" }
        )
    }
    when (dialog) {
        "region" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_sports_your_region_dialog),
            options = listOf(SettingsPickerOption("", stringResource(R.string.iptv_sports_region_same_tv, stringResource(SportsCatalog.regionNameRes(SportsCatalog.deviceRegion()))))) +
                SportsCatalog.regions.map { SettingsPickerOption(it.first, stringResource(SportsCatalog.regionNameRes(it.first))) },
            selectedValue = s.region,
            onOptionSelected = { v -> update { it.copy(region = v) }; close() },
            onDismiss = close
        )
    }
}

/** Scores, the game cards and which channel plays. */
@Composable
internal fun SportsWatchingGroup(viewModel: SportsViewModel) = Column(verticalArrangement = Arrangement.spacedBy(settingsGroupGap())) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    fun update(t: (SportsSettings) -> SportsSettings) = viewModel.repo.updateSettings(t)
    var dialog by remember { mutableStateOf<String?>(null) }
    val close = { dialog = null }
    // What the Sports page itself shows and how it looks; then the scores; then what opens a game.
    SettingsGroupCard(title = stringResource(R.string.settings_group_page)) {
        SettingsToggleRow(
            stringResource(R.string.sportsui_sx_t_video_window_in_sports),
            stringResource(R.string.sportsui_sx_t_games_play_in_a_window_on_the_sports_page),
            s.videoWindow,
            { update { it.copy(videoWindow = !it.videoWindow) } }
        )
        PageChoice(
            label = stringResource(R.string.mui_sports_card_design),
            description = stringResource(R.string.mui_sports_card_design_hint),
            options = listOf("gradient", "split"),
            selected = s.cardDesign,
            optionLabel = { stringResource(if (it == "split") R.string.mui_sports_card_split else R.string.mui_sports_card_gradient) },
            onSelect = { v -> update { it.copy(cardDesign = v) } }
        )
        SettingsToggleRow(
            stringResource(R.string.sportsui_sx_t_only_games_on_my_channels),
            stringResource(R.string.sportsui_sx_t_leaves_out_games_none_of_your_channels_show_games),
            s.onlyOnMyChannels,
            { update { it.copy(onlyOnMyChannels = !it.onlyOnMyChannels) } }
        )
    }
    SettingsGroupCard(title = stringResource(R.string.settings_group_scores)) {
        SettingsToggleRow(
            stringResource(R.string.sportsui_sx_t_hide_scores),
            stringResource(R.string.sportsui_sx_t_for_when_you_re_watching_on_catch_up_or),
            s.hideScores,
            { update { it.copy(hideScores = !it.hideScores) } }
        )
        SettingsUnder(stringResource(R.string.sportsui_sx_t_hide_scores), shown = !s.hideScores, whileOn = false) {
            SettingsActionRow(
                title = stringResource(R.string.iptv_sports_score_delay),
                subtitle = stringResource(R.string.iptv_sports_score_delay_hint),
                value = stringResource(SportsScoreDelay.labelRes(s.scoreDelaySeconds), SportsScoreDelay.labelArg(s.scoreDelaySeconds)),
                leadingIcon = Icons.Default.Timer,
                onClick = { dialog = "scoreDelay" }
            )
        }
        SettingsToggleRow(
            stringResource(R.string.sportsui_sx_t_score_pop_ups_while_watching),
            stringResource(R.string.sportsui_sx_t_when_the_game_you_re_watching_full_screen_scores),
            s.goalPopups,
            { update { it.copy(goalPopups = !it.goalPopups) } }
        )
        SettingsToggleRow(
            stringResource(R.string.sportsui_sx_t_score_on_the_info_bar),
            stringResource(R.string.sportsui_sx_t_shows_the_live_score_on_live_tv_s_info),
            s.scoreOnInfoBar,
            { update { it.copy(scoreOnInfoBar = !it.scoreOnInfoBar) } }
        )
        SettingsUnder(stringResource(R.string.sportsui_sx_t_score_on_the_info_bar), shown = s.scoreOnInfoBar) {
            SettingsToggleRow(
                stringResource(R.string.sportsui_sx_t_game_card_on_the_info_panel),
                stringResource(R.string.sportsui_sx_t_shows_the_game_s_card_in_the_top_right),
                s.cornerCard,
                { update { it.copy(cornerCard = !it.cornerCard) } }
            )
        }
        SettingsToggleRow(
            stringResource(R.string.sportsui_sx_t_pinned_scoreboards),
            stringResource(R.string.sportsui_sx_t_pin_up_to_3_live_games_from_the_info),
            s.pinnedScores,
            { update { it.copy(pinnedScores = !it.pinnedScores) } }
        )
    }
    SettingsGroupCard(title = stringResource(R.string.sportsui_settings_watching)) {
        SettingsToggleRow(
            stringResource(R.string.iptv_sports_best_channel_first),
            stringResource(R.string.iptv_sports_best_channel_first_hint),
            s.bestChannelFirst,
            { update { it.copy(bestChannelFirst = !it.bestChannelFirst) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_sports_include_hidden_groups),
            stringResource(R.string.iptv_sports_include_hidden_groups_hint),
            s.includeHiddenGroups,
            { update { it.copy(includeHiddenGroups = !it.includeHiddenGroups) } }
        )
        SettingsActionRow(
            title = stringResource(R.string.iptv_sports_autoplay),
            subtitle = stringResource(R.string.iptv_sports_autoplay_hint),
            value = stringResource(s.gameAutoplay.titleResource()),
            onClick = { dialog = "gameAutoplay" },
        )
        SettingsUnder(stringResource(R.string.iptv_sports_autoplay), shown = s.gameAutoplay == SportsAutoplayMode.CHECK, whileOn = null) {
            SettingsActionRow(
                title = stringResource(R.string.iptv_sports_autoplay_limit),
                subtitle = stringResource(R.string.iptv_sports_autoplay_limit_hint),
                value = s.gameAutoplayChecks.toString(),
                onClick = { dialog = "gameAutoplayChecks" },
            )
        }
        ChannelChecksSetting(viewModel.repo)
    }
    when (dialog) {
        "scoreDelay" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_sports_score_delay),
            options = SportsScoreDelay.CHOICES.map { SettingsPickerOption(it, stringResource(SportsScoreDelay.labelRes(it), SportsScoreDelay.labelArg(it))) },
            selectedValue = s.scoreDelaySeconds,
            onOptionSelected = { v -> update { it.copy(scoreDelaySeconds = v) }; close() },
            onDismiss = close
        )
        "gameAutoplay" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_sports_autoplay),
            options = SportsAutoplayMode.entries.map { mode ->
                val description = when (mode) {
                    SportsAutoplayMode.OFF -> R.string.iptv_sports_autoplay_off_hint
                    SportsAutoplayMode.IMMEDIATE -> R.string.iptv_sports_autoplay_immediate_hint
                    SportsAutoplayMode.CHECK -> R.string.iptv_sports_autoplay_check_hint
                }
                SettingsPickerOption(mode, stringResource(mode.titleResource()), description = stringResource(description))
            },
            selectedValue = s.gameAutoplay,
            onOptionSelected = { mode -> update { it.copy(gameAutoplayChoice = mode) }; dialog = null },
            onDismiss = { dialog = null },
        )
        "gameAutoplayChecks" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_sports_autoplay_limit),
            options = SportsAutoplay.checkChoices.map { SettingsPickerOption(it, it.toString()) },
            selectedValue = s.gameAutoplayChecks,
            onOptionSelected = { count -> update { it.copy(gameAutoplayChecks = count) }; dialog = null },
            onDismiss = { dialog = null },
        )
    }
}

/** Reminders and alerts for your teams. */
@Composable
internal fun SportsRemindersGroup(viewModel: SportsViewModel) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    fun update(t: (SportsSettings) -> SportsSettings) = viewModel.repo.updateSettings(t)
    var dialog by remember { mutableStateOf<String?>(null) }
    val close = { dialog = null }
    SettingsGroupCard(title = stringResource(R.string.sportsui_settings_reminders)) {
        SettingsToggleRow(
            stringResource(R.string.sportsui_sx_t_remind_me_about_my_teams),
            stringResource(R.string.sportsui_sx_t_a_message_before_your_teams_play_with_a_button),
            s.remindMyTeams,
            { update { it.copy(remindMyTeams = !it.remindMyTeams) } }
        )
        SettingsActionRow(
            title = stringResource(R.string.sportsui_settings_how_early),
            subtitle = stringResource(R.string.sportsui_settings_when_the_reminder_comes_up),
            value = remindLabel(s.remindMinutes),
            leadingIcon = Icons.Default.Notifications,
            onClick = { dialog = "remind" }
        )
        SettingsToggleRow(
            stringResource(R.string.sportsui_sx_t_switch_to_the_game_automatically),
            stringResource(R.string.sportsui_sx_t_when_a_reminder_goes_off_nuvio_switches_to_the),
            s.autoSwitch,
            { update { it.copy(autoSwitch = !it.autoSwitch) } }
        )
        SettingsToggleRow(
            stringResource(R.string.sportsui_sx_t_scoring_alerts_for_my_teams),
            stringResource(R.string.sportsui_sx_t_a_small_card_in_the_corner_when_one_of),
            s.scoringAlerts,
            { update { it.copy(scoringAlerts = !it.scoringAlerts) } }
        )
    }
    when (dialog) {
        "remind" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.sportsui_settings_remind_me),
            options = REMIND_TIMES.map { SettingsPickerOption(it, remindLabel(it)) },
            selectedValue = s.remindMinutes,
            onOptionSelected = { v -> update { it.copy(remindMinutes = v) }; close() },
            onDismiss = close
        )
    }
}

/** How games find your channels. */
@Composable
internal fun SportsChannelsGroup(viewModel: SportsViewModel) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    fun update(t: (SportsSettings) -> SportsSettings) = viewModel.repo.updateSettings(t)
    var dialog by remember { mutableStateOf<String?>(null) }
    val close = { dialog = null }
    val links = s.networkChannels.size + s.teamChannels.size + s.leagueChannels.size + s.eventChannels.size
    val fixes = links + s.blocked.size
    SettingsGroupCard(title = stringResource(R.string.sportsui_channels)) {
        // The same Channel Order as Live TV settings (Backups, Quick Channels and game pages).
        SettingsActionRow(
            title = stringResource(R.string.iptv_backup_order_title),
            subtitle = stringResource(R.string.iptv_backup_order_row_subtitle),
            leadingIcon = Icons.Default.Tune,
            onClick = { dialog = "channelOrder" }
        )
        val updatingSports = stringResource(R.string.iptv_sports_updating)
        SettingsActionRow(
            title = stringResource(R.string.sportsui_settings_find_channels_again),
            subtitle = stringResource(R.string.sportsui_settings_looks_through_your_channels_and_guide_for_today),
            leadingIcon = Icons.Default.Refresh,
            onClick = { viewModel.repo.refreshNow(); LiveTvNotice.show(updatingSports) }
        )
        SettingsActionRow(
            title = stringResource(R.string.sportsui_settings_channels_from),
            subtitle = stringResource(R.string.sportsui_sx_region_sub),
            value = ChannelRegions.shortNameRes(s.channelRegion)?.let { stringResource(it) } ?: ChannelRegions.shortName(s.channelRegion),
            leadingIcon = Icons.Default.Public,
            onClick = { dialog = "channelRegion" }
        )
        SettingsActionRow(
            title = stringResource(R.string.sportsui_settings_preferred_channel_groups),
            subtitle = stringResource(R.string.sportsui_sx_groups_sub),
            value = if (s.preferredGroups.isEmpty()) stringResource(R.string.sportsui_sx_none) else s.preferredGroups.size.toString(),
            leadingIcon = Icons.Default.Star,
            onClick = { dialog = "groups" }
        )
        SettingsActionRow(
            title = stringResource(R.string.sportsui_settings_your_channel_links),
            subtitle = stringResource(R.string.sportsui_settings_channels_you_picked_with_fix_channel_for_a),
            value = if (links == 0) stringResource(R.string.sportsui_sx_none) else links.toString(),
            leadingIcon = Icons.Default.LiveTv,
            onClick = { dialog = "links" }
        )
        SettingsActionRow(
            title = stringResource(R.string.sportsui_settings_forget_my_channel_fixes),
            subtitle = stringResource(R.string.sportsui_settings_all_channels_you_picked_or_took_off_with),
            value = if (fixes == 0) stringResource(R.string.sportsui_sx_none) else fixes.toString(),
            leadingIcon = Icons.Default.Refresh,
            enabled = fixes > 0,
            onClick = { dialog = "clear" }
        )
    }
    when (dialog) {
        "channelOrder" -> {
            val live by viewModel.liveSettings.collectAsStateWithLifecycle(initialValue = null)
            val playlists by viewModel.playlists.collectAsStateWithLifecycle(initialValue = null)
            val current = live
            if (current != null && playlists != null) BackupOrderDialog(
                settings = current,
                playlists = playlists.orEmpty(),
                addonNames = { viewModel.repo.liveStreamAddonNames() },
                groupNames = viewModel::groupNames,
                onUpdate = viewModel::updateLiveSettings,
                onDismiss = close
            )
        }
        "channelRegion" -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.home_rows_option_channels),
            options = ChannelRegions.all.map { SettingsPickerOption(it.first, ChannelRegions.nameRes(it.first)?.let { res -> stringResource(res) } ?: it.second) },
            selectedValue = s.channelRegion,
            onOptionSelected = { v -> update { it.copy(channelRegion = v) }; close() },
            onDismiss = close
        )
        "groups" -> GroupsDialog(
            viewModel = viewModel,
            chosen = s.preferredGroups,
            onToggle = { g ->
                val key = g.lowercase().trim()
                update { cur -> cur.copy(preferredGroups = if (key in cur.preferredGroups) cur.preferredGroups - key else cur.preferredGroups + key) }
            },
            onDismiss = close
        )
        "links" -> LinksDialog(s, viewModel, onForgetAll = { dialog = "clear" }, onDismiss = close)
        "clear" -> {
            val first = remember { FocusRequester() }
            LiveDialog(onDismiss = close, width = 480.dp) {
                LiveText(stringResource(R.string.sportsui_settings_forget_your_channel_fixes), size = 20.sp, weight = FontWeight.Bold)
                LiveText(
                    stringResource(R.string.sportsui_settings_sports_goes_back_to_finding_channels_by_itself),
                    color = NuvioTheme.colors.TextSecondary, size = 13.sp, maxLines = 3
                )
                Spacer(Modifier.height(12.dp))
                MenuItem(stringResource(R.string.sportsui_sx_forget_them), Modifier.focusRequester(first)) { viewModel.repo.clearFixes(); close() }
                MenuItem(stringResource(R.string.sportsui_sx_cancel)) { close() }
            }
            LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
        }
    }
}

/** What a finished game's page lists. */
@Composable
internal fun SportsReplaysGroup(viewModel: SportsViewModel) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    fun update(t: (SportsSettings) -> SportsSettings) = viewModel.repo.updateSettings(t)
    SettingsGroupCard(title = stringResource(R.string.sportsui_settings_replays_highlights)) {
        SettingsToggleRow(
            stringResource(R.string.sportsui_sx_t_show_highlights),
            stringResource(R.string.sportsui_sx_t_a_finished_game_s_page_lists_highlights_recaps_and),
            s.showHighlights,
            { update { it.copy(showHighlights = !it.showHighlights) } }
        )
        SettingsToggleRow(
            stringResource(R.string.sportsui_sx_t_show_condensed_games),
            stringResource(R.string.sportsui_sx_t_a_finished_game_s_page_lists_condensed_games_the),
            s.showCondensed,
            { update { it.copy(showCondensed = !it.showCondensed) } }
        )
    }
}

/** Your channel groups (most channels first, sports-looking ones at the top); OK ticks one. */
@Composable
private fun GroupsDialog(viewModel: SportsViewModel, chosen: Set<String>, onToggle: (String) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val groups = remember {
        viewModel.repo.channelsForPicker()
            .filter { it.group.isNotBlank() }
            .groupingBy { it.group }.eachCount()
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.key.contains("sport", ignoreCase = true) }
                    .thenBy { it.key.lowercase() }
            )
            .map { it.key to it.value }
    }
    LiveDialog(onDismiss = onDismiss, width = 620.dp) {
        LiveText(stringResource(R.string.sportsui_settings_preferred_channel_groups_heading), size = 20.sp, weight = FontWeight.Bold)
        LiveText(
            stringResource(R.string.sportsui_settings_ok_ticks_a_group_its_channels_go_to),
            color = NuvioTheme.colors.TextSecondary, size = 13.sp, maxLines = 3
        )
        Spacer(Modifier.height(10.dp))
        if (groups.isEmpty()) LiveText(stringResource(R.string.sportsui_settings_no_channel_groups_yet_add_a_playlist_in), color = NuvioTheme.colors.TextSecondary, size = 13.sp)
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(groups, key = { it.first }) { (g, n) ->
                val on = g.lowercase().trim() in chosen
                LiveFocusRow(
                    modifier = (if (g == groups.first().first) Modifier.focusRequester(first) else Modifier).fillMaxWidth(),
                    onClick = { onToggle(g) }
                ) { focused ->
                    LiveText(if (on) "✓" else " ", color = focusedTextColor(focused), size = 16.sp, weight = FontWeight.Bold)
                    LiveText(g, color = focusedTextColor(focused), size = 15.sp, modifier = Modifier.weight(1f))
                    LiveText("$n", color = if (focused) focusedTextColor(true) else NuvioTheme.colors.TextSecondary, size = 12.sp)
                }
            }
        }
    }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
}

/** Your channel links, by kind; OK removes one. */
@Composable
private fun LinksDialog(s: SportsSettings, viewModel: SportsViewModel, onForgetAll: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val links = remember(s.networkChannels, s.teamChannels, s.leagueChannels, s.eventChannels) { viewModel.repo.channelLinks() }
    val requesters = remember(links) { links.map { FocusRequester() } }
    val forgetAll = remember { FocusRequester() }
    // Where focus goes after a removal (the row that took its place), or -1 on opening.
    var focusAt by remember { mutableStateOf(-1) }
    LiveDialog(onDismiss = onDismiss, width = 620.dp) {
        LiveText(stringResource(R.string.sportsui_settings_your_channel_links_heading), size = 20.sp, weight = FontWeight.Bold)
        LiveText(
            stringResource(R.string.sportsui_settings_ok_removes_a_link_its_games_go_back),
            color = NuvioTheme.colors.TextSecondary, size = 13.sp, maxLines = 2
        )
        Spacer(Modifier.height(10.dp))
        if (links.isEmpty()) LiveText(
            stringResource(R.string.sportsui_settings_no_links_yet_on_a_game_hold_ok),
            color = NuvioTheme.colors.TextSecondary, size = 13.sp, maxLines = 3
        )
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            links.forEachIndexed { i, l ->
                if (i == 0 || links[i - 1].kind != l.kind) item(key = "h:" + l.kind.name) {
                    LiveText(
                        stringResource(l.kind.headingRes).uppercase(), color = NuvioTheme.colors.TextSecondary, size = 11.sp, weight = FontWeight.Bold,
                        modifier = Modifier.padding(top = if (i == 0) 0.dp else 10.dp, bottom = 4.dp)
                    )
                }
                item(key = l.kind.name + ":" + l.key) {
                    LiveFocusRow(
                        modifier = Modifier.focusRequester(requesters[i]).fillMaxWidth(),
                        onClick = {
                            viewModel.repo.removeLink(l)
                            LiveTvNotice.show(com.nuvio.tv.livetv.sports.sportsText(R.string.sportsui_settings_notice_removed, l.label))
                            focusAt = i
                        }
                    ) { focused ->
                        LiveText(l.label, color = focusedTextColor(focused), size = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        LiveText(
                            l.channelName ?: stringResource(R.string.sportsui_sx_channel_gone),
                            color = if (focused) focusedTextColor(true) else NuvioTheme.colors.TextSecondary, size = 12.sp, maxLines = 1
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        MenuItem(stringResource(R.string.sportsui_sx_forget_all), Modifier.focusRequester(forgetAll)) { onForgetAll() }
    }
    LaunchedEffect(links) {
        delay(80)
        val target = when {
            links.isEmpty() -> forgetAll
            focusAt < 0 -> requesters.first()
            else -> requesters[focusAt.coerceAtMost(links.size - 1)]
        }
        runCatching { target.requestFocus() }
    }
}

private fun SportsAutoplayMode.titleResource(): Int = when (this) {
    SportsAutoplayMode.OFF -> R.string.iptv_sports_autoplay_off
    SportsAutoplayMode.IMMEDIATE -> R.string.iptv_sports_autoplay_immediate
    SportsAutoplayMode.CHECK -> R.string.iptv_sports_autoplay_check
}
