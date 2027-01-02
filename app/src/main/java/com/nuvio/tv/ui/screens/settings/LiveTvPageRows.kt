package com.nuvio.tv.ui.screens.settings

import android.content.Context
import androidx.compose.runtime.Composable
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.components.LocalNarrowMenu
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.OpenGroup
import com.nuvio.tv.livetv.model.PanelRowLists
import com.nuvio.tv.livetv.model.ZapMode
import com.nuvio.tv.livetv.modern.modernNext
import com.nuvio.tv.livetv.modern.modernOptionLabel
import com.nuvio.tv.livetv.ondemand.VodSort
import com.nuvio.tv.livetv.ondemand.VodSortPicker
import com.nuvio.tv.livetv.ondemand.vodSortLabelResource
import com.nuvio.tv.livetv.ui.BarPart
import com.nuvio.tv.livetv.ui.GuideBackdrops
import com.nuvio.tv.livetv.ui.GuideInfoPart

/*
 * Rows of Live TV and Recordings that a TV has on the pages' own panels (SideMenuPageSettings.kt) and a phone in
 * Settings (LiveTvSettingsContent.kt).
 */

/** How the guide looks: its size, the top of it, the channel rows. */
@Composable
internal fun LiveTvGuideLayoutRows(s: LiveTvSettings, update: ((LiveTvSettings) -> LiveTvSettings) -> Unit, first: Modifier = Modifier) {
    val context = LocalContext.current
    SettingsPart(R.string.iptv_settings_look) {
        PageChoice(
            label = stringResource(R.string.iptv_settings_modern_size),
            description = stringResource(R.string.iptv_settings_modern_size_summary),
            options = listOf("compact", "default", "large", "xlarge"),
            selected = s.modernSize,
            optionLabel = { modernOptionLabel(context, it) },
            onSelect = { v -> update { it.copy(modernSize = v) } },
            modifier = first
        )
        PageChoice(
            label = stringResource(R.string.iptv_settings_guide_sports_background),
            description = stringResource(R.string.iptv_settings_the_backdrop_behind_the_tv_guide_and_the),
            options = GuideBackdrops.all.map { it.first },
            selected = GuideBackdrops.normalize(s.guideBackdrop),
            optionLabel = { guideBackdropLabel(context, it) },
            onSelect = { v -> update { it.copy(guideBackdrop = v) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_24_hour_clock),
            stringResource(R.string.iptv_settings_times_like_20_30_instead_of_8_30),
            s.use24HourClock,
            { update { it.copy(use24HourClock = !it.use24HourClock) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_modern_flags),
            stringResource(R.string.iptv_settings_modern_flags_summary),
            s.modernFlags,
            { update { it.copy(modernFlags = !it.modernFlags) } }
        )
    }
    SettingsPart(R.string.iptv_settings_top_of_the_guide) {
        if (!LocalInPopOut.current) LiveTvInfoPanelRows(s, update)
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_show_preview_window),
            stringResource(R.string.iptv_settings_the_small_video_of_the_highlighted_channel_in),
            s.showPreview,
            { update { it.copy(showPreview = !it.showPreview) } }
        )
        SettingsUnder(stringResource(R.string.iptv_settings_show_preview_window), shown = s.showPreview) {
            SettingsToggleRow(
                stringResource(R.string.iptv_settings_play_last_channel_in_the_preview),
                stringResource(R.string.iptv_settings_opening_live_tv_starts_the_channel_you_watched),
                s.resumeLastInPreview,
                { update { it.copy(resumeLastInPreview = !it.resumeLastInPreview) } }
            )
        }
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_show_posters),
            stringResource(R.string.iptv_settings_posters_for_what_s_on_from_your_addons),
            s.showPosters,
            { update { it.copy(showPosters = !it.showPosters) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_smaller_info_panel_preview),
            stringResource(R.string.iptv_settings_shrinks_the_top_of_the_guide_to_about),
            s.smallHeader,
            { update { it.copy(smallHeader = !it.smallHeader) } }
        )
    }
    SettingsPart(R.string.iptv_settings_channel_rows) {
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_show_channel_logos),
            stringResource(R.string.iptv_settings_the_logo_in_front_of_each_channel_name),
            s.showChannelLogos,
            { update { it.copy(showChannelLogos = !it.showChannelLogos) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_show_channel_names),
            stringResource(R.string.iptv_settings_off_just_numbers_and_logos_which_leaves_more),
            s.showChannelNames,
            { update { it.copy(showChannelNames = !it.showChannelNames) } }
        )
        SettingsUnder(stringResource(R.string.iptv_settings_show_channel_names), shown = s.showChannelNames) {
            SettingsToggleRow(
                stringResource(R.string.iptv_settings_detailed_guide_rows),
                stringResource(R.string.iptv_settings_detailed_guide_rows_desc),
                s.detailedGuideRows,
                { update { it.copy(detailedGuideRows = !it.detailedGuideRows) } }
            )
            SettingsUnder(stringResource(R.string.iptv_settings_detailed_guide_rows), shown = !s.detailedGuideRows, whileOn = false) {
                SettingsToggleRow(
                    stringResource(R.string.iptv_settings_two_line_channel_names),
                    stringResource(R.string.iptv_settings_two_line_channel_names_desc),
                    s.twoLineChannelNames,
                    { update { it.copy(twoLineChannelNames = !it.twoLineChannelNames) } }
                )
            }
        }
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_show_channel_numbers),
            stringResource(R.string.iptv_settings_the_number_in_front_of_each_channel),
            s.showChannelNumbers,
            { update { it.copy(showChannelNumbers = !it.showChannelNumbers) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_quality_badges),
            stringResource(R.string.iptv_settings_4k_fhd_hd_or_sd_next_to_channels),
            s.showQualityBadges,
            { update { it.copy(showQualityBadges = !it.showQualityBadges) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_outline_the_playing_channel),
            stringResource(R.string.iptv_settings_a_red_outline_around_the_channel_you_re),
            s.markPlayingChannel,
            { update { it.copy(markPlayingChannel = !it.markPlayingChannel) } }
        )
    }
    SettingsPart(R.string.settings_group_guide_shows) {
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_show_times_in_the_guide),
            stringResource(R.string.iptv_settings_each_show_s_start_and_end_time_under),
            s.showProgramTimes,
            { update { it.copy(showProgramTimes = !it.showProgramTimes) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_show_episode_numbers),
            stringResource(R.string.iptv_settings_episode_numbers_like_s2_e5_after_show_titles),
            s.showEpisodeNumbers,
            { update { it.copy(showEpisodeNumbers = !it.showEpisodeNumbers) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_show_the_now_line),
            stringResource(R.string.iptv_settings_the_line_that_marks_the_current_time_across),
            s.showNowLine,
            { update { it.copy(showNowLine = !it.showNowLine) } }
        )
    }
}

