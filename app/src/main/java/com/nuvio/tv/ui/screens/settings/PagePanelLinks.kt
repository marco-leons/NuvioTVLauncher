package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.launcher.PopOutPart
import com.nuvio.tv.launcher.SidebarPageMenuRequest
import com.nuvio.tv.livetv.calendar.SideMenuPages

/*
 * On a TV, what a page's own panel sets (SideMenuPageSettings.kt) is only there: Settings leaves those rows out
 * ([rowOnPage]) and has a link to the page with its panel open instead ([PagePanelLinks]). A phone has no such panel,
 * so its Settings keep every row.
 */

/**
 * A page's panel (or a PopOutPart), as Settings links to it: the names in Settings of what it has ([rows]).
 */
internal class PagePanel(val page: String, val category: SettingsCategory, val rows: List<Int>)

internal val PAGE_PANELS = listOf(
    PagePanel(
        SideMenuPages.HOME, SettingsCategory.LAYOUT,
        rows = listOf(
            R.string.edit_home_title, R.string.collections_card_title, R.string.layout_fullscreen_hero_backdrop, R.string.layout_show_hero,
            R.string.layout_poster_labels, R.string.layout_overall_ratings, R.string.layout_hide_unreleased,
            R.string.layout_hero_landing, R.string.layout_hero_landing_centred_row, R.string.layout_classic_focus_gradient,
            R.string.layout_addon_name, R.string.layout_catalog_type, R.string.layout_hero_description_auto_scroll, R.string.layout_hero_catalogs,
            R.string.layout_cw_enabled, R.string.layout_use_episode_thumbnails_cw, R.string.layout_use_episode_thumbnails_calendar,
            R.string.layout_blur_cw_next_up, R.string.layout_blur_calendar, R.string.layout_next_up_furthest_episode,
            R.string.layout_show_unaired_next_up, R.string.layout_show_premieres_in_cw, R.string.layout_cw_click_action,
            R.string.layout_cw_sort_mode, R.string.layout_expand_poster, R.string.layout_autoplay_trailer, R.string.layout_autoplay_trailer_expanded,
            R.string.layout_trailer_muted, R.string.layout_trailer_continue_in_details, R.string.layout_landscape_posters,
            R.string.layout_always_show_landscape_clearlogo, R.string.layout_show_library_badge, R.string.launcher_settings_interface_size,
            R.string.launcher_settings_text_size, R.string.layout_expand_delay, R.string.layout_card_width, R.string.layout_card_radius,
        )
    ),
    PagePanel(SideMenuPages.SEARCH, SettingsCategory.LIVE_TV, rows = listOf(R.string.iptv_settings_preview_channels_behind_search)),
    PagePanel(SideMenuPages.SEARCH, SettingsCategory.CONTENT_DISCOVERY, rows = listOf(R.string.search_sources_title)),
    PagePanel(PopOutPart.SIDEBAR.id, SettingsCategory.APPEARANCE, rows = listOf(R.string.appearance_settings_theme)),
    PagePanel(
        PopOutPart.NOW_PLAYING.id, SettingsCategory.DEFAULT_LAUNCHER,
        rows = listOf(
            R.string.launcher_settings_now_playing_card, R.string.launcher_settings_resume_after_video, R.string.launcher_settings_now_playing_controls,
            R.string.launcher_settings_sports_scores, R.string.launcher_settings_playing_dots, R.string.launcher_settings_playing_in_menu,
        )
    ),
    PagePanel(
        SideMenuPages.DISCOVER, SettingsCategory.DISCOVER,
        rows = listOf(
            R.string.discover_your_taste, R.string.discover_picks_quick_title, R.string.discover_country_setting, R.string.discover_row_picked,
            R.string.discover_row_because, R.string.discover_ratings_enabled,
            R.string.discover_row_genre, R.string.discover_row_gems, R.string.discover_row_tiles, R.string.discover_row_mixes,
            R.string.discover_leave_out, R.string.discover_leave_out_languages, R.string.discover_ask_enabled, R.string.discover_send_ratings,
            R.string.discover_use_ratings,
        )
    ),
    PagePanel(
        SideMenuPages.APPS, SettingsCategory.DEFAULT_LAUNCHER,
        rows = listOf(
            R.string.launcher_settings_apps_row_shown, R.string.launcher_settings_tile_style, R.string.launcher_settings_menu_tile_style,
            R.string.launcher_settings_app_names, R.string.launcher_settings_row_size, R.string.launcher_settings_row_orientation,
            R.string.launcher_settings_app_background,
            R.string.hidden_apps_title, R.string.launcher_settings_wallpaper, R.string.appearance_icon_pack_row_title,
        )
    ),
    PagePanel(
        SideMenuPages.CALENDAR, SettingsCategory.CALENDAR,
        rows = listOf(
            R.string.iptv_side_menu_picking_an_episode_in_your_guide, R.string.iptv_settings_airing_today_leave_out_news,
            R.string.iptv_settings_new_episode_cards, R.string.iptv_settings_your_shows_in_upcoming_row,
            R.string.iptv_settings_games_for_teams_you_follow, R.string.iptv_settings_hide_spoilers, R.string.iptv_side_menu_opens_in,
            R.string.iptv_side_menu_saved_channels, R.string.iptv_settings_your_country, R.string.iptv_settings_look_up_all_shows_again,
        )
    ),
    PagePanel(
        SideMenuPages.LIVE_TV, SettingsCategory.LIVE_TV,
        rows = listOf(
            R.string.mui_set_open_tab, R.string.iptv_settings_modern_size,
            R.string.iptv_settings_show_preview_window, R.string.iptv_settings_play_last_channel_in_the_preview, R.string.home_live_keep,
            R.string.iptv_settings_modern_full_bar, R.string.iptv_settings_modern_flags, R.string.iptv_settings_smaller_info_panel_preview,
            R.string.iptv_settings_show_posters, R.string.iptv_settings_show_channel_names,
            R.string.iptv_settings_detailed_guide_rows, R.string.iptv_settings_two_line_channel_names, R.string.iptv_settings_show_channel_numbers,
            R.string.iptv_settings_show_channel_logos, R.string.iptv_settings_outline_the_playing_channel,
            R.string.iptv_settings_show_times_in_the_guide, R.string.iptv_settings_show_episode_numbers, R.string.iptv_settings_show_the_now_line,
            R.string.iptv_settings_quality_badges, R.string.iptv_settings_frame_rate_on_the_info_bar, R.string.iptv_settings_guide_sports_background,
            R.string.iptv_settings_24_hour_clock, R.string.iptv_settings_open_live_tv_on, R.string.iptv_settings_start_in_full_screen,
            R.string.home_live_rows, R.string.home_live_mute, R.string.home_live_timeout, R.string.iptv_settings_simple_live_tv,
            R.string.iptv_settings_ok_opens_full_screen, R.string.iptv_settings_land_on_channel_names_like_a_cable_box,
            R.string.iptv_settings_groups_on_hold_left, R.string.iptv_settings_overlay_mode,
            R.string.iptv_settings_overlay_keep_list_open_when_changing_channel,
            R.string.iptv_settings_overlay_show_schedule_and_details_beside_the_list, R.string.iptv_settings_channel_up_down_moves_within,
            R.string.iptv_settings_channel_surfing_browse_before_switching, R.string.iptv_settings_reverse_channel_up_down,
            R.string.iptv_settings_play_bar_background, R.string.iptv_settings_info_bar_stays_for,
        )
    ),
    PagePanel(
        PopOutPart.LIVE_INFO.id, SettingsCategory.LIVE_TV,
        rows = listOf(
            R.string.iptv_settings_show_info_panel, R.string.iptv_settings_show_playlist_name_in_info_panel, R.string.iptv_settings_show_channel_name_logo,
            R.string.iptv_settings_show_live_catch_up_tags, R.string.iptv_settings_show_title, R.string.iptv_settings_show_start_end_time,
            R.string.iptv_settings_show_time_left, R.string.iptv_settings_show_category, R.string.iptv_settings_show_progress_bar,
            R.string.iptv_settings_show_description,
        )
    ),
    PagePanel(
        SideMenuPages.RECORDINGS, SettingsCategory.LIVE_TV,
        rows = listOf(
            R.string.iptv_settings_start_recording_early, R.string.iptv_settings_keep_recording_after, R.string.iptv_settings_skip_commercials,
            R.string.iptv_dvr_auto_skip,
            R.string.iptv_dvr_detect, R.string.iptv_settings_when_storage_runs_low, R.string.iptv_recording_optimization,
            R.string.iptv_settings_delete_recordings_after,
        )
    ),
    PagePanel(
        SideMenuPages.SPORTS, SettingsCategory.SPORTS,
        rows = listOf(
            R.string.sportsui_sx_t_hide_scores, R.string.sportsui_sx_t_only_games_on_my_channels, R.string.iptv_sports_best_channel_first,
            R.string.sportsui_sx_t_video_window_in_sports, R.string.sportsui_sx_t_remind_me_about_my_teams,
            R.string.sportsui_sx_t_scoring_alerts_for_my_teams,
            R.string.sportsui_settings_teams_and_leagues_i_follow, R.string.sportsui_arrange_my_sports, R.string.iptv_sports_your_region,
            R.string.iptv_sports_score_delay, R.string.mui_sports_card_design, R.string.sportsui_sx_t_score_on_the_info_bar,
            R.string.sportsui_sx_t_game_card_on_the_info_panel, R.string.sportsui_sx_t_pinned_scoreboards,
            R.string.sportsui_sx_t_score_pop_ups_while_watching, R.string.iptv_sports_include_hidden_groups, R.string.sportsui_settings_channel_checks, R.string.iptv_sports_autoplay,
            R.string.iptv_sports_autoplay_limit, R.string.sportsui_settings_how_early, R.string.sportsui_sx_t_switch_to_the_game_automatically,
            R.string.iptv_backup_order_title, R.string.sportsui_settings_find_channels_again, R.string.sportsui_settings_channels_from,
            R.string.sportsui_settings_preferred_channel_groups, R.string.sportsui_settings_your_channel_links,
            R.string.sportsui_settings_forget_my_channel_fixes, R.string.sportsui_sx_t_show_highlights, R.string.sportsui_sx_t_show_condensed_games,
        )
    ),
    PagePanel(
        SideMenuPages.ON_DEMAND, SettingsCategory.ON_DEMAND,
        rows = listOf(
            R.string.iptv_settings_default_sort_order, R.string.iptv_settings_merge_duplicates, R.string.iptv_settings_hide_non_english_titles,
            R.string.iptv_settings_play_straight_from_my_provider,
            R.string.iptv_settings_use_posters_from_my_addons, R.string.iptv_settings_update_movies_series_now,
        )
    ),
    PagePanel( // Its account stays in Settings too: signing in is there
        SideMenuPages.YOUTUBE, SettingsCategory.YOUTUBE,
        rows = listOf(
            R.string.nutube_settings_thumbnail_previews, R.string.nutube_settings_autoplay_next_video, R.string.nutube_settings_hide_shorts,
            R.string.nutube_settings_hide_watched_videos,
            R.string.nutube_settings_automatically_select_subtitles, R.string.nutube_settings_content_region, R.string.media_keep_video_playing,
            R.string.nutube_settings_device_compatibility, R.string.nutube_settings_video_format, R.string.nutube_settings_audio_preference,
            R.string.nutube_settings_default_quality, R.string.nutube_settings_volume_offset, R.string.nutube_settings_skip_marked_segments,
            R.string.nutube_settings_show_a_notice_when_skipping, R.string.nutube_settings_what_to_skip,
            R.string.youtube_settings_continue_watching_on_home, R.string.nutube_card_size, R.string.nutube_settings_open_on_the_last_tab_used,
            R.string.nutube_settings_change_the_order, R.string.nutube_settings_shown_tabs, R.string.nutube_settings_hide_upcoming_videos,
            R.string.nutube_settings_better_titles, R.string.nutube_settings_better_thumbnails, R.string.nutube_sb_ask_title,
            R.string.nutube_sb_highlight_title, R.string.nutube_still_watching_setting, R.string.nutube_hidden_rows_title, R.string.pip_size_title,
        )
    ),
    PagePanel(
        SideMenuPages.MUSIC, SettingsCategory.MUSIC,
        rows = listOf(
            R.string.music_settings_audio_quality, R.string.music_settings_autoplay, R.string.music_settings_track_transition,
            R.string.music_settings_equalizer, R.string.music_settings_sleep_timer,
            R.string.music_settings_skip_silence, R.string.music_settings_playback_speed, R.string.music_settings_pin_library,
            R.string.music_settings_reset_rows, R.string.radio_settings_country, R.string.radio_scrobble_title,
        )
    ),
    PagePanel( // One section of Playback, which leaves its rows out itself (DownloadsSettingsSection)
        SideMenuPages.DOWNLOADS, SettingsCategory.PLAYBACK,
        rows = listOf(
            R.string.dls_movies, R.string.dls_videos, R.string.dl_music_tab, R.string.dls_video_quality, R.string.dls_song_quality,
        ),
    ),
)

