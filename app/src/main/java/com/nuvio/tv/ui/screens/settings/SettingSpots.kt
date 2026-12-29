package com.nuvio.tv.ui.screens.settings

import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.SettingSpot

/*
 * Which part of the page beside the side menu's settings each of them changes: it lights up while the setting is
 * highlighted (ui/components/SettingSpotlight.kt). Settings whose change can't be seen on the page have none.
 */

/** Something each setting may have ([byRes]: by the resource of its name), found by the name itself. */
internal class BySettingName<T>(private val byRes: Map<Int, T>) {
    /** Kept with their language, as the rows' icons are (RowIcons.kt). */
    private var names: Pair<LocaleList, Map<String, T>>? = null

    @Composable
    fun of(title: String): T? {
        val context = LocalContext.current
        val language = LocalConfiguration.current.locales
        return remember(language, title) {
            val all = names?.takeIf { it.first == language }?.second
                ?: byRes.entries.associate { context.getString(it.key) to it.value }.also { names = language to it }
            all[title]
        }
    }
}

private fun spots(vararg parts: Pair<SettingSpot, List<Int>>) =
    BySettingName(parts.flatMap { (spot, settings) -> settings.map { it to spot } }.toMap())

internal val SETTING_SPOTS = spots(
    SettingSpot.SIDE_MENU to listOf(
        R.string.layout_modern_sidebar, R.string.layout_modern_sidebar_blur, R.string.layout_hide_floating_pill, R.string.layout_collapse_sidebar
    ),
    SettingSpot.HOME_BANNER to listOf(
        R.string.layout_show_hero, R.string.layout_hero_catalogs, R.string.layout_hero_landing, R.string.layout_hero_landing_centred_row, R.string.layout_fullscreen_hero_backdrop,
        R.string.layout_hero_description_auto_scroll, R.string.layout_overall_ratings
    ),
    SettingSpot.HOME_ROW_NAMES to listOf(R.string.layout_addon_name, R.string.layout_catalog_type),
    SettingSpot.HOME_POSTERS to listOf(
        R.string.layout_poster_labels, R.string.layout_card_width, R.string.layout_card_radius, R.string.layout_landscape_posters,
        R.string.layout_always_show_landscape_clearlogo, R.string.layout_show_library_badge, R.string.layout_expand_poster, R.string.layout_expand_delay,
        R.string.layout_classic_focus_gradient
    ),
    SettingSpot.HOME_CONTINUE_WATCHING to listOf(
        R.string.layout_cw_enabled, R.string.layout_use_episode_thumbnails_cw, R.string.layout_blur_cw_next_up, R.string.layout_next_up_furthest_episode,
        R.string.layout_show_unaired_next_up, R.string.layout_show_premieres_in_cw, R.string.layout_cw_click_action, R.string.layout_cw_sort_mode,
        R.string.panel_home_cw_style
    ),
    SettingSpot.GUIDE_INFO to listOf(
        R.string.iptv_settings_show_info_panel, R.string.iptv_settings_smaller_info_panel_preview, R.string.iptv_settings_show_posters,
        R.string.iptv_settings_show_channel_name_logo, R.string.iptv_settings_show_live_catch_up_tags, R.string.iptv_settings_show_title,
        R.string.iptv_settings_show_start_end_time, R.string.iptv_settings_show_time_left, R.string.iptv_settings_show_category,
        R.string.iptv_settings_show_progress_bar, R.string.iptv_settings_show_description, R.string.iptv_settings_show_playlist_name_in_info_panel
    ),
    SettingSpot.GUIDE_PREVIEW to listOf(R.string.iptv_settings_show_preview_window, R.string.iptv_settings_play_last_channel_in_the_preview),
    SettingSpot.GUIDE_CHANNELS to listOf(
        R.string.iptv_settings_show_channel_logos, R.string.iptv_settings_show_channel_names, R.string.iptv_settings_detailed_guide_rows,
        R.string.iptv_settings_two_line_channel_names, R.string.iptv_settings_show_channel_numbers, R.string.iptv_settings_quality_badges,
        R.string.iptv_settings_show_times_in_the_guide, R.string.iptv_settings_show_episode_numbers, R.string.iptv_settings_show_the_now_line,
        R.string.iptv_settings_outline_the_playing_channel
    ),
    SettingSpot.GUIDE_GROUPS to listOf(R.string.iptv_settings_modern_flags),
    SettingSpot.GUIDE_TIMES to listOf(R.string.iptv_settings_24_hour_clock),
    SettingSpot.APPS to listOf(
        R.string.launcher_settings_menu_tile_style, R.string.launcher_settings_row_size, R.string.launcher_settings_row_orientation, R.string.appearance_icon_pack_row_title, R.string.hidden_apps_title
    ),
    SettingSpot.SPORTS_SCORES to listOf(R.string.sportsui_sx_t_hide_scores, R.string.mui_sports_card_design, R.string.sportsui_sx_t_only_games_on_my_channels),
    SettingSpot.SPORTS_VIDEO to listOf(R.string.sportsui_sx_t_video_window_in_sports),
    SettingSpot.CALENDAR_DAYS to listOf(
        R.string.iptv_calendar_unwatched_only, R.string.iptv_side_menu_opens_in, R.string.iptv_settings_hide_spoilers,
        R.string.iptv_settings_games_for_teams_you_follow, R.string.iptv_settings_airing_today_leave_out_news, R.string.layout_use_episode_thumbnails_calendar, R.string.layout_blur_calendar
    ),
    SettingSpot.NUTUBE_TABS to listOf(R.string.nutube_settings_shown_tabs, R.string.nutube_settings_change_the_order),
    SettingSpot.NUTUBE_VIDEOS to listOf(
        R.string.nutube_card_size, R.string.nutube_settings_thumbnail_previews, R.string.nutube_settings_hide_shorts,
        R.string.nutube_settings_hide_watched_videos, R.string.nutube_settings_hide_upcoming_videos, R.string.nutube_settings_better_titles,
        R.string.nutube_settings_better_thumbnails
    ),
)