private enum class WatchingPick { OPEN_GROUP, ZAP, BANNER }

/** The panel at the top of the guide, and what stands in it. In the side menu's settings they have a page of their own. */
@Composable
internal fun LiveTvInfoPanelRows(s: LiveTvSettings, update: ((LiveTvSettings) -> LiveTvSettings) -> Unit, first: Modifier = Modifier) {
    SettingsToggleRow(
        stringResource(R.string.iptv_settings_show_info_panel),
        stringResource(R.string.iptv_settings_the_panel_with_the_highlighted_show_s_poster),
        s.showProgramDetails,
        { update { it.copy(showProgramDetails = !it.showProgramDetails) } },
        modifier = first
    )
    SettingsUnder(stringResource(R.string.iptv_settings_show_info_panel), shown = s.showProgramDetails) {
        val hidden = BarPart.parse(s.guideInfoHidden)
        @Composable
        fun part(title: Int, about: Int, part: String) = SettingsToggleRow(stringResource(title), stringResource(about), part !in hidden, {
            update {
                val cur = BarPart.parse(it.guideInfoHidden)
                it.copy(guideInfoHidden = BarPart.join(if (part in cur) cur - part else cur + part))
            }
        })
        part(R.string.iptv_settings_show_channel_name_logo, R.string.iptv_settings_the_channel_line_at_the_top_of_the, GuideInfoPart.CHANNEL)
        part(R.string.iptv_settings_show_live_catch_up_tags, R.string.iptv_settings_the_small_tags_beside_the_channel_name, GuideInfoPart.TAGS)
        part(R.string.iptv_settings_show_title, R.string.iptv_settings_the_big_show_title, GuideInfoPart.TITLE)
        part(R.string.iptv_settings_show_start_end_time, R.string.iptv_settings_like_8_00_pm_9_00_pm, GuideInfoPart.TIME)
        part(R.string.iptv_settings_show_time_left, R.string.iptv_settings_like_25_min_left, GuideInfoPart.LEFT)
        part(R.string.iptv_settings_show_category, R.string.iptv_settings_like_drama_or_sports, GuideInfoPart.CATEGORY)
        part(R.string.iptv_settings_show_progress_bar, R.string.iptv_settings_how_far_into_the_show_you_are, GuideInfoPart.PROGRESS)
        part(R.string.iptv_settings_show_description, R.string.iptv_settings_the_text_about_the_show, GuideInfoPart.DESCRIPTION)
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_show_playlist_name_in_info_panel),
            stringResource(R.string.iptv_settings_which_playlist_the_highlighted_channel_comes_from),
            s.showPlaylistInInfo,
            { update { it.copy(showPlaylistInInfo = !it.showPlaylistInInfo) } }
        )
    }
}

