package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import com.nuvio.tv.R
import com.nuvio.tv.livetv.sync.SyncPart
import com.nuvio.tv.settings.sharing.SyncPartStrings
import com.nuvio.vpn.android.R as VpnR

/** Entries point to existing settings rows and reuse their labels and descriptions. */
internal fun settingsSearchCatalogue(
    categories: Map<SettingsCategory, String>,
    essentialMode: Boolean,
    /** The same strings in English, for [SettingsSearchResult.stableTitle]; without it they're [string]'s. */
    englishString: ((Int) -> String)? = null,
    string: (Int) -> String,
): List<SettingsSearchResult> = buildList {
    categories.forEach { (category, title) ->
        // Its description says "movie" and "show", which its name doesn't.
        val description = if (category == SettingsCategory.DETAIL_PAGE) string(R.string.settings_detail_page_subtitle) else ""
        add(SettingsSearchResult(category, title, "", description))
    }

    fun group(
        category: SettingsCategory,
        section: String? = null,
        label: String? = null,
        items: SettingsSearchGroup.() -> Unit,
    ) {
        val categoryTitle = categories[category] ?: return
        val breadcrumb = listOfNotNull(categoryTitle, label).distinct().joinToString(" › ")
        val destination = SettingsSearchDestination(category, section)
        SettingsSearchGroup(destination, breadcrumb, string, englishString ?: string) { add(it) }.items()
    }

    fun playback(section: PlaybackSection, items: SettingsSearchGroup.() -> Unit) =
        group(section.page.category, section.name, string(section.title), items = items)

    fun layout(section: LayoutSection, items: SettingsSearchGroup.() -> Unit) =
        group(section.page.category, section.name, string(section.title), items = items)

    group(SettingsCategory.ACCOUNT) {
        row(R.string.account_sign_out)
        row(R.string.account_server_title)
        row(R.string.watch_stats_title, R.string.watch_stats_entry_detail)
        row(R.string.profile_manage_button, R.string.sharing_manage_profiles_summary)
        row(R.string.sharing_copy_profiles_title, R.string.sharing_copy_row_summary)
    }
    // Sync: each section opens when a result in it is picked.
    group(SettingsCategory.SHARING, SharingSections.SYNC, string(R.string.sharing_group_sync)) {
        row(R.string.iptv_settings_turn_on, R.string.iptv_settings_save_this_tv_s_setup_and_keep_every)
        SyncPart.values().forEach { row(SyncPartStrings.title(it), SyncPartStrings.description(it)) }
        row(R.string.iptv_settings_sync_now, R.string.iptv_settings_changes_also_sync_by_themselves_a_few_seconds)
        row(R.string.iptv_settings_restore_earlier_copy, R.string.iptv_settings_go_back_to_the_copy_saved_before_the)
        row(R.string.iptv_settings_import_from_google_drive_2, R.string.iptv_settings_bring_your_google_drive_backup_over_to_this)
        row(R.string.iptv_settings_turn_off_setup_sync, R.string.iptv_settings_stop_syncing_on_this_tv_the_saved_copy)
        row(R.string.iptv_settings_delete_saved_setup, R.string.iptv_settings_remove_the_saved_copy_and_stop_syncing)
    }
    group(SettingsCategory.SHARING, SharingSections.BACKUPS, string(R.string.sharing_section_backups)) {
        row(R.string.iptv_backup_save_on_tv, R.string.iptv_backup_save_on_tv_description)
        row(R.string.iptv_backup_restore_on_tv, R.string.iptv_backup_restore_on_tv_description)
        row(R.string.iptv_backup_with_phone, R.string.iptv_backup_with_phone_description)
    }
    group(SettingsCategory.SHARING, SharingSections.CHOICES, string(R.string.sharing_section_choices)) {
        row(R.string.sharing_section_choices, R.string.sharing_section_choices_summary)
    }
    group(SettingsCategory.WATCH_PARTY) {
        row(R.string.party_join_title, R.string.party_join_description)
    }
    group(SettingsCategory.LIVE_TV) {
        row(R.string.iptv_settings_add_from_your_phone, R.string.iptv_settings_scan_a_qr_code_then_paste_your_playlist)
        row(R.string.iptv_settings_add_m3u_playlist, R.string.iptv_settings_a_channel_list_from_the_m3u_link_your)
        row(R.string.iptv_settings_add_xtream_codes_login, R.string.iptv_settings_sign_in_with_the_server_username_and_password)
        row(R.string.iptv_settings_add_stalker_ministra_portal, R.string.iptv_settings_use_the_portal_url_and_mac_address_supplied)
        row(R.string.iptv_addon_add_title, R.string.iptv_addon_add_subtitle)
        row(R.string.iptv_settings_add_epg_source, R.string.iptv_settings_extra_tv_listings_from_an_xmltv_link_ending)
        row(R.string.iptv_settings_update_everything_now, R.string.iptv_settings_downloads_the_latest_channels_and_listings_instead_of)
        row(R.string.iptv_settings_check_playlists_for_updates_every, R.string.iptv_settings_how_often_channel_lists_are_downloaded_again_from)
        row(R.string.iptv_settings_check_guides_for_updates_every, R.string.iptv_settings_how_often_tv_listings_are_downloaded_again)
        row(R.string.iptv_settings_show_update_banners, R.string.iptv_settings_show_playlist_epg_and_on_demand_update_progress)
        row(R.string.iptv_settings_dns, R.string.iptv_settings_dns_subtitle)
    }
    group(SettingsCategory.LIVE_CHANNELS) {
        row(R.string.iptv_settings_channel_name_cleanup, R.string.iptv_settings_words_to_take_off_the_start_or_end)
        row(R.string.iptv_settings_also_clean_group_names, R.string.iptv_settings_take_the_same_words_off_group_names_too)
        row(R.string.iptv_settings_clean_vod_group_names, R.string.iptv_settings_clean_vod_group_names_description)
        row(R.string.iptv_settings_hide_stray_entries, R.string.iptv_settings_hide_stray_entries_desc)
        row(R.string.iptv_settings_hidden_channels, R.string.iptv_settings_channels_you_hid_select_one_to_show_it)
        row(R.string.iptv_settings_hidden_groups, R.string.iptv_settings_groups_you_hid_select_one_to_show_it)
        row(R.string.iptv_settings_my_groups, R.string.iptv_settings_groups_you_created_select_one_to_delete_it)
    }
    group(SettingsCategory.LIVE_CHANNELS) {
        row(R.string.iptv_settings_show_favorites, R.string.iptv_settings_the_group_of_channels_you_ve_marked_as)
        row(R.string.iptv_settings_show_recently_watched, R.string.iptv_settings_the_group_of_channels_you_watched_last)
        row(R.string.iptv_settings_show_all_channels, R.string.iptv_settings_the_group_with_every_channel_in_it)
        row(R.string.iptv_settings_group_by_playlist, R.string.iptv_settings_with_more_than_one_playlist_each_playlist_s)
        row(R.string.iptv_settings_show_channel_counts, R.string.iptv_settings_the_number_of_channels_next_to_each_group)
        row(R.string.iptv_settings_group_order, R.string.iptv_settings_how_the_group_list_is_sorted_your_order)
        row(R.string.iptv_group_duplicate_channels, R.string.iptv_group_duplicate_channels_hint)
        row(R.string.iptv_settings_channel_order, R.string.iptv_settings_how_channels_are_sorted_in_every_group_favorites)
        row(R.string.iptv_settings_number_channels_1_2_3_in_each_group, R.string.iptv_settings_replaces_the_playlist_s_numbers_with_each_channel)
    }
    group(SettingsCategory.ON_DEMAND) {
        row(R.string.iptv_settings_update_movies_series_now)
        row(R.string.iptv_settings_default_sort_order, R.string.iptv_settings_how_each_group_is_sorted_unless_you_pick)
        row(R.string.iptv_settings_merge_duplicates, R.string.iptv_settings_shows_each_movie_or_series_once_even_when)
        row(R.string.iptv_settings_hide_non_english_titles, R.string.iptv_settings_hide_non_english_titles_sub)
        row(R.string.iptv_settings_play_straight_from_my_provider, R.string.iptv_settings_play_on_a_title_opened_from_on_demand)
        row(R.string.iptv_settings_use_posters_from_my_addons, R.string.iptv_settings_your_addons_posters_where_they_have_the_title)
    }
    group(SettingsCategory.LIVE_GUIDE) {
        row(R.string.iptv_settings_show_info_panel, R.string.iptv_settings_the_panel_with_the_highlighted_show_s_poster)
        row(R.string.iptv_settings_show_preview_window, R.string.iptv_settings_the_small_video_of_the_highlighted_channel_in)
        row(R.string.iptv_settings_smaller_info_panel_preview, R.string.iptv_settings_shrinks_the_top_of_the_guide_to_about)
        row(R.string.iptv_settings_guide_darkness, R.string.iptv_settings_how_dark_the_info_panel_at_the_top)
        row(R.string.iptv_settings_show_posters, R.string.iptv_settings_posters_for_what_s_on_from_your_addons)
        row(R.string.iptv_settings_show_playlist_name_in_info_panel, R.string.iptv_settings_which_playlist_the_highlighted_channel_comes_from)
        row(R.string.iptv_settings_show_channel_name_logo, R.string.iptv_settings_the_channel_line_at_the_top_of_the)
        row(R.string.iptv_settings_show_live_catch_up_tags, R.string.iptv_settings_the_small_tags_beside_the_channel_name)
        row(R.string.iptv_settings_show_title, R.string.iptv_settings_the_big_show_title)
        row(R.string.iptv_settings_show_start_end_time, R.string.iptv_settings_like_8_00_pm_9_00_pm)
        row(R.string.iptv_settings_show_time_left, R.string.iptv_settings_like_25_min_left)
        row(R.string.iptv_settings_show_category, R.string.iptv_settings_like_drama_or_sports)
        row(R.string.iptv_settings_show_progress_bar, R.string.iptv_settings_how_far_into_the_show_you_are)
        row(R.string.iptv_settings_show_description, R.string.iptv_settings_the_text_about_the_show)
        row(R.string.iptv_settings_show_channel_names, R.string.iptv_settings_off_just_numbers_and_logos_which_leaves_more)
        row(R.string.iptv_settings_two_line_channel_names, R.string.iptv_settings_two_line_channel_names_desc)
        row(R.string.iptv_settings_show_channel_numbers, R.string.iptv_settings_the_number_in_front_of_each_channel)
        row(R.string.iptv_settings_show_channel_logos, R.string.iptv_settings_the_logo_in_front_of_each_channel_name)
        row(R.string.iptv_settings_outline_the_playing_channel, R.string.iptv_settings_a_red_outline_around_the_channel_you_re)
        row(R.string.iptv_settings_guide_size, R.string.iptv_settings_how_big_the_text_and_rows_in_the)
        row(R.string.iptv_settings_show_times_in_the_guide, R.string.iptv_settings_each_show_s_start_and_end_time_under)
        row(R.string.iptv_settings_show_episode_numbers, R.string.iptv_settings_episode_numbers_like_s2_e5_after_show_titles)
        row(R.string.iptv_settings_show_the_now_line, R.string.iptv_settings_the_line_that_marks_the_current_time_across)
        row(R.string.iptv_settings_quality_badges, R.string.iptv_settings_4k_fhd_hd_or_sd_next_to_channels)
        row(R.string.iptv_settings_frame_rate_on_the_info_bar, R.string.iptv_settings_shows_how_smooth_the_channel_is_25_30)
        row(R.string.iptv_settings_24_hour_clock, R.string.iptv_settings_times_like_20_30_instead_of_8_30)
    }
    group(SettingsCategory.LIVE_WATCHING) {
        row(R.string.iptv_settings_open_live_tv_on, R.string.iptv_settings_open_live_tv_on_summary)
        row(R.string.iptv_settings_play_last_channel_in_the_preview, R.string.iptv_settings_opening_live_tv_starts_the_channel_you_watched)
        row(R.string.iptv_settings_start_in_full_screen, R.string.iptv_settings_the_first_time_you_open_live_tv_after)
        row(R.string.iptv_settings_simple_live_tv, R.string.iptv_settings_simple_live_tv_description)
        row(R.string.iptv_settings_ok_opens_full_screen, R.string.iptv_settings_ok_on_a_show_goes_straight_to_full)
        row(R.string.iptv_settings_land_on_channel_names_like_a_cable_box, R.string.iptv_settings_picking_a_group_lands_on_the_channel_names)
        row(R.string.iptv_settings_groups_on_hold_left, R.string.iptv_settings_groups_on_hold_left_hint)
        row(R.string.iptv_settings_overlay_mode, R.string.iptv_settings_left_while_watching_shows_channels_and_schedules_over)
        row(R.string.iptv_settings_channel_up_down_moves_within, R.string.iptv_settings_which_channels_up_and_down_or_ch_and)
        row(R.string.iptv_settings_channel_surfing_browse_before_switching, R.string.iptv_settings_up_down_and_ch_ch_show_what_s)
        row(R.string.iptv_settings_reverse_channel_up_down, R.string.iptv_settings_up_goes_to_the_previous_channel_instead_of)
        row(R.string.iptv_settings_quick_channels, R.string.iptv_settings_shortcuts_under_the_play_bar_press_ok_while)
        row(R.string.iptv_backup_order_title, R.string.iptv_backup_order_row_subtitle)
        row(R.string.iptv_settings_play_bar_background, R.string.iptv_settings_how_dark_the_play_bar_is_standard_or)
        row(R.string.iptv_settings_info_bar_stays_for, R.string.iptv_settings_how_long_the_show_info_stays_on_screen)
    }
    group(SettingsCategory.LIVE_WATCHING) {
        row(R.string.iptv_settings_show_clock, R.string.iptv_settings_a_clock_in_the_corner_while_you_watch)
        row(R.string.iptv_settings_captions_on_by_default, R.string.iptv_settings_turns_captions_on_when_a_channel_has_them)
        row(R.string.iptv_audio_sync_settings, R.string.iptv_audio_sync_settings_hint)
        row(R.string.iptv_settings_audio_passthrough, R.string.iptv_settings_sends_dolby_audio_untouched_to_your_tv_or)
        row(R.string.iptv_settings_match_frame_rate, R.string.iptv_settings_switches_the_tv_to_the_video_s_frame)
        row(R.string.iptv_settings_pause_and_rewind_live_tv, R.string.iptv_settings_on_channels_without_catch_up_pausing_records_the)
        row(R.string.iptv_settings_faster_catch_up_skipping, R.string.iptv_settings_saves_a_replay_to_the_device_while_you)
        row(R.string.iptv_settings_prefer_hls_for_catch_up, R.string.iptv_settings_asks_xtream_providers_for_replays_in_hls_m3u8)
        row(R.string.iptv_settings_buffer_size, R.string.iptv_settings_larger_rides_out_a_slow_connection_or_provider)
        row(R.string.iptv_settings_adaptive_live_buffer, R.string.iptv_settings_adaptive_live_buffer_description)
        row(R.string.iptv_settings_reconnect_automatically, R.string.iptv_settings_tries_the_stream_again_by_itself_if_it)
        row(R.string.iptv_settings_switch_to_a_backup_channel, R.string.iptv_settings_backup_channel_description)
    }
    group(SettingsCategory.LIVE_GUIDE) {
        row(R.string.iptv_settings_days_ahead, R.string.iptv_settings_how_far_into_the_future_the_guide_keeps)
        row(R.string.iptv_settings_past_shows_kept, R.string.iptv_settings_how_far_back_the_guide_keeps_shows_for)
    }
    group(SettingsCategory.ON_DEMAND) {
        row(R.string.iptv_settings_preview_channels_behind_search, R.string.iptv_settings_ok_on_a_channel_plays_it_behind_the)
        row(R.string.iptv_settings_movies_series_2, R.string.iptv_settings_titles_from_your_nuvio_addons)
        row(R.string.iptv_settings_on_demand_in_streams, R.string.iptv_settings_your_provider_s_copy_offered_with_your_addon)
        row(R.string.iptv_settings_on_demand_tab_position, R.string.iptv_settings_where_its_tab_goes_in_the_stream_list)
        row(R.string.iptv_settings_let_auto_play_pick_on_demand, R.string.iptv_settings_only_when_its_tab_is_first_and_auto)
    }
    group(SettingsCategory.LIVE_GUIDE) {
        row(R.string.iptv_settings_upcoming_reminders, R.string.iptv_settings_set_from_a_show_s_info_in_the)
    }
    group(SettingsCategory.RECORDINGS) {
        row(R.string.iptv_settings_save_recordings_to)
        row(R.string.iptv_settings_network_folder, R.string.iptv_settings_network_folder_row_subtitle)
        row(R.string.iptv_settings_skip_commercials, R.string.iptv_settings_skip_commercials_summary)
        row(R.string.iptv_dvr_detect, R.string.iptv_dvr_detect_summary)
        row(R.string.iptv_dvr_auto_skip, R.string.iptv_dvr_auto_skip_summary)
        row(R.string.iptv_settings_start_recording_early, R.string.iptv_settings_starts_this_long_before_the_show_in_case)
        row(R.string.iptv_settings_keep_recording_after, R.string.iptv_settings_keeps_going_this_long_after_the_show_in)
        row(R.string.iptv_settings_when_storage_runs_low)
        row(R.string.iptv_recording_optimization, R.string.iptv_recording_optimization_note)
    }
    group(SettingsCategory.ABOUT) {
        row(R.string.settings_live_reports, R.string.settings_live_reports_subtitle)
        if (!essentialMode) {
            row(R.string.advanced_sentry_reports, R.string.advanced_sentry_reports_subtitle)
            row(R.string.advanced_player_stats_hud, R.string.advanced_player_stats_hud_subtitle)
        }
        row(R.string.about_privacy_policy, R.string.about_privacy_policy_subtitle)
        row(R.string.about_licenses_attributions, R.string.about_licenses_attributions_subtitle)
    }
    group(SettingsCategory.APPEARANCE) {
        row(R.string.appearance_amoled_mode, R.string.appearance_amoled_mode_subtitle)
        row(R.string.appearance_app_icon_and_banner, R.string.appearance_app_icon_and_banner_subtitle)
        row(R.string.appearance_font, R.string.appearance_font_subtitle)
        if (SettingsCategory.SIDE_MENU in categories) row(R.string.appearance_settings_tabs, R.string.appearance_settings_tabs_subtitle) // Not on a phone
    }
    group(SettingsCategory.GENERAL) {
        if (essentialMode) row(R.string.experience_mode_switch_to_advanced, R.string.experience_mode_switch_to_advanced_subtitle)
        else row(R.string.experience_mode_switch_to_essential, R.string.experience_mode_switch_to_essential_subtitle)
        row(R.string.appearance_language, R.string.appearance_language_subtitle)
        if (SettingsCategory.DEFAULT_LAUNCHER in categories) { // Not on a phone
            row(R.string.launcher_settings_navigation_sounds, R.string.launcher_settings_navigation_sounds_desc)
            row(R.string.launcher_settings_notifications_in_gear, R.string.launcher_settings_notifications_in_gear_desc)
        }
        if (!essentialMode) {
            row(R.string.appearance_startup_splash, R.string.appearance_startup_splash_subtitle)
            row(R.string.advanced_remember_last_profile, R.string.advanced_remember_last_profile_subtitle)
        }
    }
    group(SettingsCategory.PERFORMANCE) {
        row(R.string.advanced_fast_horizontal_navigation, R.string.advanced_fast_horizontal_navigation_subtitle)
        row(R.string.advanced_nuvio_focus_scroll, R.string.advanced_nuvio_focus_scroll_subtitle)
        row(R.string.advanced_rgb565, R.string.advanced_rgb565_subtitle)
        row(R.string.advanced_hardware_bitmaps, R.string.advanced_hardware_bitmaps_subtitle)
        row(R.string.advanced_clear_cw_cache, R.string.advanced_clear_cw_cache_subtitle)
    }
    group(SettingsCategory.UPDATES) {
        row(R.string.about_update_channel_title, R.string.about_update_channel_subtitle)
        row(R.string.about_update_banner_title, R.string.about_update_banner_subtitle)
        row(R.string.about_check_updates, R.string.about_check_updates_subtitle)
    }
    group(SettingsCategory.DEFAULT_LAUNCHER) {
        row(R.string.launcher_settings_troubleshooting, R.string.launcher_settings_troubleshooting_desc)
    }
    group(SettingsCategory.MUSIC) {
        row(R.string.music_settings_audio_quality)
        row(R.string.music_settings_autoplay, R.string.music_settings_detail_radio)
        row(R.string.music_settings_keep_playing, R.string.music_settings_detail_keep_playing)
        row(R.string.music_settings_hide_explicit, R.string.music_settings_detail_hide_explicit)
        row(R.string.music_settings_track_transition, R.string.music_settings_detail_gapless)
        row(R.string.music_settings_skip_silence, R.string.music_settings_detail_skip_silence)
        row(R.string.music_settings_playback_speed, R.string.music_settings_detail_lyrics_speed)
        row(R.string.music_settings_equalizer, R.string.music_mx_eq_detail)
        row(R.string.settings_radio_country, R.string.settings_radio_country_desc)
        row(R.string.music_settings_download_quality)
        row(R.string.music_settings_wifi_only)
        row(R.string.music_mx_folder_title)
        row(R.string.music_settings_pin_library, R.string.settings_music_pin_library_desc)
        row(R.string.settings_music_reset_rows, R.string.music_settings_reset_rows_detail)
        row(R.string.music_settings_sleep_timer, R.string.music_settings_pauses_after)
    }
    group(SettingsCategory.MUSIC_ACCOUNTS) {
        row(R.string.music_account_title, R.string.settings_music_youtube_desc)
        row(R.string.settings_music_spotify, R.string.settings_music_spotify_desc)
        row(R.string.music_integrations_lastfm, R.string.settings_music_lastfm_desc)
        row(R.string.settings_music_gemini, R.string.settings_music_gemini_desc)
        row(R.string.music_integrations_navidrome, R.string.music_integrations_navidrome_help)
        row(R.string.settings_music_emby, R.string.settings_music_emby_desc)
        row(R.string.music_integrations_webdav, R.string.music_integrations_webdav_help)
        row(R.string.settings_music_sources, R.string.settings_music_sources_desc)
    }
    group(SettingsCategory.ADDONS) {
        row(R.string.addon_title, R.string.settings_content_discovery_addons_list_subtitle)
        if (!essentialMode) row(R.string.plugin_title, R.string.settings_content_discovery_plugins_subtitle)
    }
    group(SettingsCategory.INFO_RATINGS) {
        row(R.string.settings_info_tmdb, R.string.settings_tmdb_subtitle)
        row(R.string.settings_info_mdblist, R.string.settings_mdblist_subtitle)
        if (!essentialMode) row(R.string.layout_prefer_external_meta, R.string.layout_prefer_external_meta_sub)
    }
    group(SettingsCategory.VPN) {
        row(VpnR.string.vpn_wireguard_title, VpnR.string.vpn_wireguard_detail)
        row(VpnR.string.vpn_openvpn_title, VpnR.string.vpn_openvpn_detail)
        row(VpnR.string.vpn_scope_title)
        row(VpnR.string.vpn_apply_title)
        row(VpnR.string.vpn_allow_lan, VpnR.string.vpn_allow_lan_detail)
        row(R.string.network_speed_test_run, R.string.network_speed_test_subtitle)
        row(R.string.stream_test_card_title)
    }
    group(SettingsCategory.SPORTS) {
        row("Channel Checks", "Checks channel availability, resolution and FPS.")
        row("Teams and Leagues I Follow")
        row("Arrange My Sports", "The order of your teams' and leagues' rows on My Sports")
        row("Your Region", "All Events shows your region's leagues, plus anything you follow")
        row("Hide Scores", "For when you're watching on catch-up or later. Games show who's playing and when, but not the score")
        row("Score on the Info Bar", "Shows the live score on Live TV's info bar while you watch a game")
        row("Pinned Scoreboards", "Pin up to 3 live games (from the info bar or a game's page) and their scores stay in the top-left corner while you watch. Off: the pin button is hidden")
        row("Score Pop-ups While Watching", "When the game you're watching full screen scores, a card shows the new score and where the team now sits in the live table. OK on it opens the game panel")
        row("Video Window in Sports", "Games play in a window on the Sports page while you browse. Off: games open full screen, and the page uses the whole width")
        row("Only Games on My Channels", "Leaves out games none of your channels show. Games of teams you follow always show")
        row("Best Channel First", "Sorts by resolution, then FPS. With checks on, working feeds come first.")
        row("Remind Me About My Teams", "A message before your teams play, with a button to watch. Games you set a reminder on are always reminded")
        row("Switch to the Game Automatically", "When a reminder goes off, Nuvio switches to the game a minute before it starts (with 10 seconds to cancel). Only while Nuvio is open. Each game's own choice on its page comes first")
        row("Scoring Alerts for My Teams", "A small card in the corner when one of your teams scores, and the final score when the game ends, wherever you are in the app")
        row("Find Channels Again", "Looks through your channels and guide for today's games now")
        row("Channels From")
        row("Preferred Channel Groups")
        row("Your Channel Links", "Channels you picked with Fix Channel for a network, a team, a league or one game. See them, or remove one")
        row("Forget My Channel Fixes", "All channels you picked (or took off) with Fix Channel, including the ones used for whole networks")
        row("Show Highlights", "A finished game's page lists highlights, recaps and big plays. Off: only replays of the whole game (and condensed games, if they're on)")
        row("Show Condensed Games", "A finished game's page lists condensed games: the whole game cut down to the action")
    }
    group(SettingsCategory.SIDE_MENU) {
        row("Open the App On", "The app opens straight on this page; Back opens the menu as usual. Takes effect the next time the app starts.")
        row("Line Above Live TV", "The thin line between Nuvio's pages and the Live TV pages. Off: the pages sit a little closer together.")
        row(R.string.side_menu_line_above_nutube, R.string.side_menu_line_above_nutube_desc)
        row("Shrink the Menu to Fit", "When there are more pages than fit on screen, the menu gets a little smaller so everything shows without scrolling. Off: the menu scrolls.")
    }
    group(SettingsCategory.CALENDAR) {
        row("New Episode Cards", "A card in Continue Watching when a new episode of a show whose bell you rang is out. OK finds its sources.")
        row("Your Shows in the Upcoming Row", "The next episodes of your shows in the coming week, in Home's Upcoming row")
        row("Games for Teams You Follow", "Your Sports teams' games, with the channel showing them (not whole leagues). Scores follow Hide Scores in Sports settings")
        row("Hide Spoilers", "Episodes past the next one you'd watch don't show their titles or pictures")
        row("Opens In", "The list by day, a week, or a month at a time")
        row("Picking an Episode in Your Guide", "OK on an episode that's in your Live TV guide opens its Live TV options (watch, record, remind) or the show's page")
        row("Saved Channels", "Channels you told the Calendar to use, for a network or for one show: change or forget them")
        row("Your Country", "For Airing Today and movie release dates")
        row("Airing Today: Leave Out News and Talk Shows", "Also sports and panel shows")
    }
    if (essentialMode) {
        group(SettingsCategory.PLAYBACK) {
            row(R.string.essential_stream_selection, R.string.essential_stream_selection_subtitle)
            row(R.string.essential_autoplay_next_episode, R.string.essential_autoplay_next_episode_subtitle)
            row(R.string.autoplay_post_play_recommendations, R.string.autoplay_post_play_recommendations_sub)
            row(R.string.essential_p2p_streams, R.string.essential_p2p_streams_subtitle)
            row(R.string.essential_subtitle_language, R.string.essential_subtitle_language_subtitle)
            row(R.string.sub_use_forced_subtitles, R.string.sub_use_forced_subtitles_desc)
            row(R.string.essential_audio_language, R.string.essential_audio_language_subtitle)
            row(R.string.audio_decoder_priority, R.string.audio_decoder_controls)
        }
    } else {
        playback(PlaybackSection.PLAYER) {
            row(R.string.playback_default_player)
            row(R.string.playback_external_forward_subtitles, R.string.playback_external_forward_subtitles_sub)
            row(R.string.playback_external_send_skip_segments, R.string.playback_external_send_skip_segments_sub)
        }
        playback(PlaybackSection.SKIP_SEGMENTS) {
            row(R.string.playback_skip_intro, R.string.playback_skip_intro_sub)
        }
        playback(PlaybackSection.ANIME_SKIP) {
            row(R.string.animeskip_enable_title, R.string.animeskip_enable_subtitle)
            row(R.string.animeskip_client_id_title, R.string.animeskip_client_id_subtitle)
        }
        playback(PlaybackSection.PLAYER_INTERFACE) {
            row(R.string.playback_loading_overlay, R.string.playback_loading_overlay_sub)
            row(R.string.playback_show_loading_status, R.string.playback_show_loading_status_sub)
            row(R.string.playback_pause_overlay, R.string.playback_pause_overlay_sub)
            row(R.string.playback_osd_clock, R.string.playback_show_clock_sub)
            row(R.string.playback_parental_guide, R.string.playback_parental_guide_sub)
            row(R.string.playback_exo_chapters_title, R.string.playback_exo_chapters_sub)
            row(R.string.playback_chapter_title_title, R.string.playback_chapter_title_sub)
        }
        playback(PlaybackSection.AUDIO) {
            row(R.string.audio_preferred_lang)
            row(R.string.sub_secondary_lang)
            row(R.string.audio_skip_silence, R.string.audio_skip_silence_sub)
            row(R.string.audio_night_mode, R.string.audio_night_mode_sub)
            row(R.string.audio_remember_delay_per_device, R.string.audio_remember_delay_per_device_sub)
            row(R.string.audio_enable_downmix_title, R.string.audio_enable_downmix_subtitle)
            row(R.string.audio_number_of_channels)
        }
        playback(PlaybackSection.SUBTITLES) {
            row(R.string.sub_preferred_lang)
            row(R.string.sub_secondary_lang)
            row(R.string.sub_use_forced_subtitles, R.string.sub_use_forced_subtitles_desc)
            row(R.string.sub_show_only_preferred_languages)
            row(R.string.sub_strip_sdh, R.string.sub_strip_sdh_desc)
            row(R.string.sub_appearance, R.string.sub_appearance_desc)
            row(R.string.sub_hdr_style, R.string.sub_hdr_style_sub)
            row(R.string.sub_hdr_dim_player_controls, R.string.sub_hdr_dim_player_controls_sub)
        }
        playback(PlaybackSection.SEEK_THUMBNAILS) {
            row(R.string.iptv_thumbs_title, R.string.iptv_thumbs_subtitle)
            row(R.string.iptv_thumbs_include_4k, R.string.iptv_thumbs_include_4k_desc)
            row(R.string.iptv_thumbs_when_to_make)
            row(R.string.iptv_thumbs_storage_limit, R.string.iptv_thumbs_storage_limit_desc)
            row(R.string.iptv_thumbs_clear, R.string.iptv_thumbs_clear_desc)
        }
        playback(PlaybackSection.VIDEO) {
            row(R.string.playback_afr_mode)
            row(R.string.playback_resolution_matching)
            row(R.string.dv7_handling_title)
            row(R.string.audio_dv5_to_dv81_title, R.string.audio_dv5_to_dv81_sub)
            row(R.string.audio_zero_dovi_l5_title, R.string.audio_zero_dovi_l5_sub)
            row(R.string.audio_strip_hdr10plus_title, R.string.audio_strip_hdr10plus_sub)
            row(R.string.playback_true_black_letterbox, R.string.playback_true_black_letterbox_sub)
        }
        playback(PlaybackSection.ENGINE) {
            row(R.string.playback_internal_player_engine)
            row(R.string.playback_auto_switch_internal_player_on_error)
            row(R.string.playback_release_decoder_on_background, R.string.playback_release_decoder_on_background_sub)
            row(R.string.audio_decoder_priority)
            row(R.string.audio_mpv_hwdec_title)
            row(R.string.audio_mpv_hi10p_gnext_sw_title, R.string.audio_mpv_hi10p_gnext_sw_subtitle)
        }
        playback(PlaybackSection.AUDIO_OUTPUT) {
            row(R.string.audio_tunneled, R.string.audio_tunneled_sub)
            row(R.string.audio_force_optical_passthrough, R.string.audio_force_optical_passthrough_sub)
        }
        playback(PlaybackSection.SUBTITLE_RENDERING) {
            row(R.string.sub_libass, R.string.sub_libass_sub)
        }
        playback(PlaybackSection.BUFFER_NETWORK) {
            row(R.string.playback_net_nuvio_performance_mode, R.string.playback_net_nuvio_performance_mode_sub)
            row(R.string.playback_buffer_custom, R.string.playback_buffer_custom_sub)
            row(R.string.playback_buffer_adaptive, R.string.playback_buffer_adaptive_sub)
            row(R.string.playback_net_custom, R.string.playback_net_custom_sub)
        }
        playback(PlaybackSection.STREAM_SELECTION) {
            row(R.string.best_match_title, R.string.best_match_sub)
            row(R.string.autoplay_stream_selection)
            row(R.string.autoplay_regex_title)
            row(R.string.autoplay_fallback_next_source)
            row(R.string.autoplay_scope)
            row(R.string.autoplay_preload_next_episode, R.string.autoplay_preload_next_episode_sub)
            row(R.string.autoplay_reuse_last_link, R.string.autoplay_reuse_last_link_sub)
        }
        playback(PlaybackSection.UP_NEXT) {
            row(R.string.autoplay_next_episode, R.string.autoplay_next_episode_sub)
            row(R.string.autoplay_next_episode_fallback, R.string.autoplay_next_episode_fallback_sub)
            row(R.string.autoplay_threshold_mode)
            row(R.string.still_watching_setting_title, R.string.still_watching_setting_sub)
            row(R.string.autoplay_prefer_binge_group, R.string.autoplay_prefer_binge_group_sub)
            row(R.string.autoplay_reuse_binge_group, R.string.autoplay_reuse_binge_group_sub)
            row(R.string.autoplay_post_play_recommendations, R.string.autoplay_post_play_recommendations_sub)
        }
        playback(PlaybackSection.P2P) {
            row(R.string.p2p_consent_enable)
            row(R.string.settings_p2p_hide_stats_title, R.string.settings_p2p_hide_stats_subtitle)
            row(R.string.settings_p2p_profile_title)
            row(R.string.settings_p2p_cache_size_title, R.string.settings_p2p_cache_size_description)
            row(R.string.settings_p2p_clear_cache_title)
        }
        playback(PlaybackSection.TV_SETUP) {
            row(R.string.tv_setup_apply_title)
        }
    }
    if (!essentialMode) layout(LayoutSection.HOME_LAYOUT) {
            row(R.string.layout_fullscreen_hero_backdrop, R.string.layout_fullscreen_hero_backdrop_sub)
            row(R.string.layout_classic_focus_gradient, R.string.layout_classic_focus_gradient_sub)
            row(R.string.layout_show_hero, R.string.layout_show_hero_sub)
            row(R.string.layout_hero_description_auto_scroll, R.string.layout_hero_description_auto_scroll_sub)
    }
    layout(LayoutSection.HOME_SIZE) {
            row(R.string.launcher_settings_interface_size, R.string.launcher_settings_interface_size_desc)
            row(R.string.launcher_settings_text_size, R.string.launcher_settings_text_size_desc)
    }
    layout(LayoutSection.CLOCK_WEATHER) {
            row(R.string.launcher_settings_show_home_clock, R.string.launcher_settings_show_home_clock_desc)
            row(R.string.launcher_settings_show_home_weather, R.string.launcher_settings_show_home_weather_desc)
            row(R.string.launcher_settings_clock_format, R.string.launcher_settings_clock_format_desc)
            row(R.string.launcher_settings_weather_units)
            row(R.string.launcher_settings_weather_location, R.string.launcher_settings_weather_location_desc)
    }
    layout(LayoutSection.NOW_PLAYING) {
            row(R.string.launcher_settings_now_playing_card, R.string.launcher_settings_now_playing_card_desc)
            row(R.string.launcher_settings_resume_after_video, R.string.launcher_settings_resume_after_video_desc)
            row(R.string.launcher_settings_earlier_hours, R.string.launcher_settings_earlier_hours_desc)
            row(R.string.launcher_settings_sports_scores, R.string.launcher_settings_sports_scores_desc)
    }
    group(SettingsCategory.HOME_APPS) {
        row(R.string.launcher_settings_apps_row_shown, R.string.launcher_settings_apps_row_shown_desc)
        row(R.string.launcher_settings_tile_style, R.string.launcher_settings_tile_style_desc)
        row(R.string.launcher_settings_menu_tile_style, R.string.launcher_settings_menu_tile_style_desc)
        row(R.string.launcher_settings_row_size, R.string.launcher_settings_row_size_desc)
        row(R.string.launcher_settings_row_orientation, R.string.launcher_settings_row_orientation_desc)
        row(R.string.launcher_settings_app_background)
        row(R.string.appearance_icon_pack_row_title, R.string.launcher_settings_icon_pack_desc)
        row(R.string.launcher_settings_playing_dots, R.string.launcher_settings_playing_dots_desc)
    }
    group(SettingsCategory.HOME_ROWS) {
        if (!essentialMode) row(R.string.iptv_settings_rows_on_your_tv_s_home_screen, R.string.iptv_settings_tv_home_rows_summary)
        if (!essentialMode) row(R.string.home_rows_add_button, R.string.settings_home_rows_add_desc)
        row(R.string.settings_home_live_row, R.string.iptv_settings_for_this_profile_tucked_above_your_top_row)
        if (!essentialMode) {
            row(R.string.collections_card_title, R.string.collections_card_subtitle)
            row(R.string.settings_home_row_names, R.string.settings_home_row_names_desc)
        }
    }
    if (!essentialMode) layout(LayoutSection.POSTER_INFO) {
            row(R.string.layout_poster_labels, R.string.layout_modern_poster_labels_sub)
            row(R.string.layout_hide_unreleased, R.string.layout_hide_unreleased_sub)
            row(R.string.layout_overall_ratings)
    }
    if (!essentialMode) group(SettingsCategory.SIDE_MENU) {
            row(R.string.layout_modern_sidebar, R.string.layout_modern_sidebar_sub)
            row(R.string.layout_modern_sidebar_blur, R.string.layout_modern_sidebar_blur_sub)
            row(R.string.layout_hide_floating_pill, R.string.layout_hide_floating_pill_sub)
            row(R.string.layout_collapse_sidebar, R.string.layout_collapse_sidebar_sub)
            row(R.string.launcher_settings_playing_in_menu, R.string.launcher_settings_playing_in_menu_desc)
            row(R.string.launcher_settings_menu_logo, R.string.launcher_settings_menu_logo_desc)
    }
    group(SettingsCategory.AMBIENT) {
        row(R.string.ambient_mode_music_title, R.string.ambient_mode_music_subtitle)
        row(R.string.ambient_mode_timeout, R.string.ambient_mode_timeout_subtitle)
        row(R.string.ambient_mode_source, R.string.ambient_mode_source_subtitle)
        row(R.string.ambient_mode_catalogs, R.string.ambient_mode_catalogs_subtitle)
        row(R.string.launcher_settings_show_ambient_clock, R.string.launcher_settings_show_ambient_clock_desc)
        row(R.string.launcher_settings_show_ambient_weather, R.string.launcher_settings_show_ambient_weather_desc)
    }
    if (!essentialMode) layout(LayoutSection.CONTINUE_WATCHING) {
            row(R.string.layout_cw_enabled, R.string.layout_cw_enabled_sub)
            row(R.string.youtube_settings_continue_watching_on_home, R.string.youtube_settings_continue_watching_on_home_desc)
            row(R.string.layout_next_up_furthest_episode, R.string.layout_next_up_furthest_episode_sub)
            row(R.string.layout_show_unaired_next_up, R.string.layout_show_unaired_next_up_sub)
            row(R.string.layout_cw_click_action, R.string.layout_cw_click_action_sub)
            row(R.string.layout_cw_sort_mode, R.string.layout_cw_sort_mode_sub)
    }
    if (!essentialMode) layout(LayoutSection.POSTER_CARD) {
            row(R.string.layout_landscape_posters, R.string.layout_landscape_posters_sub)
            row(R.string.layout_always_show_landscape_clearlogo, R.string.layout_always_show_landscape_clearlogo_sub)
    }
    if (!essentialMode) layout(LayoutSection.DETAIL_PAGE) {
            row(R.string.layout_episode_options_overlay, R.string.layout_episode_options_overlay_sub)
            row(R.string.random_episode_title, R.string.layout_random_episode_sub)
            row(R.string.layout_season_posters, R.string.layout_season_posters_sub)
            row(R.string.layout_blur_unwatched, R.string.layout_blur_unwatched_sub)
            row(R.string.layout_episode_ratings, R.string.layout_episode_ratings_sub)
            row(R.string.audio_autoplay_trailers, R.string.audio_autoplay_trailers_sub)
            row(R.string.layout_trailer_play_in_background, R.string.layout_trailer_play_in_background_sub)
            row(R.string.layout_trailer_pause_on_scroll, R.string.layout_trailer_pause_on_scroll_sub)
            row(R.string.layout_trailer_4k, R.string.layout_trailer_4k_sub)
            row(R.string.layout_trailer_subtitles, R.string.layout_trailer_subtitles_sub)
            row(R.string.layout_trailer_button, R.string.layout_trailer_button_sub)
            row(R.string.layout_show_full_release_date, R.string.layout_show_full_release_date_sub)
    }
    if (!essentialMode) layout(LayoutSection.STREAMS) {
            row(R.string.settings_stream_size_badges_title, R.string.settings_stream_size_badges_description)
            row(R.string.settings_stream_badge_position_title)
            row(R.string.settings_stream_badge_urls_title)
            row(R.string.settings_stream_badges_in_player_title, R.string.settings_stream_badges_in_player_description)
            row(R.string.settings_stream_player_badges_title)
            row(R.string.settings_stream_addon_logo_title, R.string.settings_stream_addon_logo_description)
    }
}.distinctBy { Triple(it.category, it.title, it.destination) }

private class SettingsSearchGroup(
    private val destination: SettingsSearchDestination,
    private val breadcrumb: String,
    private val string: (Int) -> String,
    private val englishString: (Int) -> String,
    private val add: (SettingsSearchResult) -> Unit,
) {
    fun row(@StringRes title: Int, @StringRes description: Int? = null) =
        row(string(title), description?.let(string).orEmpty(), englishString(title), title)

    fun row(title: String, description: String = "", englishTitle: String = title, @StringRes titleRes: Int? = null) {
        add(SettingsSearchResult(destination.category, title, breadcrumb, description, destination, englishTitle, titleRes))
    }
}
