package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.launcher.SidebarPageMenuRequest
import com.nuvio.tv.livetv.calendar.SideMenuPages

/*
 * On a TV, what a page's own panel sets (SideMenuPageSettings.kt) is only there: Settings leaves those rows out
 * ([rowOnPage]) and has a link to the page with its panel open instead ([PagePanelLinks]). A phone has no such panel,
 * so its Settings keep every row.
 */

/** A page's panel, as Settings links to it: its [title], and the names in Settings of the [rows] it has. */
internal class PagePanel(val page: String, val category: SettingsCategory, @param:StringRes val title: Int, @param:StringRes vararg val rows: Int)

internal val PAGE_PANELS = listOf(
    PagePanel(
        SideMenuPages.HOME, SettingsCategory.LAYOUT, R.string.panel_link_home,
        R.string.settings_home_screen_rows, R.string.collections_card_title, R.string.layout_fullscreen_hero_backdrop, R.string.layout_show_hero,
        R.string.layout_poster_labels, R.string.layout_overall_ratings, R.string.layout_hide_unreleased,
    ),
    PagePanel(
        SideMenuPages.DISCOVER, SettingsCategory.DISCOVER, R.string.panel_link_discover,
        R.string.discover_your_taste, R.string.discover_picks_quick_title, R.string.discover_country_setting, R.string.discover_row_picked,
        R.string.discover_row_because, R.string.discover_ratings_enabled,
    ),
    PagePanel(
        SideMenuPages.APPS, SettingsCategory.DEFAULT_LAUNCHER, R.string.panel_link_apps,
        R.string.launcher_settings_apps_row_shown, R.string.launcher_settings_tile_style, R.string.launcher_settings_menu_tile_style,
        R.string.launcher_settings_app_names, R.string.launcher_settings_row_size, R.string.launcher_settings_row_orientation,
        R.string.launcher_settings_app_background,
    ),
    PagePanel(
        SideMenuPages.CALENDAR, SettingsCategory.CALENDAR, R.string.panel_link_calendar,
        R.string.iptv_side_menu_picking_an_episode_in_your_guide, R.string.iptv_settings_airing_today_leave_out_news,
    ),
    PagePanel(
        SideMenuPages.LIVE_TV, SettingsCategory.LIVE_TV, R.string.panel_link_live_tv,
        R.string.mui_set_open_tab, R.string.iptv_settings_modern_size, R.string.iptv_settings_show_info_panel, R.string.iptv_settings_show_preview_window,
        R.string.iptv_settings_play_last_channel_in_the_preview, R.string.home_live_keep,
    ),
    PagePanel(
        SideMenuPages.RECORDINGS, SettingsCategory.LIVE_TV, R.string.panel_link_recordings,
        R.string.iptv_settings_start_recording_early, R.string.iptv_settings_keep_recording_after, R.string.iptv_settings_skip_commercials,
        R.string.iptv_dvr_auto_skip,
    ),
    PagePanel(
        SideMenuPages.SPORTS, SettingsCategory.SPORTS, R.string.panel_link_sports,
        R.string.sportsui_sx_t_hide_scores, R.string.sportsui_sx_t_only_games_on_my_channels, R.string.iptv_sports_best_channel_first,
        R.string.sportsui_sx_t_video_window_in_sports, R.string.sportsui_sx_t_remind_me_about_my_teams, R.string.sportsui_sx_t_scoring_alerts_for_my_teams,
    ),
    PagePanel(
        SideMenuPages.ON_DEMAND, SettingsCategory.ON_DEMAND, R.string.panel_link_on_demand,
        R.string.iptv_settings_default_sort_order, R.string.iptv_settings_merge_duplicates, R.string.iptv_settings_hide_non_english_titles,
        R.string.iptv_settings_play_straight_from_my_provider,
    ),
    PagePanel( // Its account stays in Settings too: signing in is there
        SideMenuPages.YOUTUBE, SettingsCategory.YOUTUBE, R.string.panel_link_nutube,
        R.string.nutube_settings_thumbnail_previews, R.string.nutube_settings_autoplay_next_video, R.string.nutube_settings_skip_marked_segments,
        R.string.nutube_settings_hide_shorts, R.string.nutube_settings_hide_watched_videos,
    ),
    PagePanel(
        SideMenuPages.MUSIC, SettingsCategory.MUSIC, R.string.panel_link_music,
        R.string.music_settings_audio_quality, R.string.music_settings_autoplay, R.string.music_settings_track_transition,
        R.string.music_settings_equalizer, R.string.music_settings_sleep_timer,
    ),
    PagePanel(
        SideMenuPages.RADIO, SettingsCategory.MUSIC, R.string.panel_link_radio,
        R.string.radio_settings_country, R.string.radio_scrobble_title,
    ),
    PagePanel( // One section of Playback, which leaves its rows out itself (DownloadsSettingsSection)
        SideMenuPages.DOWNLOADS, SettingsCategory.PLAYBACK, R.string.panel_link_downloads,
        R.string.dls_movies, R.string.dls_videos, R.string.dl_music_tab, R.string.dls_video_quality, R.string.dls_song_quality,
    ),
)

/** The page whose panel has what [result] found, or null: it is in Settings. */
internal fun panelOf(result: SettingsSearchResult, string: (Int) -> String): String? {
    if (result.destination == null) return null
    if (result.category == SettingsCategory.PLAYBACK && result.destination.section != PlaybackSection.DOWNLOADS.name) return null
    return PAGE_PANELS.firstOrNull { panel -> panel.category == result.category && panel.rows.any { string(it) == result.title } }?.page
}

/** What an open page of Settings leaves to the pages themselves; null: nothing (a phone, and pages without a panel). */
internal class RowsOnPages(val panels: List<PagePanel>, val rows: Set<String>, val first: FocusRequester?)

internal val LocalRowsOnPages = staticCompositionLocalOf<RowsOnPages?> { null }

@Composable
internal fun rowsOnPages(category: SettingsCategory, first: FocusRequester?): RowsOnPages? {
    if (category == SettingsCategory.PLAYBACK || com.nuvio.tv.mobile.rememberIsPhoneDevice()) return null
    val panels = PAGE_PANELS.filter { it.category == category }.ifEmpty { return null }
    return RowsOnPages(panels, panels.flatMap { panel -> panel.rows.map { stringResource(it) } }.toSet(), first)
}

/** Whether the row called [title] is on its page's panel, so Settings leaves it out. */
@Composable
internal fun rowOnPage(title: String): Boolean = LocalRowsOnPages.current?.rows?.contains(title) == true

/** Under a Settings page's title: opens the page it's about, with its panel. */
@Composable
internal fun PagePanelLinks() {
    val here = LocalRowsOnPages.current ?: return
    here.panels.forEachIndexed { i, panel ->
        PagePanelLink(panel, if (i == 0 && here.first != null) Modifier.focusRequester(here.first) else Modifier)
    }
}

@Composable
internal fun PagePanelLink(panel: PagePanel, modifier: Modifier = Modifier) = SettingsActionRow(
    title = stringResource(panel.title),
    subtitle = stringResource(R.string.panel_link_sub),
    onClick = { SidebarPageMenuRequest.open(panel.page) },
    modifier = modifier
)