/**
 * Opening Live TV, its video on Home and changing channels. [onQuickChannels] and [onChannelOrder]: these two have
 * dialogs of their own in Live TV's settings; null leaves them out.
 */
@Composable
internal fun LiveTvWatchingRows(
    s: LiveTvSettings,
    update: ((LiveTvSettings) -> LiveTvSettings) -> Unit,
    onQuickChannels: (() -> Unit)? = null,
    onChannelOrder: (() -> Unit)? = null,
    /** On the first row. */
    first: Modifier = Modifier
) {
    val context = LocalContext.current
    var picking by remember { mutableStateOf<WatchingPick?>(null) }
    val close = { picking = null }
    SettingsPart(R.string.iptv_settings_opening_live_tv) {
        // Which tab (Guide or Channels) Live TV opens on.
        PageChoice(
            label = stringResource(R.string.mui_set_open_tab),
            description = stringResource(R.string.mui_set_open_tab_summary),
            options = listOf("guide", "channels", "last"),
            selected = s.openLiveTvTab,
            optionLabel = { stringResource(when (it) { "channels" -> R.string.mui_channels; "last" -> R.string.mui_set_open_tab_last; else -> R.string.mui_guide }) },
            onSelect = { v -> update { it.copy(openLiveTvTab = v) } },
            modifier = first
        )
        SettingsActionRow(
            title = stringResource(R.string.iptv_settings_open_live_tv_on),
            subtitle = stringResource(R.string.iptv_settings_open_live_tv_on_summary),
            value = openGroupLabel(context, s.openGroup),
            onClick = { picking = WatchingPick.OPEN_GROUP }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_start_in_full_screen),
            stringResource(R.string.iptv_settings_the_first_time_you_open_live_tv_after),
            s.autoPlayLastChannel,
            { update { it.copy(autoPlayLastChannel = !it.autoPlayLastChannel) } }
        )
    }
    SettingsPart(R.string.settings_group_in_guide) {
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_simple_live_tv),
            stringResource(R.string.iptv_settings_simple_live_tv_description),
            s.simpleLiveTv,
            { update { it.copy(simpleLiveTv = !it.simpleLiveTv) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_ok_opens_full_screen),
            stringResource(R.string.iptv_settings_ok_on_a_show_goes_straight_to_full),
            s.openFullscreenOnSelect,
            { update { it.copy(openFullscreenOnSelect = !it.openFullscreenOnSelect) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_land_on_channel_names_like_a_cable_box),
            stringResource(R.string.iptv_settings_picking_a_group_lands_on_the_channel_names),
            s.browseByChannelName,
            { update { it.copy(browseByChannelName = !it.browseByChannelName) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_groups_on_hold_left),
            stringResource(R.string.iptv_settings_groups_on_hold_left_hint),
            s.groupsOnHoldLeft,
            { update { it.copy(groupsOnHoldLeft = !it.groupsOnHoldLeft) } }
        )
    }
    SettingsPart(R.string.settings_group_changing_channels) {
        SettingsActionRow(
            title = stringResource(R.string.iptv_settings_channel_up_down_moves_within),
            subtitle = stringResource(R.string.iptv_settings_which_channels_up_and_down_or_ch_and),
            value = if (s.zapMode == ZapMode.GROUP) stringResource(R.string.iptv_settings_current_group) else stringResource(R.string.iptv_settings_all_channels),
            onClick = { picking = WatchingPick.ZAP }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_channel_surfing_browse_before_switching),
            stringResource(R.string.iptv_settings_up_down_and_ch_ch_show_what_s),
            s.channelSurf,
            { update { it.copy(channelSurf = !it.channelSurf) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_reverse_channel_up_down),
            stringResource(R.string.iptv_settings_up_goes_to_the_previous_channel_instead_of),
            s.reverseZap,
            { update { it.copy(reverseZap = !it.reverseZap) } }
        )
        if (onQuickChannels != null) SettingsActionRow(
            title = stringResource(R.string.iptv_settings_quick_channels),
            subtitle = stringResource(R.string.iptv_settings_shortcuts_under_the_play_bar_press_ok_while),
            value = if (!PanelRowLists.shown(s)) stringResource(R.string.playback_afr_off) else {
                val n = PanelRowLists.parse(s).count { it.on }
                if (n == 1) stringResource(R.string.iptv_settings_1_list) else stringResource(R.string.iptv_settings_1_s_lists, n)
            },
            onClick = onQuickChannels
        )
        if (onChannelOrder != null) SettingsActionRow(
            title = stringResource(R.string.iptv_backup_order_title),
            subtitle = stringResource(R.string.iptv_backup_order_row_subtitle),
            value = backupGroupByLabel(s),
            onClick = onChannelOrder
        )
    }
    SettingsPart(R.string.settings_group_lists_over) {
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_overlay_mode),
            stringResource(R.string.iptv_settings_left_while_watching_shows_channels_and_schedules_over),
            s.overlayMode,
            { update { it.copy(overlayMode = !it.overlayMode) } }
        )
        SettingsUnder(stringResource(R.string.iptv_settings_overlay_mode), shown = s.overlayMode) {
            SettingsToggleRow(
                stringResource(R.string.iptv_settings_overlay_show_schedule_and_details_beside_the_list),
                stringResource(R.string.iptv_settings_the_highlighted_channel_s_upcoming_shows_and_what),
                s.overlayShowDetails,
                { update { it.copy(overlayShowDetails = !it.overlayShowDetails) } }
            )
        }
        // Shown either way: it also covers the Backups lists and the Multiview picker.
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_overlay_keep_list_open_when_changing_channel),
            stringResource(R.string.iptv_settings_ok_on_another_channel_switches_to_it_and),
            s.overlayKeepOpen,
            { update { it.copy(overlayKeepOpen = !it.overlayKeepOpen) } }
        )
    }
    SettingsPart(R.string.settings_group_info_bar) {
        PageChoice(
            label = stringResource(R.string.iptv_settings_modern_full_bar),
            description = stringResource(R.string.iptv_settings_modern_full_bar_summary),
            options = listOf("fade", "panel"),
            selected = if (s.modernFullBar == "full") "fade" else s.modernFullBar,
            optionLabel = { modernOptionLabel(context, it) },
            onSelect = { v -> update { it.copy(modernFullBar = v) } }
        )
        PageChoice(
            label = stringResource(R.string.iptv_settings_play_bar_background),
            description = stringResource(R.string.iptv_settings_how_dark_the_play_bar_is_standard_or),
            options = listOf("standard", "darker", "solid"),
            selected = s.panelBackground,
            optionLabel = { stringResource(when (it) { "darker" -> R.string.iptv_settings_standard; "solid" -> R.string.iptv_settings_darkest; else -> R.string.iptv_settings_lightest }) },
            onSelect = { v -> update { it.copy(panelBackground = v) } }
        )
        SettingsActionRow(
            title = stringResource(R.string.iptv_settings_info_bar_stays_for),
            subtitle = stringResource(R.string.iptv_settings_how_long_the_show_info_stays_on_screen),
            value = stringResource(R.string.iptv_settings_1_s_seconds, s.infoBannerSeconds),
            onClick = { picking = WatchingPick.BANNER }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_frame_rate_on_the_info_bar),
            stringResource(R.string.iptv_settings_shows_how_smooth_the_channel_is_25_30),
            s.showFrameRate,
            { update { it.copy(showFrameRate = !it.showFrameRate) } }
        )
    }
    SettingsPart(R.string.home_live_heading) {
        SettingsToggleRow(
            stringResource(R.string.home_live_keep),
            stringResource(R.string.home_live_keep_hint),
            s.keepLiveOnHome,
            { update { it.copy(keepLiveOnHome = !it.keepLiveOnHome) } }
        )
        SettingsToggleRow(
            stringResource(R.string.home_live_rows),
            stringResource(R.string.home_live_rows_hint),
            s.previewHomeChannels,
            { update { it.copy(previewHomeChannels = !it.previewHomeChannels) } }
        )
        // Of whichever of the two is on.
        SettingsUnder(stringResource(R.string.home_live_keep) + " / " + stringResource(R.string.home_live_rows), shown = s.keepLiveOnHome || s.previewHomeChannels) {
            SettingsToggleRow(
                stringResource(R.string.home_live_mute),
                stringResource(R.string.home_live_mute_hint),
                s.muteHomePreview,
                { update { it.copy(muteHomePreview = !it.muteHomePreview) } }
            )
            PageChoice(
                label = stringResource(R.string.home_live_timeout),
                description = stringResource(R.string.home_live_timeout_hint),
                options = listOf(0, 5, 15, 30, 60),
                selected = s.homePreviewMinutes,
                optionLabel = { if (it > 0) stringResource(R.string.iptv_gear_sleep_minutes, it) else stringResource(R.string.home_live_never) },
                onSelect = { v -> update { it.copy(homePreviewMinutes = v) } }
            )
        }
    }
    when (picking) {
        WatchingPick.OPEN_GROUP -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_settings_open_live_tv_on),
            options = listOf(
                SettingsPickerOption(OpenGroup.LAST, openGroupLabel(context, OpenGroup.LAST), stringResource(R.string.iptv_settings_open_group_last_desc)),
                SettingsPickerOption(OpenGroup.FAVORITES, openGroupLabel(context, OpenGroup.FAVORITES), stringResource(R.string.iptv_settings_open_group_favorites_desc)),
                SettingsPickerOption(OpenGroup.DEFAULT, openGroupLabel(context, OpenGroup.DEFAULT), stringResource(R.string.iptv_settings_open_group_default_desc))
            ),
            selectedValue = s.openGroup,
            onOptionSelected = { v -> update { it.copy(openGroup = v, rememberLastGroup = v == OpenGroup.LAST) }; close() },
            onDismiss = close
        )
        WatchingPick.ZAP -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_settings_channel_up_down_switches_within),
            options = listOf(
                SettingsPickerOption(ZapMode.GROUP, stringResource(R.string.iptv_settings_current_group)),
                SettingsPickerOption(ZapMode.ALL, stringResource(R.string.iptv_settings_all_channels))
            ),
            selectedValue = s.zapMode,
            onOptionSelected = { v -> update { it.copy(zapMode = v) }; close() },
            onDismiss = close
        )
        WatchingPick.BANNER -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.iptv_settings_info_banner_duration),
            options = BANNER_SECONDS.map { SettingsPickerOption(it, pluralStringResource(R.plurals.iptv_settings_seconds, it, it)) },
            selectedValue = s.infoBannerSeconds,
            onOptionSelected = { v -> update { it.copy(infoBannerSeconds = v) }; close() },
            onDismiss = close
        )
        null -> Unit
    }
}

