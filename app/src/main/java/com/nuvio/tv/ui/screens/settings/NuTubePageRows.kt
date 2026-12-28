package com.nuvio.tv.ui.screens.settings

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.youtube.YouTubeContentRegion
import com.nuvio.tv.youtube.YouTubeSettings
import java.util.Locale

/**
 * nuTube's settings, but for the account and the words left out: a TV has them on the page's own panel
 * (SideMenuPageSettings.kt), a phone in Settings. [advanced]: with the ones few people need.
 */
@Composable
internal fun NuTubeSettingsGroups(advanced: Boolean) {
    val context = LocalContext.current
    var sponsorOn by remember { mutableStateOf(YouTubeSettings.sponsorBlockEnabled(context)) }
    var categories by remember { mutableStateOf(YouTubeSettings.sponsorCategoriesOn(context)) }
    var quality by remember { mutableStateOf(YouTubeSettings.preferredHeight(context)) }
    var volumeOffset by remember { mutableStateOf(YouTubeSettings.volumeOffsetDb(context)) }
    var hiddenTabs by remember { mutableStateOf(YouTubeSettings.hiddenTabs(context)) }
    var autoplay by remember { mutableStateOf(YouTubeSettings.autoplayNext(context)) }
    var keepPlaying by remember { mutableStateOf(YouTubeSettings.keepPlayingOnBack(context)) }
    var autoSubtitles by remember { mutableStateOf(YouTubeSettings.autoSubtitles(context)) }
    var preview by remember { mutableStateOf(YouTubeSettings.previewMode(context)) }
    var sponsorNotice by remember { mutableStateOf(YouTubeSettings.sponsorNotice(context)) }
    var deTitles by remember { mutableStateOf(YouTubeSettings.deArrowTitles(context)) }
    var tabOrder by remember { mutableStateOf(YouTubeSettings.tabOrder(context)) }
    var reordering by remember { mutableStateOf(false) }
    var pickingTabs by remember { mutableStateOf(false) }
    var pickingSkips by remember { mutableStateOf(false) }
    var rememberTab by remember { mutableStateOf(YouTubeSettings.rememberLastTab(context)) }
    var deThumbs by remember { mutableStateOf(YouTubeSettings.deArrowThumbnails(context)) }
    var hideShorts by remember { mutableStateOf(YouTubeSettings.hideShorts(context)) }
    var hideWatched by remember { mutableStateOf(YouTubeSettings.hideWatched(context)) }
    var hideUpcoming by remember { mutableStateOf(YouTubeSettings.hideUpcoming(context)) }
    var codec by remember { mutableStateOf(YouTubeSettings.codecPreference(context)) }
    var audioPreference by remember { mutableStateOf(YouTubeSettings.audioPreference(context)) }
    var compatibility by remember { mutableStateOf(YouTubeSettings.compatibilityMode(context)) }
    var contentRegion by remember { mutableStateOf(YouTubeSettings.contentRegion(context)) }
    var showContentRegion by remember { mutableStateOf(false) }
    var continueWatchingHome by remember { mutableStateOf(YouTubeSettings.continueWatchingOnHome(context)) }
    var cardSize by remember { mutableStateOf(YouTubeSettings.cardSizeDp(context)) }
    var pickingCardSize by remember { mutableStateOf(false) }

    SettingsGroupCard(title = stringResource(R.string.nutube_settings_playback)) {
        if (!com.nuvio.tv.mobile.rememberIsPhoneDevice()) { // Nothing is highlighted on a touch screen
            SettingsActionRow(
                title = stringResource(R.string.nutube_settings_thumbnail_previews),
                subtitle = stringResource(R.string.nutube_settings_play_a_preview_when_you_pause_on_a),
                value = stringResource(preview.labelRes),
                onClick = {
                    preview = preview.next()
                    YouTubeSettings.setPreviewMode(context, preview)
                }
            )
        } else com.nuvio.tv.mobile.NuTubePhonePreviewsRow()
        SettingsToggleRow(
            title = stringResource(R.string.nutube_settings_automatically_select_subtitles),
            subtitle = stringResource(R.string.nutube_settings_start_nutube_videos_with_your_preferred_subtitles_when),
            checked = autoSubtitles,
            onToggle = {
                autoSubtitles = !autoSubtitles
                YouTubeSettings.setAutoSubtitles(context, autoSubtitles)
            }
        )
        SettingsActionRow(
            title = stringResource(R.string.nutube_settings_content_region),
            subtitle = stringResource(R.string.nutube_settings_the_country_whose_videos_show_in_news_and),
            value = contentRegionLabel(contentRegion),
            onClick = { showContentRegion = true }
        )
        SettingsToggleRow(
            title = stringResource(R.string.nutube_settings_autoplay_next_video),
            subtitle = stringResource(R.string.nutube_settings_when_a_video_ends_play_a_related_video),
            checked = autoplay,
            onToggle = {
                autoplay = !autoplay
                YouTubeSettings.setAutoplayNext(context, autoplay)
            }
        )
        SettingsToggleRow(
            title = stringResource(R.string.media_keep_video_playing),
            subtitle = stringResource(R.string.media_keep_video_playing_hint),
            checked = keepPlaying,
            onToggle = {
                keepPlaying = !keepPlaying
                YouTubeSettings.setKeepPlayingOnBack(context, keepPlaying)
            }
        )
        com.nuvio.tv.youtube.NuTubeStillWatchingSettingRow() // "Are you still watching?"
        com.nuvio.tv.youtube.NuTubeUprightSettingRow() // Phone only: play upright, like the YouTube app
        com.nuvio.tv.launcher.PipSizeSettingRow()
        if (advanced) {
            SettingsActionRow(
                title = stringResource(R.string.nutube_settings_device_compatibility),
                subtitle = YouTubeSettings.compatibilityDescription(context, compatibility),
                value = YouTubeSettings.compatibilityLabel(context, compatibility),
                onClick = {
                    val next = when (compatibility) {
                        "auto" -> "on"
                        "on" -> "off"
                        else -> "auto"
                    }
                    YouTubeSettings.setCompatibilityMode(context, next)
                    compatibility = next
                }
            )
            SettingsActionRow(
                title = stringResource(R.string.nutube_settings_video_format),
                subtitle = if (YouTubeSettings.compatibilityActive(context))
                    stringResource(R.string.nutube_codec_sub_compat)
                else stringResource(R.string.nutube_codec_sub),
                value = YouTubeSettings.codecLabel(context, codec),
                onClick = {
                    val before = compatibility
                    val choices = YouTubeSettings.codecChoices
                    codec = choices[(choices.indexOf(codec).coerceAtLeast(0) + 1) % choices.size]
                    YouTubeSettings.setCodecPreference(context, codec)
                    YouTubeSettings.onUserSelectedCodec(context, codec)
                    compatibility = YouTubeSettings.compatibilityMode(context)
                    if (before != "off" && compatibility == "off") {
                        Toast.makeText(
                            context,
                            context.getString(R.string.nutube_compat_off_codec),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            )
        }
        SettingsActionRow(
            title = stringResource(R.string.nutube_settings_audio_preference),
            subtitle = YouTubeSettings.audioPreferenceDescription(context, audioPreference),
            value = YouTubeSettings.audioPreferenceLabel(context, audioPreference),
            onClick = {
                val choices = YouTubeSettings.audioPreferenceChoices
                audioPreference = choices[(choices.indexOf(audioPreference).coerceAtLeast(0) + 1) % choices.size]
                YouTubeSettings.setAudioPreference(context, audioPreference)
            }
        )
        SettingsActionRow(
            title = stringResource(R.string.nutube_settings_default_quality),
            subtitle = if (quality <= 0 && YouTubeSettings.compatibilityActive(context))
                stringResource(R.string.nutube_quality_sub_auto, YouTubeSettings.compatibilityMaxHeight(context))
            else stringResource(R.string.nutube_quality_sub),
            value = YouTubeSettings.qualityLabel(context, quality),
            onClick = {
                val before = compatibility
                val choices = YouTubeSettings.qualityCycle(context)
                quality = choices[(choices.indexOf(quality).coerceAtLeast(0) + 1) % choices.size]
                YouTubeSettings.setPreferredHeight(context, quality)
                YouTubeSettings.onUserSelectedQuality(context, quality)
                compatibility = YouTubeSettings.compatibilityMode(context)
                when {
                    before != "off" && compatibility == "off" ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.nutube_compat_off_quality),
                            Toast.LENGTH_SHORT,
                        ).show()
                    before == "off" && compatibility == "auto" && quality <= 0 ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.nutube_compat_back_auto),
                            Toast.LENGTH_SHORT,
                        ).show()
                }
            }
        )
        if (advanced) {
            SettingsActionRow(
                title = stringResource(R.string.nutube_settings_volume_offset),
                subtitle = stringResource(R.string.nutube_settings_makes_nutube_quieter_or_louder_than_the_other),
                value = YouTubeSettings.volumeOffsetLabel(volumeOffset),
                onClick = {
                    val choices = YouTubeSettings.volumeOffsetChoices
                    volumeOffset = choices[(choices.indexOf(volumeOffset).coerceAtLeast(0) + 1) % choices.size]
                    YouTubeSettings.setVolumeOffsetDb(context, volumeOffset)
                }
            )
        }
    }

    SettingsGroupCard(
        title = stringResource(R.string.nutube_settings_sponsorblock),
        subtitle = stringResource(R.string.nutube_settings_skips_parts_of_videos_that_viewers_have_marked)
    ) {
        SettingsToggleRow(
            title = stringResource(R.string.nutube_settings_skip_marked_segments),
            subtitle = stringResource(R.string.nutube_settings_jumps_past_them_and_shows_what_was_skipped),
            checked = sponsorOn,
            onToggle = {
                sponsorOn = !sponsorOn
                YouTubeSettings.setSponsorBlockEnabled(context, sponsorOn)
            }
        )
        if (sponsorOn) {
            com.nuvio.tv.youtube.NuTubeSponsorChoiceRows() // Per kind: ask or skip; and the Highlight
            SettingsToggleRow(
                title = stringResource(R.string.nutube_settings_show_a_notice_when_skipping),
                subtitle = stringResource(R.string.nutube_skip_notice_sub),
                checked = sponsorNotice,
                onToggle = {
                    sponsorNotice = !sponsorNotice
                    YouTubeSettings.setSponsorNotice(context, sponsorNotice)
                }
            )
        }
        if (sponsorOn) {
            SettingsActionRow(
                title = stringResource(R.string.nutube_settings_what_to_skip),
                subtitle = stringResource(R.string.nutube_settings_pick_which_kinds_of_marked_segments_are_skipped),
                value = stringResource(R.string.nutube_x_of_y, YouTubeSettings.sponsorCategories.count { it.first in categories }, YouTubeSettings.sponsorCategories.size),
                onClick = { pickingSkips = true }
            )
        }
    }

    SettingsGroupCard(title = stringResource(R.string.nutube_settings_header)) {
        SettingsToggleRow(
            title = stringResource(R.string.youtube_settings_continue_watching_on_home),
            subtitle = stringResource(R.string.youtube_settings_continue_watching_on_home_desc),
            checked = continueWatchingHome,
            onToggle = {
                continueWatchingHome = !continueWatchingHome
                YouTubeSettings.setContinueWatchingOnHome(context, continueWatchingHome)
            }
        )
        SettingsActionRow(
            title = stringResource(R.string.nutube_card_size),
            subtitle = stringResource(R.string.nutube_card_size_desc),
            value = cardSizeChoices().first { it.value == cardSize }.title,
            onClick = { pickingCardSize = true }
        )
    }

    SettingsGroupCard(
        title = stringResource(R.string.nutube_settings_tabs),
        subtitle = stringResource(R.string.nutube_settings_choose_which_tabs_show_along_the_top_of)
    ) {
        SettingsToggleRow(
            title = stringResource(R.string.nutube_settings_open_on_the_last_tab_used),
            subtitle = stringResource(R.string.nutube_settings_off_the_page_always_opens_on_the_first),
            checked = rememberTab,
            onToggle = {
                rememberTab = !rememberTab
                YouTubeSettings.setRememberLastTab(context, rememberTab)
            }
        )
        SettingsActionRow(
            title = stringResource(R.string.nutube_settings_change_the_order),
            subtitle = stringResource(R.string.nutube_settings_pick_a_tab_then_move_it_up_or),
            onClick = { reordering = true }
        )
        if (reordering) {
            // A Nuvio dialog over the page, not rows in the middle of the scrolling settings.
            OrderEditor(
                title = stringResource(R.string.nutube_settings_change_the_order),
                subtitle = stringResource(com.nuvio.tv.mobile.touchHint(R.string.launcher_mx_tab_order_hint, R.string.nutube_tab_order_hint_touch)),
                order = tabOrder,
                label = { stringResource(it.titleRes) },
                isHidden = { it.name in hiddenTabs },
                onChange = {
                    tabOrder = it
                    YouTubeSettings.setTabOrder(context, it)
                },
                onDone = { reordering = false }
            )
        }
        SettingsActionRow(
            title = stringResource(R.string.nutube_settings_shown_tabs),
            subtitle = stringResource(R.string.nutube_settings_pick_which_tabs_show_along_the_top),
            value = stringResource(R.string.nutube_x_of_y, tabOrder.count { it.name !in hiddenTabs }, tabOrder.size),
            onClick = { pickingTabs = true }
        )
    }

    SettingsGroupCard(
        title = stringResource(R.string.nutube_settings_feeds),
        subtitle = stringResource(R.string.nutube_settings_leave_things_out_of_the_nutube_page_history)
    ) {
        com.nuvio.tv.youtube.NuTubeHiddenRowsSettingRow() // Home rows hidden from a card's menu
        SettingsToggleRow(
            title = stringResource(R.string.nutube_settings_hide_shorts),
            subtitle = stringResource(R.string.nutube_settings_short_vertical_videos),
            checked = hideShorts,
            onToggle = {
                hideShorts = !hideShorts
                YouTubeSettings.setHideShorts(context, hideShorts)
            }
        )
        SettingsToggleRow(
            title = stringResource(R.string.nutube_settings_hide_watched_videos),
            subtitle = stringResource(R.string.nutube_settings_videos_you_ve_mostly_watched_on_this_device),
            checked = hideWatched,
            onToggle = {
                hideWatched = !hideWatched
                YouTubeSettings.setHideWatched(context, hideWatched)
            }
        )
        SettingsToggleRow(
            title = stringResource(R.string.nutube_settings_hide_upcoming_videos),
            subtitle = stringResource(R.string.nutube_settings_premieres_and_streams_that_haven_t_started_which),
            checked = hideUpcoming,
            onToggle = {
                hideUpcoming = !hideUpcoming
                YouTubeSettings.setHideUpcoming(context, hideUpcoming)
            }
        )
    }

    if (advanced) SettingsGroupCard(
        title = stringResource(R.string.nutube_settings_dearrow),
        subtitle = stringResource(R.string.nutube_settings_community_written_titles_and_thumbnails_in_place_of)
    ) {
        SettingsToggleRow(
            title = stringResource(R.string.nutube_settings_better_titles),
            subtitle = stringResource(R.string.nutube_settings_plain_titles_where_the_community_has_written_one),
            checked = deTitles,
            onToggle = {
                deTitles = !deTitles
                YouTubeSettings.setDeArrowTitles(context, deTitles)
            }
        )
        SettingsToggleRow(
            title = stringResource(R.string.nutube_settings_better_thumbnails),
            subtitle = stringResource(R.string.nutube_settings_thumbnails_picked_from_the_video_itself),
            checked = deThumbs,
            onToggle = {
                deThumbs = !deThumbs
                YouTubeSettings.setDeArrowThumbnails(context, deThumbs)
            }
        )
    }

    if (pickingTabs) {
        SettingsMultiChoiceDialog(
            title = stringResource(R.string.nutube_settings_shown_tabs),
            subtitle = stringResource(R.string.nutube_settings_at_least_one_tab_has_to_stay_on),
            options = tabOrder.map { tab ->
                SettingsPickerOption(tab, stringResource(tab.titleRes), description = if (tab.needsSignIn) stringResource(R.string.nutube_needs_account) else null)
            },
            selectedValues = tabOrder.filter { it.name !in hiddenTabs },
            onValuesSelected = { shown ->
                if (shown.isNotEmpty()) {
                    tabOrder.forEach { YouTubeSettings.setTabVisible(context, it, it in shown) }
                    hiddenTabs = YouTubeSettings.hiddenTabs(context)
                }
                pickingTabs = false
            },
            onDismiss = { pickingTabs = false }
        )
    }

    if (pickingSkips) {
        SettingsMultiChoiceDialog(
            title = stringResource(R.string.nutube_settings_what_to_skip),
            options = YouTubeSettings.sponsorCategories.map { (key, label) -> SettingsPickerOption(key, stringResource(label)) },
            selectedValues = YouTubeSettings.sponsorCategories.map { it.first }.filter { it in categories },
            onValuesSelected = { keys ->
                YouTubeSettings.sponsorCategories.forEach { (key, _) -> YouTubeSettings.setSponsorCategory(context, key, key in keys) }
                categories = YouTubeSettings.sponsorCategoriesOn(context)
                pickingSkips = false
            },
            onDismiss = { pickingSkips = false }
        )
    }

    if (pickingCardSize) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.nutube_card_size),
            subtitle = stringResource(R.string.nutube_card_size_desc),
            options = cardSizeChoices(),
            selectedValue = cardSize,
            onOptionSelected = { width ->
                cardSize = width
                YouTubeSettings.setCardSizeDp(context, width)
                pickingCardSize = false
            },
            onDismiss = { pickingCardSize = false }
        )
    }

    if (showContentRegion) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.nutube_settings_content_region),
            subtitle = stringResource(R.string.nutube_settings_which_country_s_videos_appear_in_news_and),
            options = contentRegionChoices(),
            selectedValue = contentRegion,
            onOptionSelected = { region ->
                contentRegion = region
                YouTubeSettings.setContentRegion(context, region)
                YouTubeContentRegion.apply(context)
                showContentRegion = false
            },
            onDismiss = { showContentRegion = false }
        )
    }
}

