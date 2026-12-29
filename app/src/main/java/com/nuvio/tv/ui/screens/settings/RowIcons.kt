package com.nuvio.tv.ui.screens.settings

import android.os.LocaleList
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesomeMosaic
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.RoundedCorner
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import com.nuvio.tv.R
import com.nuvio.tv.core.debrid.DebridProviders

/** The little pictures in front of the side menu's settings, by their names there. Null everywhere else: other menus have none. */
internal val LocalRowIcons = staticCompositionLocalOf<Map<String, ImageVector>?> { null }

@Composable
internal fun rememberRowIcons(): Map<String, ImageVector> {
    val context = LocalContext.current
    val language = LocalConfiguration.current.locales
    return remember(language) {
        rowIcons?.takeIf { it.first == language }?.second ?: buildMap {
            ROW_ICONS.forEach { (icon, titles) -> titles.forEach { put(context.getString(it), icon) } }
            DebridProviders.all().forEach { put(it.displayName, Icons.Default.Cloud) }
        }.also { rowIcons = language to it }
    }
}

/** Kept with their language: it is a lot of names to look up each time the settings open. */
private var rowIcons: Pair<LocaleList, Map<String, ImageVector>>? = null

/** What stands in front of the setting called [title] ([LocalRowIcons]): its [own] icon if it has one. */
@Composable
internal fun rowIcon(title: String, own: ImageVector? = null): (@Composable () -> Unit)? {
    val icons = LocalRowIcons.current ?: return null
    return { Icon(own ?: icons[title] ?: Icons.Default.Tune, contentDescription = null, tint = LocalContentColor.current.copy(alpha = 0.8f), modifier = Modifier.size(18.dp)) }
}