private fun openGroupLabel(context: Context, group: OpenGroup): String = when (group) {
    OpenGroup.LAST -> context.getString(R.string.iptv_settings_open_group_last)
    OpenGroup.FAVORITES -> context.getString(R.string.iptv_settings_favorites)
    OpenGroup.DEFAULT -> context.getString(R.string.iptv_settings_open_group_default)
}

/** Ads in recordings, their extra time at both ends, and what is kept. Where they are saved is in Live TV's settings. */
@Composable
internal fun LiveTvRecordingRows(s: LiveTvSettings, update: ((LiveTvSettings) -> LiveTvSettings) -> Unit, first: Modifier = Modifier) {
    val context = LocalContext.current
    var early by remember { mutableStateOf(false) }
    var late by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }
    var pickingOptimization by remember { mutableStateOf(false) }
    var pickingKeepDays by remember { mutableStateOf(false) }
    fun keepDaysLabel(days: Int) =
        if (days <= 0) context.getString(R.string.iptv_settings_never)
        else context.getString(R.string.iptv_settings_recording_keep_days_n, days)
    SettingsPart(R.string.settings_group_recording_times) {
        SettingsActionRow(
            title = stringResource(R.string.iptv_settings_start_recording_early),
            subtitle = stringResource(R.string.iptv_settings_starts_this_long_before_the_show_in_case),
            value = padLabel(context, s.recordPreMinutes),
            onClick = { early = true },
            modifier = first
        )
        SettingsActionRow(
            title = stringResource(R.string.iptv_settings_keep_recording_after),
            subtitle = stringResource(R.string.iptv_settings_keeps_going_this_long_after_the_show_in),
            value = padLabel(context, s.recordPostMinutes),
            onClick = { late = true }
        )
    }
    SettingsPart(R.string.settings_group_commercials) {
        SettingsToggleRow(
            stringResource(R.string.iptv_dvr_detect),
            stringResource(R.string.iptv_dvr_detect_summary),
            s.detectCommercials,
            { update { it.copy(detectCommercials = !it.detectCommercials,
                showCommercialSkip = it.showCommercialSkip || !it.detectCommercials) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_skip_commercials),
            stringResource(R.string.iptv_settings_skip_commercials_summary),
            s.showCommercialSkip,
            { update { it.copy(showCommercialSkip = !it.showCommercialSkip) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_dvr_auto_skip),
            stringResource(R.string.iptv_dvr_auto_skip_summary),
            s.autoSkipCommercials,
            { update { it.copy(autoSkipCommercials = !it.autoSkipCommercials,
                detectCommercials = it.detectCommercials || !it.autoSkipCommercials) } }
        )
    }
    SettingsPart(R.string.settings_group_storage) {
        SettingsActionRow(
            title = stringResource(R.string.iptv_settings_when_storage_runs_low),
            subtitle = if (s.recordingSpaceRule == "DELETE_OLDEST") stringResource(R.string.iptv_settings_the_oldest_recordings_on_that_drive_are_deleted)
            else stringResource(R.string.iptv_settings_recording_stops_nothing_is_deleted),
            value = if (s.recordingSpaceRule == "DELETE_OLDEST") stringResource(R.string.iptv_settings_delete_oldest) else stringResource(R.string.iptv_settings_stop_recording),
            onClick = {
                if (s.recordingSpaceRule == "DELETE_OLDEST") update { it.copy(recordingSpaceRule = "STOP") }
                else confirmingDelete = true
            }
        )
        SettingsActionRow(
            title = stringResource(R.string.iptv_settings_delete_recordings_after),
            subtitle = if (s.recordingKeepDays > 0) stringResource(R.string.iptv_settings_delete_recordings_after_on)
            else stringResource(R.string.iptv_settings_delete_recordings_after_off),
            value = keepDaysLabel(s.recordingKeepDays),
            onClick = { pickingKeepDays = true }
        )
        SettingsActionRow(
            title = stringResource(R.string.iptv_recording_optimization),
            subtitle = stringResource(R.string.iptv_recording_optimization_note),
            value = if (s.recordingOptimization == "HEVC") "HEVC" else stringResource(R.string.iptv_recording_optimization_off),
            onClick = { pickingOptimization = true }
        )
    }
    if (pickingOptimization) SettingsSingleChoiceDialog(
        title = stringResource(R.string.iptv_recording_optimization),
        options = listOf(SettingsPickerOption("OFF", stringResource(R.string.iptv_recording_optimization_off)), SettingsPickerOption("HEVC", "HEVC")),
        selectedValue = s.recordingOptimization,
        onOptionSelected = { mode -> pickingOptimization = false; update { it.copy(recordingOptimization = mode) } },
        onDismiss = { pickingOptimization = false },
        subtitle = stringResource(R.string.iptv_recording_optimization_note)
    )
    if (pickingKeepDays) SettingsSingleChoiceDialog(
        title = stringResource(R.string.iptv_settings_delete_recordings_after),
        options = listOf(0, 3, 5, 7, 10, 14, 30).map { SettingsPickerOption(it, keepDaysLabel(it)) },
        selectedValue = s.recordingKeepDays,
        onOptionSelected = { days ->
            pickingKeepDays = false
            update { it.copy(recordingKeepDays = days) }
        },
        onDismiss = { pickingKeepDays = false },
        subtitle = stringResource(R.string.iptv_settings_delete_recordings_after_note)
    )
    if (early) RecordEarlyPicker(s, update) { early = false }
    if (late) RecordLatePicker(s, update) { late = false }
    if (confirmingDelete) ConfirmDeleteDialog(
        title = stringResource(R.string.iptv_settings_delete_old_recordings),
        message = stringResource(R.string.iptv_settings_when_space_runs_low_the_oldest_recordings_on),
        onDismiss = { confirmingDelete = false },
        onConfirm = { update { it.copy(recordingSpaceRule = "DELETE_OLDEST") }; confirmingDelete = false },
        confirmLabel = stringResource(R.string.iptv_settings_turn_on)
    )
}

/** How On Demand lists its titles and plays them. */
@Composable
internal fun LiveTvBrowsingRows(
    s: LiveTvSettings, update: ((LiveTvSettings) -> LiveTvSettings) -> Unit, first: Modifier = Modifier, more: @Composable () -> Unit = {}
) {
    if (movedToPage()) return
    var pickingSort by remember { mutableStateOf(false) }
    val defaultSort = VodSort.parse(s.vodDefaultSort)?.first
        ?: VodSort.DEFAULT
    SettingsPart(R.string.iptv_settings_browsing) {
        SettingsActionRow(
            title = stringResource(R.string.iptv_settings_default_sort_order),
            subtitle = stringResource(R.string.iptv_settings_how_each_group_is_sorted_unless_you_pick),
            value = stringResource(vodSortLabelResource(defaultSort)),
            onClick = { pickingSort = true },
            modifier = first
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_use_posters_from_my_addons),
            stringResource(R.string.iptv_settings_your_addons_posters_where_they_have_the_title),
            s.onDemandAddonPosters,
            { update { it.copy(onDemandAddonPosters = !it.onDemandAddonPosters) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_merge_duplicates),
            stringResource(R.string.iptv_settings_shows_each_movie_or_series_once_even_when),
            s.vodMergeDuplicates,
            { update { it.copy(vodMergeDuplicates = !it.vodMergeDuplicates) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_hide_non_english_titles),
            stringResource(R.string.iptv_settings_hide_non_english_titles_sub),
            s.vodHideNonEnglish,
            { update { it.copy(vodHideNonEnglish = !it.vodHideNonEnglish) } }
        )
        SettingsToggleRow(
            stringResource(R.string.iptv_settings_play_straight_from_my_provider),
            stringResource(R.string.iptv_settings_play_on_a_title_opened_from_on_demand),
            s.onDemandPlayDirect,
            { update { it.copy(onDemandPlayDirect = !it.onDemandPlayDirect) } }
        )
        more()
    }
    if (pickingSort) VodSortPicker(
        title = stringResource(R.string.iptv_settings_default_sort_order),
        current = defaultSort,
        onPick = { picked ->
            pickingSort = false
            val p = picked ?: VodSort.DEFAULT
            update { it.copy(vodDefaultSort = VodSort.encode(p)) }
        },
        onDismiss = { pickingSort = false }
    )
}
