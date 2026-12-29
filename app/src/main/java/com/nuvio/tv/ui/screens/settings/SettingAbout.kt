package com.nuvio.tv.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.LocalNarrowMenu
import com.nuvio.tv.ui.components.LocalRowsInCard
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * What a setting does, in full: at the bottom of the side menu's settings while it is highlighted, and in a window when
 * OK is held on it, there and in Settings itself. It is the row's own line under its name; [ABOUTS] has the settings
 * without one. And which setting another one belongs to ([SettingsUnder]).
 */

/** The setting that the rows here belong to: its name, and whether they count while it is on, while it is off or, null, for some of its values. */
internal class SettingParent(val name: String, val whileOn: Boolean?)

internal val LocalSettingParent = staticCompositionLocalOf<SettingParent?> { null }

/**
 * Settings that only count while the one above them, [parent], is on (or off, or has a value that needs them: [whileOn]). They stand under it, set in
 * along a thin line, and are away while they would do nothing ([shown]).
 */
@Composable
internal fun SettingsUnder(parent: String, shown: Boolean, whileOn: Boolean? = true, content: @Composable ColumnScope.() -> Unit) {
    val line = NuvioTheme.colors.TextPrimary.copy(alpha = 0.18f)
    val wide = NuvioTheme.spacing.xxs
    val narrow = LocalNarrowMenu.current
    val before = if (narrow) NuvioTheme.spacing.md else NuvioTheme.spacing.xl
    val there = remember { MutableTransitionState(shown) }
    there.targetState = shown
    if (!shown && !there.currentState && there.isIdle) return // No room between the rows for it either
    AnimatedVisibility(there) {
        Column(
            Modifier.fillMaxWidth()
                .drawBehind {
                    val x = (before / 2).toPx()
                    val from = if (layoutDirection == LayoutDirection.Rtl) size.width - x - wide.toPx() else x
                    val room = wide.toPx() * 2
                    drawRoundRect(line, Offset(from, room), Size(wide.toPx(), (size.height - room * 2).coerceAtLeast(0f)), CornerRadius(wide.toPx()))
                }
                .padding(start = before),
            verticalArrangement = Arrangement.spacedBy(if (narrow && LocalRowsInCard.current) NuvioTheme.spacing.xxs else NuvioTheme.spacing.sm)
        ) {
            CompositionLocalProvider(LocalSettingParent provides SettingParent(parent, whileOn)) { content() }
        }
    }
}

/** Why the greyed-out settings here can't be used, in a few words: it stands under their names. */
internal val LocalSettingNeed = staticCompositionLocalOf<String?> { null }

@Composable
internal fun onOrOff(on: Boolean): String = stringResource(if (on) R.string.launcher_settings_on else R.string.launcher_settings_off)

/** The whole explanation of the setting called [title], if [ABOUTS] has one. */
@Composable
internal fun settingAbout(title: String): String? = ABOUTS.of(title)?.let { stringResource(it) }

/** What holding OK on the setting called [title] does: shows [text], what it is set to and what it depends on. Null without a text. */
@Composable
internal fun rememberSettingAbout(title: String, text: String?, value: String?): (() -> Unit)? {
    if (text.isNullOrBlank()) return null
    var open by remember { mutableStateOf(false) }
    if (open) SettingAboutDialog(title, text, value, LocalSettingParent.current) { open = false }
    return { open = true }
}

@Composable
private fun SettingAboutDialog(title: String, text: String, value: String?, parent: SettingParent?, onClose: () -> Unit) {
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { close.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = onClose, title = title) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextPrimary)
            if (!value.isNullOrBlank()) Text(
                stringResource(R.string.setting_about_now, value), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.Secondary
            )
            if (parent != null) Text(
                stringResource(
                    when (parent.whileOn) {
                        true -> R.string.setting_about_while_on
                        false -> R.string.setting_about_while_off
                        null -> R.string.setting_about_while_value
                    },
                    parent.name
                ),
                style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary
            )
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            NuvioActionButton(stringResource(R.string.action_close), onClose, Modifier.focusRequester(close))
        }
    }
}

/** By the setting's name: the explanation it has nowhere else. */
private val ABOUTS = BySettingName(mapOf(
    // Appearance
    R.string.panel_look_theme to R.string.appearance_launcher_theme_subtitle,
    R.string.panel_look_color to R.string.appearance_color_theme_subtitle,
    R.string.panel_look_custom_color to R.string.setting_about_custom_color,
    R.string.panel_look_black to R.string.setting_about_black,
    R.string.my_themes to R.string.my_themes_about,
    R.string.appearance_font to R.string.setting_about_font,
    R.string.appearance_language to R.string.setting_about_language,
    R.string.panel_look_icon to R.string.setting_about_icon,
    R.string.panel_look_settings_theme to R.string.appearance_settings_theme_subtitle,
    // Home
    R.string.panel_home_layout to R.string.setting_about_home_layout,
    R.string.panel_home_backdrop to R.string.setting_about_backdrop,
    R.string.panel_home_hero to R.string.setting_about_banner,
    R.string.panel_home_ratings to R.string.setting_about_ratings,
    // Apps
    R.string.panel_apps_background to R.string.setting_about_apps_background,
    // Live TV
    R.string.panel_live_info to R.string.setting_about_live_info,
    R.string.panel_live_preview to R.string.setting_about_live_preview,
    R.string.panel_live_last to R.string.setting_about_live_last,
    // Recordings
    R.string.iptv_settings_start_recording_early to R.string.setting_about_record_early,
    R.string.iptv_settings_keep_recording_after to R.string.setting_about_record_late,
    // Sports
    R.string.sportsui_sx_t_hide_scores to R.string.setting_about_hide_scores,
    R.string.sportsui_sx_t_only_games_on_my_channels to R.string.setting_about_only_my_channels,
    R.string.sportsui_sx_t_video_window_in_sports to R.string.setting_about_sports_video,
    R.string.sportsui_sx_t_remind_me_about_my_teams to R.string.setting_about_remind_teams,
    R.string.sportsui_sx_t_scoring_alerts_for_my_teams to R.string.setting_about_scoring_alerts,
    // On Demand
    R.string.iptv_settings_default_sort_order to R.string.setting_about_sort,
    R.string.iptv_settings_merge_duplicates to R.string.setting_about_merge,
    R.string.iptv_settings_play_straight_from_my_provider to R.string.setting_about_play_direct,
    // Calendar
    R.string.iptv_settings_opens_in to R.string.setting_about_calendar_opens,
    R.string.iptv_calendar_unwatched_only to R.string.setting_about_unwatched,
    R.string.iptv_calendar_news_talk_shows to R.string.setting_about_news,
    // nuTube
    R.string.nutube_settings_sign_in to R.string.setting_about_nutube_sign_in,
    R.string.nutube_settings_thumbnail_previews to R.string.setting_about_nutube_preview,
    R.string.nutube_settings_autoplay_next_video to R.string.setting_about_nutube_next,
    R.string.nutube_settings_hide_shorts to R.string.setting_about_nutube_shorts,
    R.string.nutube_settings_hide_watched_videos to R.string.setting_about_nutube_seen,
    // Downloads
    R.string.dls_movies to R.string.setting_about_dl_movies,
))
