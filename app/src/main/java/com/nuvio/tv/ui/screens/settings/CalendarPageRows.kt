package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.R
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch
import com.nuvio.tv.livetv.calendar.refresh

/** The Calendar's settings: a TV has them on the page's own panel (SideMenuPageSettings.kt), a phone in Settings. [first]: on the first row. */
@Composable
internal fun CalendarSettingsGroups(first: Modifier = Modifier) = Column(verticalArrangement = Arrangement.spacedBy(settingsGroupGap())) {
    val context = LocalContext.current
    val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, CalendarEntryPoint::class.java) }
    val prefs = remember { entry.liveTvPreferences() }
    val calendar = remember { entry.liveCalendarRepository() }
    val s by prefs.settings.collectAsStateWithLifecycle(initialValue = LiveTvSettings())
    val follows by calendar.follows.collectAsStateWithLifecycle()
    val hiddenShows by calendar.hiddenShows.collectAsStateWithLifecycle()
    val state by calendar.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(t: (LiveTvSettings) -> LiveTvSettings) = scope.launch { prefs.updateSettings(t) }
    val lookingUpAgainNotice = stringResource(R.string.iptv_settings_looking_up_your_shows_again)
    val countries = listOf(
        "US" to R.string.collections_editor_country_us, "CA" to R.string.iptv_settings_country_ca, "GB" to R.string.collections_editor_country_uk, "IE" to R.string.iptv_settings_country_ie, "AU" to R.string.iptv_settings_country_au,
        "NZ" to R.string.iptv_settings_country_nz, "DE" to R.string.iptv_settings_country_de, "FR" to R.string.iptv_settings_country_fr, "ES" to R.string.iptv_settings_country_es, "IT" to R.string.iptv_settings_country_it, "NL" to R.string.iptv_settings_country_nl,
        "BE" to R.string.iptv_settings_country_be, "SE" to R.string.iptv_settings_country_se, "NO" to R.string.iptv_settings_country_no, "DK" to R.string.iptv_settings_country_dk, "FI" to R.string.iptv_settings_country_fi, "BR" to R.string.iptv_settings_country_br,
        "MX" to R.string.iptv_settings_country_mx, "AR" to R.string.iptv_settings_country_ar, "IN" to R.string.iptv_settings_india, "JP" to R.string.iptv_settings_country_jp, "KR" to R.string.iptv_settings_country_kr, "ZA" to R.string.iptv_settings_country_za
    )
    SettingsGroupCard(title = stringResource(R.string.iptv_side_menu_the_calendar)) {
        PageChoice(
            label = stringResource(R.string.iptv_side_menu_opens_in),
            description = stringResource(R.string.iptv_side_menu_the_list_by_day_a_week_or_a),
            options = listOf("LIST", "WEEK", "MONTH"),
            selected = s.calendarView,
            optionLabel = { stringResource(when (it) { "MONTH" -> R.string.calendar_view_month; "WEEK" -> R.string.iptv_calendar_view_week; else -> R.string.calendar_view_agenda }) },
            onSelect = { v -> update { it.copy(calendarView = v) } },
            modifier = first
        )
        PageChoice(
            label = stringResource(R.string.iptv_side_menu_picking_an_episode_in_your_guide),
            description = stringResource(R.string.iptv_side_menu_ok_on_an_episode_that_s_in_your),
            options = listOf("LIVE", "PAGE"),
            selected = if (s.calendarOkAction == "PAGE") "PAGE" else "LIVE",
            optionLabel = { stringResource(if (it == "PAGE") R.string.iptv_calendar_show_page else R.string.iptv_calendar_live_tv_options) },
            onSelect = { v -> update { it.copy(calendarOkAction = v) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_calendar_unwatched_only),
            stringResource(R.string.setting_about_unwatched),
            s.calendarHideWatched,
            { update { it.copy(calendarHideWatched = !it.calendarHideWatched) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_hide_spoilers),
            stringResource(R.string.iptv_settings_hide_spoilers_subtitle),
            s.calendarHideSpoilers,
            { update { it.copy(calendarHideSpoilers = !it.calendarHideSpoilers) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_games_for_teams_you_follow),
            stringResource(R.string.iptv_settings_games_for_teams_you_follow_subtitle),
            s.calendarSports,
            { update { it.copy(calendarSports = !it.calendarSports) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_airing_today_leave_out_news),
            stringResource(R.string.iptv_settings_also_sports_and_panel_shows),
            s.calendarSkipNewsTalk,
            { update { it.copy(calendarSkipNewsTalk = !it.calendarSkipNewsTalk) } }
        )
    }
    SettingsGroupCard(title = stringResource(R.string.iptv_side_menu_on_home)) {
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_new_episode_cards),
            stringResource(R.string.iptv_settings_new_episode_cards_subtitle),
            s.calendarNewEpisodeCards,
            { update { it.copy(calendarNewEpisodeCards = !it.calendarNewEpisodeCards) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_your_shows_in_upcoming_row),
            stringResource(R.string.iptv_settings_your_shows_in_upcoming_row_subtitle),
            s.calendarUpcomingRow,
            { update { it.copy(calendarUpcomingRow = !it.calendarUpcomingRow) } }
        )
    }
    SettingsGroupCard(title = stringResource(R.string.settings_group_shows_channels)) {
        var pickingCountry by remember { mutableStateOf(false) }
        SettingsActionRow(
            title = stringResource(R.string.iptv_settings_your_country),
            subtitle = stringResource(R.string.iptv_settings_your_country_subtitle),
            value = countries.firstOrNull { it.first == s.calendarCountry }?.let { stringResource(it.second) } ?: s.calendarCountry,
            onClick = { pickingCountry = true }
        )
        if (pickingCountry) SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_settings_your_country),
            options = countries.map { SettingsPickerOption(it.first, stringResource(it.second)) },
            selectedValue = s.calendarCountry,
            onOptionSelected = { v -> update { it.copy(calendarCountry = v) }; pickingCountry = false },
            onDismiss = { pickingCountry = false }
        )
        var savedOpen by remember { mutableStateOf(false) }
        SettingsActionRow(
            title = stringResource(R.string.iptv_side_menu_saved_channels),
            subtitle = stringResource(R.string.iptv_side_menu_channels_you_told_the_calendar_to_use_for),
            onClick = { savedOpen = true }
        )
        if (savedOpen) com.nuvio.tv.livetv.calendar.CalendarSavedChannelsDialog(onDismiss = { savedOpen = false })
        SettingsActionRow(
            title = stringResource(R.string.iptv_settings_look_up_all_shows_again),
            subtitle = if (state.loading) stringResource(R.string.iptv_settings_looking_up) else
                stringResource(R.string.iptv_settings_shows_on_your_calendar, state.showCount) + " · " +
                    stringResource(if (follows.size == 1) R.string.iptv_settings_bell_rung else R.string.iptv_settings_bells_rung, follows.size) +
                    if (hiddenShows.isNotEmpty()) " · " + stringResource(R.string.iptv_settings_hidden_count, hiddenShows.size) else "",
            end = RowEnd.NOTHING,
            onClick = {
                calendar.refresh(force = true)
                LiveTvNotice.show(lookingUpAgainNotice)
            }
        )
    }
}