private val ROW_ICONS = listOf(
    Icons.Default.MusicNote to intArrayOf(
        R.string.ambient_mode_music_title
    ),
    Icons.Default.Extension to intArrayOf(
        R.string.server_options_use_official, R.string.server_options_change_custom, R.string.addon_title, R.string.settings_media_servers,
        R.string.plugin_title, R.string.debrid_format_server_results, R.string.layout_prefer_external_meta,
        R.string.iptv_settings_advanced_provider_settings, R.string.servers_catalog_metadata, R.string.autoplay_allowed_addons,
        R.string.autoplay_allowed_plugins, R.string.usenet_title, R.string.settings_tmdb_subtitle
    ),
    Icons.Default.Person to intArrayOf(
        R.string.watch_stats_profile, R.string.servers_sign_in_again, R.string.settings_p2p_profile_title, R.string.profile_manage_button,
        R.string.iptv_settings_account_2, R.string.setup_vault_add, R.string.setup_vault_devices, R.string.nutube_settings_signed_in,
        R.string.nutube_add_account, R.string.nutube_settings_sign_out
    ),
    Icons.Default.Lock to intArrayOf(
        R.string.about_privacy_policy, R.string.iptv_settings_parental_controls, R.string.iptv_settings_change_pin,
        R.string.iptv_settings_lock_adult_content_automatically, R.string.iptv_settings_lock_playlist_logins,
        R.string.iptv_settings_turn_off_parental_controls, R.string.playback_parental_guide
    ),
    Icons.Default.Info to intArrayOf(
        R.string.support_nuvio_name, R.string.about_licenses_attributions, R.string.iptv_settings_help, R.string.iptv_settings_crash_report,
        R.string.advanced_sentry_reports, R.string.panel_live_info
    ),
    Icons.Default.Tune to intArrayOf(
        R.string.ambient_mode_title, R.string.button_mapper_master_toggle, R.string.button_mapper_home_customization_toggle,
        R.string.button_mapper_add_button, R.string.iptv_side_menu_opens_in, R.string.iptv_quick_channels_opens_on,
        R.string.layout_cw_click_action, R.string.layout_trailer_button, R.string.iptv_settings_ok_opens_full_screen,
        R.string.iptv_settings_skip_commercials, R.string.iptv_settings_remote_button_tester, R.string.servers_enabled,
        R.string.iptv_settings_opens_in, R.string.p2p_consent_enable, R.string.iptv_settings_open_the_app_on, R.string.tmdb_modern_home_title,
        R.string.nutube_settings_press_ok_to_stop_hiding_this_word
    ),
    Icons.Default.Timer to intArrayOf(
        R.string.ambient_mode_timeout, R.string.home_live_timeout, R.string.iptv_settings_info_bar_stays_for,
        R.string.iptv_settings_rewind_anytime, R.string.playback_external_send_skip_segments, R.string.profile_standby_title,
        R.string.profile_idle_title, R.string.music_settings_sleep_timer
    ),
    Icons.Default.Photo to intArrayOf(
        R.string.ambient_mode_source, R.string.ambient_mode_album, R.string.layout_use_episode_thumbnails_cw, R.string.layout_expand_poster,
        R.string.layout_landscape_posters, R.string.layout_always_show_landscape_clearlogo, R.string.layout_season_posters,
        R.string.layout_trailer_play_in_background, R.string.layout_hero_landing, R.string.layout_fullscreen_hero_backdrop,
        R.string.layout_classic_focus_gradient, R.string.layout_show_hero, R.string.layout_hero_catalogs, R.string.layout_poster_labels,
        R.string.iptv_settings_show_posters, R.string.iptv_settings_play_bar_background, R.string.iptv_settings_use_posters_from_my_addons,
        R.string.iptv_settings_show_update_banners, R.string.iptv_settings_test_poster_lookup, R.string.mdblist_show_on_hero_title,
        R.string.nutube_settings_better_thumbnails, R.string.iptv_thumbs_title, R.string.iptv_thumbs_when_to_make,
        R.string.panel_apps_background, R.string.appearance_app_icon_and_banner, R.string.tmdb_artwork_title, R.string.tmdb_season_posters_title,
        R.string.about_update_banner_title
    ),
    Icons.Default.ViewAgenda to intArrayOf(
        R.string.ambient_mode_catalogs, R.string.iptv_backup_order_no_sources, R.string.iptv_backup_order_group_by,
        R.string.iptv_backup_order_add_group, R.string.iptv_settings_your_shows_in_upcoming_row, R.string.iptv_quick_channels_add_group,
        R.string.discover_row_genre, R.string.hidden_apps_show_home, R.string.settings_home_live_row_show,
        R.string.iptv_settings_channels_in_the_row, R.string.layout_episode_options_overlay, R.string.layout_hero_landing_centred_row,
        R.string.layout_catalog_type, R.string.layout_modern_sidebar, R.string.layout_collapse_sidebar, R.string.live_tv_list_channel_new,
        R.string.iptv_settings_show_info_panel, R.string.iptv_settings_smaller_info_panel_preview, R.string.iptv_settings_show_the_now_line,
        R.string.mui_set_open_tab, R.string.iptv_settings_groups_on_hold_left, R.string.iptv_settings_overlay_mode,
        R.string.iptv_settings_overlay_keep_list_open_when_changing_channel,
        R.string.iptv_settings_overlay_show_schedule_and_details_beside_the_list, R.string.iptv_settings_channel_surfing_browse_before_switching,
        R.string.iptv_private_playlists_title, R.string.iptv_settings_playlists_guides, R.string.iptv_settings_add_m3u_playlist,
        R.string.iptv_settings_my_groups, R.string.live_tv_list_channels_title, R.string.iptv_settings_groups,
        R.string.iptv_settings_group_by_playlist, R.string.iptv_group_duplicate_channels, R.string.iptv_settings_guide_layout,
        R.string.iptv_settings_guide_listings, R.string.iptv_settings_live_tv_row_on_the_home_screen, R.string.nutube_settings_shown_tabs,
        R.string.autoplay_next_episode_fallback, R.string.autoplay_reuse_binge_group, R.string.playback_loading_overlay,
        R.string.playback_pause_overlay, R.string.quality_trusted_groups_title, R.string.panel_home_rows,
        R.string.launcher_settings_row_orientation, R.string.iptv_settings_line_above_live_tv, R.string.side_menu_line_above_nutube,
        R.string.sportsui_settings_preferred_channel_groups, R.string.tmdb_collections_title, R.string.mdblist_name,
        R.string.mdblist_library_lists
    ),
    Icons.Default.SkipNext to intArrayOf(
        R.string.animeskip_enable_title, R.string.essential_autoplay_next_episode, R.string.autoplay_post_play_recommendations,
        R.string.layout_next_up_furthest_episode, R.string.iptv_dvr_detect, R.string.iptv_dvr_auto_skip,
        R.string.nutube_settings_skip_marked_segments, R.string.nutube_settings_show_a_notice_when_skipping, R.string.audio_skip_silence,
        R.string.autoplay_preload_next_episode, R.string.autoplay_next_episode, R.string.autoplay_threshold_mode,
        R.string.autoplay_prefer_binge_group, R.string.playback_skip_intro, R.string.settings_animeskip_subtitle
    ),
    Icons.Default.Key to intArrayOf(
        R.string.animeskip_client_id_title, R.string.mdblist_api_key_title, R.string.iptv_thumbs_seekr_key
    ),
    Icons.Default.Palette to intArrayOf(
        R.string.panel_look_theme, R.string.panel_look_black_cards, R.string.panel_look_settings_theme,
        R.string.iptv_settings_look_up_all_shows_again, R.string.discover_row_tiles, R.string.panel_home_cw_style,
        R.string.layout_show_library_badge, R.string.settings_card_depth_enabled, R.string.settings_stream_size_badges_title,
        R.string.settings_stream_badge_position_title, R.string.settings_stream_badge_urls_title, R.string.settings_stream_player_badges_title,
        R.string.settings_stream_addon_logo_title, R.string.iptv_settings_show_channel_logos, R.string.iptv_settings_quality_badges,
        R.string.mui_set_group_icons, R.string.iptv_settings_card_shape, R.string.playback_true_black_letterbox, R.string.dual_sub_color,
        R.string.panel_apps_page_style, R.string.panel_apps_home_style, R.string.side_menu_logo, R.string.appearance_amoled_mode,
        R.string.appearance_amoled_surfaces_mode
    ),
    Icons.Default.ColorLens to intArrayOf(
        R.string.panel_look_color
    ),
    Icons.Default.Colorize to intArrayOf(
        R.string.panel_look_custom_color
    ),
    Icons.Default.DarkMode to intArrayOf(
        R.string.panel_look_black
    ),
    Icons.Default.Brush to intArrayOf(
        R.string.my_themes
    ),
    Icons.Default.TextFields to intArrayOf(
        R.string.appearance_font, R.string.discover_ratings_enabled, R.string.home_rows_playlist_names, R.string.iptv_settings_row_title,
        R.string.layout_addon_name, R.string.layout_hero_description_auto_scroll, R.string.iptv_settings_show_playlist_name_in_info_panel,
        R.string.iptv_settings_show_channel_names, R.string.iptv_settings_two_line_channel_names,
        R.string.iptv_settings_outline_the_playing_channel, R.string.iptv_settings_land_on_channel_names_like_a_cable_box,
        R.string.iptv_settings_channel_name_cleanup, R.string.iptv_settings_auto_clean_channel_names,
        R.string.iptv_settings_also_clean_group_names, R.string.nutube_settings_better_titles, R.string.panel_home_labels,
        R.string.launcher_settings_app_names, R.string.sub_bold, R.string.sub_outline, R.string.iptv_settings_show_title,
        R.string.iptv_settings_show_channel_name_logo
    ),
    Icons.Default.Translate to intArrayOf(
        R.string.appearance_language, R.string.discover_leave_out_languages, R.string.essential_audio_language,
        R.string.iptv_settings_hide_non_english_titles, R.string.audio_preferred_lang, R.string.sub_secondary_lang, R.string.sub_preferred_lang,
        R.string.sub_show_only_preferred_languages, R.string.tmdb_language_title
    ),
    Icons.Default.Apps to intArrayOf(
        R.string.panel_look_icon, R.string.apps_title
    ),
    Icons.Default.Subtitles to intArrayOf(
        R.string.audio_sync_setting_title, R.string.autosync_setting_title, R.string.essential_subtitle_language,
        R.string.sub_use_forced_subtitles, R.string.layout_trailer_subtitles, R.string.iptv_settings_captions_on_by_default,
        R.string.nutube_settings_automatically_select_subtitles, R.string.playback_external_forward_subtitles,
        R.string.playback_exo_chapters_title, R.string.playback_chapter_title_title, R.string.sub_strip_sdh, R.string.sub_appearance,
        R.string.sub_libass, R.string.sub_libass_render_mode, R.string.sub_libass_render_scale, R.string.webhook_chapters,
        R.string.live_tv_subtitle_position
    ),
    Icons.Default.VolumeUp to intArrayOf(
        R.string.audio_sync_sampling_title, R.string.home_live_mute, R.string.iptv_settings_audio_passthrough,
        R.string.nutube_settings_audio_preference, R.string.nutube_settings_volume_offset, R.string.audio_night_mode,
        R.string.audio_enable_downmix_title, R.string.audio_maintain_original_audio_on_downmix_title, R.string.audio_downmix_lfe_level,
        R.string.audio_force_optical_passthrough
    ),
    Icons.Default.RestartAlt to intArrayOf(
        R.string.iptv_backup_order_reset, R.string.button_mapper_restore_home_defaults, R.string.button_mapper_reset_defaults,
        R.string.debrid_formatter_reset_title, R.string.iptv_settings_reset_channel_names_numbers,
        R.string.iptv_settings_reset_group_names_order, R.string.iptv_settings_reset_channel_order, R.string.iptv_settings_reset_epg_assignments,
        R.string.quality_rules_reset_title, R.string.iptv_settings_restore_earlier_copy, R.string.iptv_backup_restore_on_tv,
        R.string.iptv_backup_with_phone, R.string.iptv_side_menu_put_back_the_usual_order, R.string.layout_reset_default,
        R.string.playback_reset_to_default, R.string.iptv_od_reset_default, R.string.music_settings_reset_rows
    ),
    Icons.Default.Storage to intArrayOf(
        R.string.button_mapper_global_status_active, R.string.iptv_side_menu_saved_channels, R.string.debrid_stream_size_range_title,
        R.string.hidden_apps_show_everywhere, R.string.iptv_settings_when_storage_runs_low, R.string.iptv_settings_buffer_size,
        R.string.iptv_settings_adaptive_live_buffer, R.string.iptv_settings_switch_to_a_backup_channel, R.string.iptv_settings_network_folder,
        R.string.iptv_network_location, R.string.iptv_settings_network_space, R.string.playback_net_nuvio_performance_mode,
        R.string.playback_buffer_custom, R.string.playback_buffer_adaptive, R.string.playback_buffer_managed,
        R.string.playback_buffer_allow_large, R.string.iptv_thumbs_storage_limit, R.string.iptv_settings_drive_not_listed,
        R.string.iptv_backup_save_on_tv
    ),
    Icons.Default.Home to intArrayOf(
        R.string.button_mapper_home_default_active, R.string.hidden_apps_show_page, R.string.iptv_settings_home_screen_nuvio,
        R.string.panel_apps_on_home, R.string.panel_live_on_home, R.string.tv_setup_apply_title, R.string.sportsui_home,
        R.string.sportsui_origin_home, R.string.layout_custom_poster_screen_home, R.string.nav_home, R.string.iptv_sports_home,
        R.string.music_mx_h_home, R.string.nutube_tab_home, R.string.iptv_network_location_home, R.string.music_tab_home,
        R.string.button_mapper_global_status_inactive
    ),
    Icons.Default.SportsSoccer to intArrayOf(
        R.string.iptv_settings_games_for_teams_you_follow, R.string.iptv_settings_guide_sports_background, R.string.iptv_settings_sports_only,
        R.string.alerts_scores_hidden, R.string.sportsui_sx_t_hide_scores, R.string.sportsui_sx_t_only_games_on_my_channels,
        R.string.sportsui_sx_t_video_window_in_sports, R.string.sportsui_sx_t_scoring_alerts_for_my_teams,
        R.string.sportsui_settings_teams_and_leagues_i_follow, R.string.sportsui_arrange_my_sports, R.string.iptv_sports_score_delay,
        R.string.mui_sports_card_design, R.string.sportsui_sx_t_score_on_the_info_bar, R.string.sportsui_sx_t_game_card_on_the_info_panel,
        R.string.sportsui_sx_t_pinned_scoreboards, R.string.sportsui_sx_t_score_pop_ups_while_watching, R.string.iptv_sports_autoplay,
        R.string.sportsui_sx_t_switch_to_the_game_automatically, R.string.sportsui_sx_t_show_highlights,
        R.string.sportsui_sx_t_show_condensed_games, R.string.sportsui_settings_sports_is_turned_off
    ),
    Icons.Default.Visibility to intArrayOf(
        R.string.iptv_settings_hide_spoilers, R.string.discover_row_gems, R.string.iptv_settings_hide_channels_with_no_listings,
        R.string.layout_blur_cw_next_up, R.string.layout_show_unaired_next_up, R.string.layout_blur_unwatched, R.string.layout_hide_unreleased,
        R.string.layout_modern_sidebar_blur, R.string.layout_hide_floating_pill, R.string.iptv_settings_hide_stray_entries,
        R.string.iptv_settings_hidden_channels, R.string.iptv_settings_hidden_groups, R.string.iptv_settings_show_hidden_categories,
        R.string.nutube_settings_hide_upcoming_videos, R.string.iptv_calendar_unwatched_only, R.string.settings_p2p_hide_stats_title,
        R.string.iptv_sports_include_hidden_groups
    ),
    Icons.Default.LiveTv to intArrayOf(
        R.string.iptv_side_menu_picking_an_episode_in_your_guide, R.string.iptv_quick_channels_show, R.string.discover_row_mixes,
        R.string.iptv_settings_ok_opens_the_guide, R.string.iptv_settings_show_preview_window, R.string.iptv_settings_open_live_tv_on,
        R.string.home_live_keep, R.string.home_live_rows, R.string.iptv_settings_simple_live_tv, R.string.iptv_settings_quick_channels,
        R.string.iptv_settings_live_tv_is_turned_off, R.string.iptv_settings_stalker, R.string.iptv_settings_add_xtream_codes_login,
        R.string.iptv_settings_add_stalker_ministra_portal, R.string.iptv_addon_add_title, R.string.iptv_settings_add_epg_source,
        R.string.iptv_settings_channels, R.string.iptv_settings_show_all_channels, R.string.iptv_settings_show_channel_counts,
        R.string.iptv_settings_opening_channel_surfing, R.string.iptv_settings_pause_and_rewind_live_tv,
        R.string.iptv_settings_preview_channels_behind_search, R.string.iptv_settings_adds_the_provider_s_live_channels_to_the,
        R.string.plex_add_description, R.string.alerts_channels, R.string.iptv_sports_best_channel_first, R.string.webhook_episodes,
        R.string.webhook_live, R.string.sportsui_settings_find_channels_again, R.string.sportsui_settings_channels_from,
        R.string.sportsui_settings_your_channel_links, R.string.sportsui_settings_channel_checks, R.string.vpn_iptv_outside,
        R.string.nutube_settings_hidden_channel_press_ok_to_show_it_again, R.string.iptv_settings_show_live_catch_up_tags,
        R.string.iptv_settings_modern_full_bar
    ),
    Icons.Default.Public to intArrayOf(
        R.string.iptv_settings_your_country, R.string.discover_country_setting, R.string.iptv_settings_modern_flags,
        R.string.nutube_settings_content_region, R.string.panel_discover_country, R.string.iptv_sports_your_region,
        R.string.sportsui_kind_networks, R.string.tmdb_networks_title, R.string.iptv_sports_link_networks
    ),
    Icons.Default.Cloud to intArrayOf(
        R.string.debrid_cloud_library, R.string.dls_drive, R.string.live_sync_shortcut_title, R.string.iptv_audio_sync_settings,
        R.string.webhook_url, R.string.webhook_test, R.string.webhook_title, R.string.iptv_settings_connect_google_drive,
        R.string.iptv_settings_sync_now, R.string.setup_vault_turn_off, R.string.debrid_provider_torbox, R.string.debrid_provider_available,
        R.string.debrid_api_key_title, R.string.licenses_attributions_premiumize_title
    ),
    Icons.Default.PlayArrow to intArrayOf(
        R.string.debrid_enable_title, R.string.essential_stream_selection, R.string.essential_p2p_streams,
        R.string.iptv_settings_start_in_full_screen, R.string.iptv_settings_play_straight_from_my_provider,
        R.string.iptv_settings_reconnect_automatically, R.string.iptv_settings_search_streams, R.string.iptv_settings_start_up_report,
        R.string.advanced_playback_issue_reports, R.string.alerts_quiet_from, R.string.media_keep_video_playing,
        R.string.nutube_settings_device_compatibility, R.string.performance_mode_automatic, R.string.load_before_play_title,
        R.string.autoplay_stream_selection, R.string.autoplay_scope, R.string.still_watching_setting_title, R.string.webhook_enable,
        R.string.webhook_credits, R.string.dual_sub_auto, R.string.iptv_sports_autoplay_limit, R.string.trakt_watch_progress_title,
        R.string.settings_tracking_rewatch_title
    ),
    Icons.Default.SwapVert to intArrayOf(
        R.string.debrid_stream_sort_title, R.string.iptv_settings_row_order, R.string.layout_cw_sort_mode,
        R.string.iptv_settings_show_channel_numbers, R.string.iptv_settings_show_episode_numbers,
        R.string.iptv_settings_channel_up_down_moves_within, R.string.iptv_settings_reverse_channel_up_down, R.string.iptv_backup_order_title,
        R.string.iptv_settings_default_sort_order, R.string.iptv_settings_group_order, R.string.iptv_settings_channel_order,
        R.string.iptv_settings_number_channels_1_2_3_in_each_group, R.string.iptv_settings_up_down_to_move_it_ok_to_put,
        R.string.nutube_settings_change_the_order, R.string.audio_number_of_channels, R.string.playback_order_title,
        R.string.stream_sort_sources
    ),
    Icons.Default.Speed to intArrayOf(
        R.string.debrid_stream_per_resolution_limit_title, R.string.debrid_stream_per_quality_limit_title, R.string.discover_ai_limit_title,
        R.string.audio_decoder_priority, R.string.settings_stream_badges_in_player_title, R.string.iptv_settings_frame_rate_on_the_info_bar,
        R.string.iptv_settings_match_frame_rate, R.string.playback_resolution_matching, R.string.advanced_rgb565,
        R.string.advanced_hardware_bitmaps, R.string.network_speed_test_running, R.string.dv7_libdovi_mode_row_title,
        R.string.nutube_settings_video_format, R.string.nutube_settings_default_quality, R.string.performance_mode, R.string.audio_tunneled,
        R.string.playback_net_parallel, R.string.playback_default_player, R.string.playback_internal_player_engine,
        R.string.playback_auto_switch_internal_player_on_error, R.string.playback_release_decoder_on_background, R.string.iptv_thumbs_include_4k,
        R.string.sub_hdr_style, R.string.sub_hdr_dim_player_controls, R.string.playback_afr_mode, R.string.dv7_handling_title,
        R.string.audio_dv7_preserve_mapping_title, R.string.audio_dv5_to_dv81_title, R.string.audio_zero_dovi_l5_title,
        R.string.audio_strip_hdr10plus_title, R.string.audio_mpv_hwdec_title, R.string.quality_rules_title, R.string.quality_low_groups_title,
        R.string.music_settings_playback_speed, R.string.network_speed_test_run, R.string.stream_test_card_title
    ),
    Icons.Default.Star to intArrayOf(
        R.string.discover_your_taste, R.string.discover_picks_quick_title, R.string.discover_picks_words_title, R.string.discover_your_thumbs,
        R.string.discover_row_picked, R.string.discover_row_because, R.string.discover_send_ratings, R.string.discover_use_ratings,
        R.string.layout_episode_ratings, R.string.layout_overall_ratings, R.string.iptv_settings_show_favorites, R.string.mdblist_enable_title,
        R.string.mdblist_title, R.string.panel_home_ratings, R.string.panel_discover_because, R.string.tracking_ratings_title
    ),
    Icons.Default.Search to intArrayOf(
        R.string.discover_question_settings_change, R.string.layout_custom_poster_screen_search, R.string.nav_search,
        R.string.collections_editor_tmdb_search, R.string.nutube_search, R.string.iptv_guide_search, R.string.iptv_guide_assign_search,
        R.string.iptv_gx_search, R.string.button_mapper_search, R.string.iptv_multiview_title_search, R.string.music_tab_search
    ),
    Icons.Default.Movie to intArrayOf(
        R.string.discover_ask_enabled, R.string.layout_autoplay_trailer, R.string.layout_trailer_muted,
        R.string.layout_trailer_continue_in_details, R.string.layout_trailer_location, R.string.audio_autoplay_trailers,
        R.string.layout_trailer_4k, R.string.iptv_settings_clean_vod_group_names, R.string.iptv_settings_on_demand,
        R.string.iptv_settings_update_movies_series_now, R.string.iptv_settings_on_demand_in_streams,
        R.string.iptv_settings_on_demand_tab_position, R.string.iptv_settings_let_auto_play_pick_on_demand,
        R.string.iptv_settings_adds_the_provider_s_movies_and_series_to, R.string.iptv_od_manage_groups, R.string.playback_cache_vod,
        R.string.webhook_movies, R.string.tmdb_enable_title, R.string.tmdb_trailers_title, R.string.trakt_more_like_this_source_tmdb,
        R.string.mdblist_tmdb_title, R.string.tmdb_more_like_this_title, R.string.tmdb_productions_title,
        R.string.autoplay_post_play_movie_threshold
    ),
    Icons.Default.Download to intArrayOf(
        R.string.dls_where, R.string.dls_title, R.string.iptv_settings_update_everything_now,
        R.string.iptv_settings_check_playlists_for_updates_every, R.string.iptv_settings_check_guides_for_updates_every,
        R.string.servers_import_watch_state, R.string.about_update_channel_title, R.string.about_update_optimize_install_title,
        R.string.about_update_auto_install_title, R.string.about_update_auto_install_notice_title, R.string.about_check_updates
    ),
    Icons.Default.AspectRatio to intArrayOf(
        R.string.iptv_settings_compact_cards, R.string.iptv_settings_modern_size, R.string.iptv_settings_detailed_guide_rows,
        R.string.nutube_card_size, R.string.playback_cache_auto_size, R.string.dual_sub_position, R.string.panel_apps_size,
        R.string.panel_live_size, R.string.iptv_side_menu_shrink_the_menu_to_fit, R.string.layout_card_width, R.string.player_zoom_width
    ),
    Icons.Default.History to intArrayOf(
        R.string.layout_cw_enabled, R.string.layout_show_premieres_in_cw, R.string.iptv_settings_play_last_channel_in_the_preview,
        R.string.iptv_settings_show_recently_watched, R.string.iptv_settings_prefer_hls_for_catch_up, R.string.iptv_settings_days_ahead,
        R.string.iptv_settings_past_shows_kept, R.string.advanced_remember_last_profile, R.string.advanced_player_stats_hud,
        R.string.youtube_settings_continue_watching_on_home, R.string.nutube_settings_open_on_the_last_tab_used,
        R.string.audio_remember_delay_per_device, R.string.autoplay_reuse_last_link, R.string.autoplay_last_link_cache,
        R.string.settings_p2p_cache_size_title, R.string.player_zoom_remember, R.string.panel_live_last,
        R.string.tmdb_enrich_continue_watching_title, R.string.trakt_continue_watching_window
    ),
    Icons.Default.DeleteSweep to intArrayOf(
        R.string.layout_custom_poster_clear, R.string.iptv_settings_delete_recordings_after, R.string.iptv_settings_clear_favorites,
        R.string.iptv_settings_clear_recently_watched, R.string.iptv_settings_remove_copied_channels,
        R.string.iptv_settings_clear_posters_and_show_info, R.string.servers_remove, R.string.advanced_clear_cw_cache,
        R.string.settings_p2p_clear_cache_title, R.string.iptv_thumbs_clear, R.string.iptv_settings_delete_saved_setup,
        R.string.sportsui_settings_forget_my_channel_fixes
    ),
    Icons.Default.Schedule to intArrayOf(
        R.string.iptv_settings_show_times_in_the_guide, R.string.iptv_settings_24_hour_clock, R.string.iptv_settings_picture_sound_clock,
        R.string.iptv_settings_show_clock, R.string.iptv_settings_clock_position, R.string.iptv_settings_clock_size,
        R.string.iptv_settings_clock_opacity, R.string.iptv_settings_clock_background, R.string.playback_osd_clock,
        R.string.iptv_settings_show_time_left, R.string.iptv_settings_show_start_end_time, R.string.autoplay_threshold_pct_title,
        R.string.layout_expand_delay, R.string.audio_trailer_delay, R.string.autoplay_fallback_startup_timeout, R.string.autoplay_timeout_title,
        R.string.layout_show_full_release_date, R.string.iptv_settings_keep_up_to
    ),
    Icons.Default.RadioButtonChecked to intArrayOf(
        R.string.iptv_settings_start_recording_early, R.string.iptv_settings_keep_recording_after, R.string.iptv_recording_optimization,
        R.string.iptv_settings_recordings, R.string.iptv_settings_save_recordings_to
    ),
    Icons.Default.Add to intArrayOf(
        R.string.iptv_settings_add_from_your_phone, R.string.iptv_settings_add_common_prefixes_suffixes, R.string.vpn_phone_add
    ),
    Icons.Default.Bolt to intArrayOf(
        R.string.iptv_settings_faster_catch_up_skipping, R.string.advanced_fast_horizontal_navigation, R.string.appearance_startup_splash,
        R.string.nutube_settings_hide_shorts
    ),
    Icons.Default.Alarm to intArrayOf(
        R.string.iptv_settings_reminders, R.string.iptv_settings_upcoming_reminders, R.string.alerts_quiet,
        R.string.sportsui_sx_t_remind_me_about_my_teams, R.string.sportsui_settings_how_early
    ),
    Icons.Default.PlayCircle to intArrayOf(
        R.string.nutube_settings_thumbnail_previews
    ),
    Icons.AutoMirrored.Filled.PlaylistPlay to intArrayOf(
        R.string.nutube_settings_autoplay_next_video, R.string.music_settings_autoplay, R.string.iptv_settings_show_what_s_next,
        R.string.webhook_continuous
    ),
    Icons.Default.VisibilityOff to intArrayOf(
        R.string.nutube_settings_hide_watched_videos, R.string.panel_home_unreleased, R.string.nutube_hidden_rows_title
    ),
    Icons.Default.AccountCircle to intArrayOf(
        R.string.nutube_settings_account, R.string.nutube_settings_sign_in
    ),
    Icons.Default.Dashboard to intArrayOf(
        R.string.panel_home_layout
    ),
    Icons.Default.Folder to intArrayOf(
        R.string.collections_card_title
    ),
    Icons.Default.Fullscreen to intArrayOf(
        R.string.panel_home_backdrop
    ),
    Icons.Default.ViewCarousel to intArrayOf(
        R.string.panel_home_hero
    ),
    Icons.AutoMirrored.Filled.Login to intArrayOf(
        R.string.panel_live_opens_on
    ),
    Icons.Default.PictureInPicture to intArrayOf(
        R.string.panel_live_preview, R.string.pip_size_title
    ),
    Icons.Default.RoundedCorner to intArrayOf(
        R.string.layout_card_radius
    ),
    Icons.Default.FormatSize to intArrayOf(
        R.string.launcher_settings_text_size, R.string.live_tv_subtitle_size
    ),
    Icons.Default.AutoAwesomeMosaic to intArrayOf(
        R.string.page_cards_page
    ),
    Icons.Default.Sync to intArrayOf(
        R.string.licenses_attributions_trakt_title, R.string.trakt_name, R.string.trakt_more_like_this_source_trakt,
        R.string.mdblist_trakt_title, R.string.trakt_watch_progress_source_trakt, R.string.trakt_library_source_trakt,
        R.string.licenses_attributions_simkl_title, R.string.simkl_name, R.string.trakt_more_like_this_source_simkl
    ),
    Icons.Default.Link to intArrayOf(
        R.string.settings_integrations_section, R.string.music_sidebar_integrations, R.string.music_integrations_title
    ),
    Icons.Default.VideoLibrary to intArrayOf(
        R.string.trakt_library_source_title, R.string.trakt_library_source_dialog_title, R.string.button_mapper_x_library,
        R.string.layout_custom_poster_screen_library, R.string.debug_section_library, R.string.library_title, R.string.nav_library,
        R.string.quick_settings_library, R.string.music_tab_library, R.string.layout_detail_group_episodes, R.string.tmdb_episodes_title,
        R.string.trakt_stat_episodes, R.string.episodes_panel_title, R.string.iptv_settings_new_episode_cards
    ),
    Icons.Default.GraphicEq to intArrayOf(
        R.string.music_settings_audio_quality, R.string.music_settings_equalizer
    ),
    Icons.Default.LinearScale to intArrayOf(
        R.string.iptv_settings_show_progress_bar
    ),
    Icons.AutoMirrored.Filled.Notes to intArrayOf(
        R.string.iptv_settings_show_description, R.string.tmdb_details_title, R.string.music_p2_details, R.string.tmdb_basic_info_title
    ),
    Icons.Default.Category to intArrayOf(
        R.string.iptv_settings_show_category, R.string.nutube_settings_what_to_skip
    ),
    Icons.Default.SmartDisplay to intArrayOf(
        R.string.button_mapper_page_nutube, R.string.nutube_settings_nutube
    ),
    Icons.Default.LibraryMusic to intArrayOf(
        R.string.music_home_your_playlists, R.string.home_rows_music_pins_title, R.string.music_home_daily_mixes,
        R.string.music_home_quick_picks, R.string.music_gemini_picks_title, R.string.music_home_on_repeat, R.string.music_section_jump_back_in,
        R.string.music_home_jump_back, R.string.music_gemini_albums_title, R.string.music_home_forgotten, R.string.music_home_find_mood,
        R.string.music_home_because, R.string.dl_music_tab, R.string.genre_music, R.string.collections_editor_emoji_category_music,
        R.string.button_mapper_page_music, R.string.nutube_tab_music, R.string.media_music_enabled, R.string.discover_topic_music,
        R.string.discover_genre_music, R.string.music_nav_label
    ),
    Icons.Default.Edit to intArrayOf(
        R.string.debrid_formatter_title
    ),
    Icons.Default.Shuffle to intArrayOf(
        R.string.music_settings_track_transition
    ),
    Icons.Default.FastForward to intArrayOf(
        R.string.music_settings_skip_silence
    ),
    Icons.Default.SwapHoriz to intArrayOf(
        R.string.experience_mode_switch_to_essential, R.string.switch_sources_that_stop_title, R.string.autoplay_fallback_next_source,
        R.string.autoplay_fallback_max_sources
    ),
    Icons.Default.EmojiEvents to intArrayOf(
        R.string.sportsui_sports, R.string.home_rows_type_sports, R.string.home_rows_section_sports, R.string.home_rows_sports_heading,
        R.string.collections_editor_emoji_category_sports, R.string.button_mapper_page_sports, R.string.iptv_settings_sports,
        R.string.remote_screen_sports, R.string.nutube_tab_sports, R.string.iptv_multiview_tab_sports
    ),
    Icons.Default.HourglassEmpty to intArrayOf(
        R.string.playback_show_loading_status
    ),
    Icons.Default.Settings to intArrayOf(
        R.string.button_mapper_x_settings, R.string.nav_settings, R.string.iptv_gear_settings, R.string.top_bar_settings, R.string.mpb_settings,
        R.string.music_sidebar_settings, R.string.music_settings_title
    ),
    Icons.Default.Radio to intArrayOf(
        R.string.radio_music_home_row, R.string.radio_stations, R.string.radio_nav_label, R.string.music_p2_radio
    ),
    Icons.Default.PushPin to intArrayOf(
        R.string.music_settings_pin_library
    ),
    Icons.Default.FlashOn to intArrayOf(
        R.string.nutube_sb_highlight_title
    ),
    Icons.Default.OpenWith to intArrayOf(
        R.string.advanced_nuvio_focus_scroll
    ),
    Icons.Default.Newspaper to intArrayOf(
        R.string.iptv_calendar_news_talk_shows
    ),
    Icons.AutoMirrored.Filled.MergeType to intArrayOf(
        R.string.iptv_settings_merge_duplicates
    ),
    Icons.Default.Explore to intArrayOf(
        R.string.nav_discover, R.string.button_mapper_page_discover, R.string.iptv_side_menu_discover, R.string.music_tab_discover
    ),
    Icons.Default.CalendarMonth to intArrayOf(
        R.string.sportsui_origin_calendar, R.string.calendar_title, R.string.nav_calendar, R.string.button_mapper_page_calendar,
        R.string.iptv_settings_sync_calendar
    ),
    Icons.Default.Block to intArrayOf(
        R.string.nutube_settings_add_a_word_or_phrase, R.string.discover_leave_out
    ),
    Icons.Default.ThumbUp to intArrayOf(
        R.string.best_match_title
    ),
    Icons.Default.QuestionMark to intArrayOf(
        R.string.nutube_still_watching_setting, R.string.nutube_sb_ask_title
    ),
    Icons.Default.People to intArrayOf(
        R.string.tmdb_credits_title
    ),
    Icons.Default.Lan to intArrayOf(
        com.nuvio.vpn.android.R.string.vpn_allow_lan
    ),
    Icons.Default.VpnLock to intArrayOf(
        com.nuvio.vpn.android.R.string.vpn_apply_title
    ),
)
