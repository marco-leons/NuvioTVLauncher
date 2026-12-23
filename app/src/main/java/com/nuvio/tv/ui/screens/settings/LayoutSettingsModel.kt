package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RoundedCorner
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.ui.graphics.vector.ImageVector
import com.nuvio.tv.R

/** The settings pages made of [LayoutSection]s. A page with one section shows it as is; more of them fold. */
internal enum class LayoutPage(
    val category: SettingsCategory,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int
) {
    HEADER(SettingsCategory.HOME_HEADER, R.string.settings_home_header, R.string.settings_home_header_subtitle),
    CONTINUE_WATCHING(SettingsCategory.HOME_CONTINUE_WATCHING, R.string.layout_section_continue_watching, R.string.settings_home_continue_watching_subtitle),
    POSTERS(SettingsCategory.HOME_POSTERS, R.string.settings_home_posters, R.string.settings_home_posters_subtitle),
    DETAIL(SettingsCategory.DETAIL_PAGE, R.string.settings_detail_page, R.string.settings_detail_page_subtitle),
    STREAMS(SettingsCategory.STREAM_LIST, R.string.settings_stream_list, R.string.settings_stream_list_subtitle)
}

internal enum class LayoutSection(
    val page: LayoutPage,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
    val icon: ImageVector
) {
    HOME_LAYOUT(LayoutPage.HEADER, R.string.layout_section_home_style, R.string.layout_section_home_style_desc, Icons.Default.Dashboard),
    HOME_SIZE(LayoutPage.HEADER, R.string.launcher_settings_section_home_size, R.string.launcher_settings_section_home_size_desc, Icons.Default.FormatSize),
    CLOCK_WEATHER(LayoutPage.HEADER, R.string.launcher_settings_section_clock_weather, R.string.layout_section_clock_weather_desc, Icons.Default.Schedule),
    NOW_PLAYING(LayoutPage.HEADER, R.string.launcher_settings_section_now_playing, R.string.layout_section_now_playing_desc, Icons.Default.MusicNote),
    CONTINUE_WATCHING(LayoutPage.CONTINUE_WATCHING, R.string.layout_section_continue_watching, R.string.settings_home_continue_watching_subtitle, Icons.Default.History),
    POSTER_CARD(LayoutPage.POSTERS, R.string.layout_section_card_style, R.string.layout_section_card_style_desc, Icons.Default.RoundedCorner),
    POSTER_INFO(LayoutPage.POSTERS, R.string.layout_section_poster_info, R.string.layout_section_poster_info_desc, Icons.Default.ViewAgenda),
    FOCUSED_POSTER(LayoutPage.POSTERS, R.string.layout_section_focused, R.string.layout_section_focused_desc, Icons.Default.CenterFocusStrong),
    CARD_DEPTH(LayoutPage.POSTERS, R.string.settings_card_depth_title, R.string.layout_section_card_depth_desc, Icons.Default.ViewInAr),
    CUSTOM_POSTERS(LayoutPage.POSTERS, R.string.layout_custom_poster_title, R.string.layout_section_custom_poster_desc, Icons.Default.PhotoLibrary),
    DETAIL_PAGE(LayoutPage.DETAIL, R.string.settings_detail_page, R.string.settings_detail_page_subtitle, Icons.Default.Description),
    STREAMS(LayoutPage.STREAMS, R.string.settings_stream_list, R.string.settings_stream_list_subtitle, Icons.AutoMirrored.Filled.ViewList)
}

internal fun visibleLayoutSections(
    page: LayoutPage,
    focusedPosterHasOptions: Boolean,
    isMobileView: Boolean = false
): List<LayoutSection> = LayoutSection.entries.filter { section ->
    section.page == page && when (section) {
        LayoutSection.FOCUSED_POSTER -> focusedPosterHasOptions
        // The top bar and Home's sizes are the TV's.
        LayoutSection.HOME_SIZE, LayoutSection.CLOCK_WEATHER, LayoutSection.NOW_PLAYING -> !isMobileView
        else -> true
    }
}

internal object LayoutSettingsTestTags {
    fun section(section: LayoutSection): String = "layout_section_${section.name.lowercase()}"
}