/** Shorter names for Settings' rows on a panel, by their names in Settings. */
private val PANEL_NAMES = mapOf(
    // Home
    R.string.layout_fullscreen_hero_backdrop to R.string.panel_home_backdrop,
    R.string.layout_show_hero to R.string.panel_home_hero,
    R.string.layout_poster_labels to R.string.panel_home_labels,
    R.string.layout_overall_ratings to R.string.panel_home_ratings,
    R.string.layout_hide_unreleased to R.string.panel_home_unreleased,
    R.string.layout_hero_landing to R.string.popout_carousel,
    R.string.layout_hero_landing_centred_row to R.string.panel_name_center_the_first_row,
    R.string.layout_classic_focus_gradient to R.string.panel_name_glow_behind_posters,
    R.string.layout_addon_name to R.string.panel_name_add_on_names,
    R.string.layout_catalog_type to R.string.popout_type_labels,
    R.string.layout_hero_description_auto_scroll to R.string.panel_name_scroll_long_descriptions,
    R.string.layout_hero_catalogs to R.string.panel_name_banner_catalogs,
    R.string.layout_cw_enabled to R.string.panel_name_show_the_row,
    R.string.layout_use_episode_thumbnails_cw to R.string.panel_name_episode_pictures,
    R.string.layout_use_episode_thumbnails_calendar to R.string.panel_name_episode_pictures,
    R.string.layout_blur_cw_next_up to R.string.panel_name_blur_unwatched,
    R.string.layout_blur_calendar to R.string.panel_name_blur_unwatched,
    R.string.layout_next_up_furthest_episode to R.string.panel_name_follow_the_last_episode,
    R.string.layout_show_unaired_next_up to R.string.panel_name_show_unaired_episodes,
    R.string.layout_show_premieres_in_cw to R.string.panel_name_show_premieres,
    R.string.layout_cw_click_action to R.string.panel_name_ok_opens,
    R.string.layout_expand_poster to R.string.panel_name_expand_to_backdrop,
    R.string.layout_expand_delay to R.string.panel_name_expand_after,
    R.string.layout_autoplay_trailer_expanded to R.string.panel_name_autoplay_trailer,
    R.string.layout_trailer_muted to R.string.panel_name_mute_trailers,
    R.string.layout_trailer_continue_in_details to R.string.panel_name_keep_trailer_playing,
    R.string.layout_trailer_location to R.string.panel_name_trailer_plays_in,
    R.string.layout_landscape_posters to R.string.panel_name_wide_posters,
    R.string.layout_always_show_landscape_clearlogo to R.string.panel_name_logo_on_wide_posters,
    R.string.layout_show_library_badge to R.string.panel_name_in_library_badge,
    R.string.layout_reset_default to R.string.panel_name_reset_posters,
    // Discover
    R.string.search_sources_title to R.string.popout_search_addons,
    R.string.discover_country_setting to R.string.panel_discover_country,
    R.string.discover_row_because to R.string.panel_discover_because,
    R.string.discover_leave_out to R.string.panel_name_leave_out_genres,
    R.string.discover_ask_enabled to R.string.panel_name_ask_after_a_film,
    R.string.discover_send_ratings to R.string.panel_name_send_to_trackers,
    R.string.discover_use_ratings to R.string.panel_name_use_tracker_ratings,
    // Calendar
    R.string.iptv_settings_your_shows_in_upcoming_row to R.string.panel_name_upcoming_row,
    R.string.iptv_settings_games_for_teams_you_follow to R.string.panel_name_your_teams_games,
    R.string.iptv_side_menu_opens_in to R.string.panel_name_calendar_view,
    R.string.iptv_side_menu_picking_an_episode_in_your_guide to R.string.panel_name_ok_on_episode,
    R.string.iptv_settings_airing_today_leave_out_news to R.string.panel_name_leave_out_news,
    R.string.iptv_settings_look_up_all_shows_again to R.string.panel_name_look_up_shows_again,
    // Live TV
    R.string.mui_set_open_tab to R.string.panel_live_opens_on,
    R.string.iptv_settings_modern_size to R.string.panel_live_size,
    R.string.iptv_settings_show_info_panel to R.string.panel_live_info,
    R.string.iptv_settings_show_preview_window to R.string.panel_live_preview,
    R.string.iptv_settings_play_last_channel_in_the_preview to R.string.panel_live_last,
    R.string.home_live_keep to R.string.panel_live_on_home,
    R.string.iptv_settings_modern_full_bar to R.string.panel_name_full_screen_info_bar,
    R.string.iptv_settings_modern_flags to R.string.panel_name_country_flags,
    R.string.iptv_settings_smaller_info_panel_preview to R.string.panel_name_smaller_top,
    R.string.iptv_settings_show_posters to R.string.panel_name_posters,
    R.string.iptv_settings_show_playlist_name_in_info_panel to R.string.panel_name_playlist_name,
    R.string.iptv_settings_show_channel_name_logo to R.string.panel_name_channel_name_and_logo,
    R.string.iptv_settings_show_live_catch_up_tags to R.string.panel_name_live_and_catch_up_tags,
    R.string.iptv_settings_show_title to R.string.panel_name_title,
    R.string.iptv_settings_show_start_end_time to R.string.panel_name_start_and_end_time,
    R.string.iptv_settings_show_time_left to R.string.panel_name_time_left,
    R.string.iptv_settings_show_category to R.string.panel_name_category,
    R.string.iptv_settings_show_progress_bar to R.string.panel_name_progress_bar,
    R.string.iptv_settings_show_description to R.string.panel_name_description,
    R.string.iptv_settings_show_channel_names to R.string.panel_name_channel_names,
    R.string.iptv_settings_two_line_channel_names to R.string.panel_name_two_line_names,
    R.string.iptv_settings_show_channel_numbers to R.string.panel_name_channel_numbers,
    R.string.iptv_settings_show_channel_logos to R.string.panel_name_channel_logos,
    R.string.iptv_settings_outline_the_playing_channel to R.string.panel_name_outline_playing_channel,
    R.string.iptv_settings_show_times_in_the_guide to R.string.panel_name_show_times,
    R.string.iptv_settings_show_episode_numbers to R.string.panel_name_episode_numbers,
    R.string.iptv_settings_show_the_now_line to R.string.panel_name_now_line,
    R.string.iptv_settings_frame_rate_on_the_info_bar to R.string.panel_name_frame_rate,
    R.string.iptv_settings_guide_sports_background to R.string.panel_name_background,
    R.string.iptv_settings_open_live_tv_on to R.string.panel_name_opens_with,
    R.string.home_live_rows to R.string.panel_name_preview_channels,
    R.string.home_live_mute to R.string.panel_name_mute_the_preview,
    R.string.home_live_timeout to R.string.panel_name_stop_the_preview_after,
    R.string.iptv_settings_land_on_channel_names_like_a_cable_box to R.string.panel_name_start_on_channel_names,
    R.string.iptv_settings_overlay_keep_list_open_when_changing_channel to R.string.panel_name_keep_lists_open,
    R.string.iptv_settings_overlay_show_schedule_and_details_beside_the_list to R.string.panel_name_schedule_beside_the_list,
    R.string.iptv_settings_channel_up_down_moves_within to R.string.panel_name_channel_up_and_down_in,
    R.string.iptv_settings_channel_surfing_browse_before_switching to R.string.panel_name_channel_surfing,
    R.string.iptv_settings_reverse_channel_up_down to R.string.panel_name_reverse_up_and_down,
    // Recordings
    R.string.iptv_dvr_detect to R.string.panel_name_find_commercials,
    R.string.iptv_recording_optimization to R.string.panel_name_smaller_recordings,
    // Sports
    R.string.sportsui_settings_teams_and_leagues_i_follow to R.string.panel_name_teams_and_leagues,
    R.string.mui_sports_card_design to R.string.panel_name_game_cards,
    R.string.sportsui_sx_t_score_on_the_info_bar to R.string.panel_name_score_on_the_info_bar,
    R.string.sportsui_sx_t_game_card_on_the_info_panel to R.string.panel_name_game_card_in_the_guide,
    R.string.sportsui_sx_t_score_pop_ups_while_watching to R.string.panel_name_score_pop_ups,
    R.string.sportsui_settings_how_early to R.string.panel_name_remind_me,
    R.string.sportsui_sx_t_switch_to_the_game_automatically to R.string.panel_name_switch_to_the_game,
    R.string.sportsui_settings_preferred_channel_groups to R.string.panel_name_preferred_groups,
    R.string.sportsui_settings_forget_my_channel_fixes to R.string.panel_name_forget_channel_fixes,
    R.string.sportsui_sx_t_show_highlights to R.string.panel_name_highlights,
    R.string.sportsui_sx_t_show_condensed_games to R.string.panel_name_condensed_games,
    // On Demand
    R.string.iptv_settings_use_posters_from_my_addons to R.string.panel_name_posters_from_add_ons,
    R.string.iptv_settings_update_movies_series_now to R.string.panel_name_update_now,
    // nuTube
    R.string.nutube_settings_automatically_select_subtitles to R.string.panel_name_subtitles_on,
    R.string.media_keep_video_playing to R.string.panel_name_keep_playing_on_back,
    R.string.nutube_still_watching_setting to R.string.panel_name_still_watching,
    R.string.nutube_sb_ask_title to R.string.panel_name_ask_first,
    R.string.nutube_sb_highlight_title to R.string.panel_name_offer_the_highlight,
    R.string.nutube_settings_hide_upcoming_videos to R.string.panel_name_hide_upcoming,
    // Music
    R.string.music_settings_skip_silence to R.string.panel_name_skip_silence,
    R.string.music_settings_playback_speed to R.string.panel_name_playback_speed,
    // Ambient Mode
    // Apps
    R.string.launcher_settings_menu_tile_style to R.string.panel_apps_page_style,
    R.string.launcher_settings_apps_row_shown to R.string.panel_apps_on_home,
    R.string.launcher_settings_tile_style to R.string.panel_apps_home_style,
    R.string.launcher_settings_row_size to R.string.panel_apps_size,
    R.string.launcher_settings_row_orientation to R.string.panel_apps_orientation,
    R.string.nutube_settings_autoplay_next_video to R.string.panel_name_next_video,
    R.string.launcher_settings_app_background to R.string.panel_apps_background,
)