/** Nuvio's six poster widths (Settings > Layout), plus "Same as Home" to follow the Continue Watching row. */
@Composable
private fun cardSizeChoices(): List<SettingsPickerOption<Int>> = listOf(
    SettingsPickerOption(0, stringResource(R.string.nutube_card_size_home)),
    SettingsPickerOption(104, stringResource(R.string.layout_preset_compact)),
    SettingsPickerOption(112, stringResource(R.string.layout_preset_dense)),
    SettingsPickerOption(120, stringResource(R.string.layout_preset_standard)),
    SettingsPickerOption(126, stringResource(R.string.layout_preset_balanced)),
    SettingsPickerOption(134, stringResource(R.string.layout_preset_comfort)),
    SettingsPickerOption(140, stringResource(R.string.layout_preset_large))
)

private fun contentRegionChoices(): List<SettingsPickerOption<String>> =
    (listOf(SettingsPickerOption("", "Automatic (device)")) +
        Locale.getISOCountries()
            .map { code ->
                SettingsPickerOption(code, runCatching {
                    Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.getDefault())
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: code)
            })
        .sortedBy { it.title }

private fun contentRegionLabel(region: String): String =
    if (region.isBlank()) "Automatic"
    else runCatching {
        Locale.Builder().setRegion(region).build().getDisplayCountry(Locale.getDefault())
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: region