/** The page whose panel has what [result] found, or null: it is in Settings. */
internal fun panelOf(result: SettingsSearchResult, string: (Int) -> String): String? {
    if (result.destination == null) return null
    if (result.category == SettingsCategory.PLAYBACK && result.destination.section != PlaybackSection.DOWNLOADS.name) return null
    return PAGE_PANELS.firstOrNull { panel -> panel.category == result.category && panel.rows.any { string(it) == result.title } }?.page
}

/** What an open page of Settings leaves to the pages themselves; null: nothing (a phone, and pages without a panel). */
internal class RowsOnPages(
    val panels: List<PagePanel>,
    val rows: Set<String>,
    /** In the side menu's settings: shorter names for Settings' rows, by their names. */
    val names: Map<String, Int> = emptyMap()
)

internal val LocalRowsOnPages = staticCompositionLocalOf<RowsOnPages?> { null }

@Composable
internal fun rowsOnPages(category: SettingsCategory): RowsOnPages? {
    if (com.nuvio.tv.mobile.rememberIsPhoneDevice()) return null
    val panels = PAGE_PANELS.filter { it.category == category && category != SettingsCategory.PLAYBACK }
    return RowsOnPages(panels, panels.flatMap { panel -> panel.rows.map { stringResource(it) } }.toSet(), panelNames())
}

@Composable
private fun panelNames() = PANEL_NAMES.mapKeys { stringResource(it.key) }

/** On a page's own panel: every row is there, with its shorter name. */
@Composable
internal fun rowsOnPanel() = RowsOnPages(emptyList(), emptySet(), panelNames())

/** Whether what a group of Settings has is on its page's panel, so Settings leaves the whole group out. */
@Composable
internal fun movedToPage(): Boolean = LocalRowsOnPages.current?.panels?.isNotEmpty() == true

/** Whether the row called [title] is on its page's panel, so Settings leaves it out. */
@Composable
internal fun rowOnPage(title: String): Boolean = LocalRowsOnPages.current?.rows?.contains(title) == true
