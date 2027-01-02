package com.nuvio.tv.ui.screens.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.apps.AppNameMode
import com.nuvio.tv.core.apps.AppTileShape
import com.nuvio.tv.core.apps.AppsBackdropMode
import com.nuvio.tv.core.apps.AppsRowOrientation
import com.nuvio.tv.core.apps.AppsRowSize
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.DeviceLocalPlayerPreferences
import com.nuvio.tv.data.local.DiscoverStore
import com.nuvio.tv.data.local.NightMode
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.domain.model.DiscoverSettings
import com.nuvio.tv.launcher.NowPlayingControl
import com.nuvio.tv.launcher.PopOutPart
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.sports.SportsRepository
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sync.LauncherSettingsSync
import com.nuvio.tv.livetv.thumbs.SeekThumbSettings
import com.nuvio.tv.settings.sharing.MediaSharing
import com.nuvio.tv.settings.sharing.SharingCatalog
import com.nuvio.tv.ui.screens.home.HomeTopBarOrder
import com.nuvio.tv.ui.screens.home.LauncherClockFormat
import com.nuvio.tv.ui.screens.home.LauncherClockVisibility
import com.nuvio.tv.ui.screens.player.audiosync.AudioSamplingMode
import com.nuvio.tv.ui.screens.player.audiosync.AudioSyncSettings
import com.nuvio.tv.ui.screens.player.autosync.AutoSyncPreferences
import com.nuvio.tv.youtube.NuTubeStillWatching
import com.nuvio.tv.youtube.YouTubeSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** What "Reset This Page" puts back on one page. Everything else that is stored next to it stays. */
private class PageSettings(
    /** Live TV's own settings, from the defaults. */
    val live: ((now: LiveTvSettings, new: LiveTvSettings) -> LiveTvSettings)? = null,
    /** A profile's store to the settings in it to forget. */
    val stores: Map<String, List<String>> = emptyMap(),
    /** A launcher file (LauncherSettingsSync) to the settings in it, each with what it is on a new TV. */
    val files: Map<String, Map<String, Any>> = emptyMap(),
    /** The guide has to be read again for these. */
    val listings: Boolean = false
)

/** Puts the settings of one page back as they came. Sign-ins, keys, playlists, favorites, rows, lists and languages stay. */
internal class PageDefaults @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val profiles: ProfileManager,
    private val factory: ProfileDataStoreFactory,
    private val live: LiveTvPreferences,
    private val channels: LiveTvRepository,
    private val sports: SportsRepository,
    private val discover: DiscoverStore,
    private val devicePlayer: DeviceLocalPlayerPreferences
) {
    suspend fun reset(entry: String) {
        val page = PAGES[entry] ?: return
        val profile = profiles.activeProfileId.value
        page.live?.let { change -> live.updateSettings { change(it, LiveTvSettings()) } }
        for ((store, names) in page.stores) factory.get(profile, store).forget(names)
        if (page.files.isNotEmpty()) LauncherSettingsSync.reset(context, page.files)
        if (page.listings) channels.refreshEpgOnly()
        when (entry) {
            SideMenuPages.SPORTS -> sports.updateSettings { it.withNewChoices() }
            SideMenuPages.DISCOVER -> discover.update { DiscoverSettings(savedSlices = it.savedSlices, shelfCountry = it.shelfCountry) }
            SideMenuPages.MUSIC -> resetMusic()
            SettingsCategory.PLAYBACK.name -> resetPlayer()
        }
    }

    private fun resetMusic() = MediaSharing.fields.filter { "download" !in it.key }.forEach {
        MediaSharing.preferences(context, MediaSharing.MUSIC, it.key, ActiveProfile.id).edit().remove(it.key).apply()
    }

    /** What the player has outside its own store. */
    private suspend fun resetPlayer() {
        val names = SharingCatalog.byOwner.getValue("global:device_player").map { it.key }
        devicePlayer.store.forget(names)
        val previews = SeekThumbSettings.Values()
        SeekThumbSettings.restore(context, previews.enabled, null, previews.whenToMake, previews.storageMb)
        AutoSyncPreferences.setEnabled(context, true)
        AutoSyncPreferences.setSyncToleranceMs(context, AutoSyncPreferences.DEFAULT_SYNC_TOLERANCE_MS)
        AudioSyncSettings.setFallbackEnabled(false)
        AudioSyncSettings.setSamplingMode(AudioSamplingMode.LOW)
    }

    /** Those of [names] that Setup Sync would bring back are written down as on a new TV ([WRITTEN_DOWN]), the others are taken away. */
    private suspend fun DataStore<Preferences>.forget(names: Collection<String>) {
        edit { saved ->
            for (key in saved.asMap().keys.filter { it.name in names }) {
                saved.remove(key)
                when (val value = WRITTEN_DOWN[key.name]) {
                    is Boolean -> saved[booleanPreferencesKey(key.name)] = value
                    is Int -> saved[intPreferencesKey(key.name)] = value
                    is String -> saved[stringPreferencesKey(key.name)] = value
                }
            }
        }
    }

    companion object {
        /** TvSettingsFields that are on a page here. */
        private val WRITTEN_DOWN: Map<String, Any> = mapOf(
            "auto_switch_internal_player_on_error" to false, "use_libass" to true, "persist_audio_amplification" to false, "remember_audio_delay_per_device" to true,
            "exo_chapters_enabled" to false, "chapter_title_enabled" to true, "external_player_forward_subtitles" to false, "external_player_send_skip_segments" to false,
            "enable_http2" to PlayerSettings.DEFAULT_ENABLE_HTTP2, "enable_buffer_logs" to false, "resize_mode" to 0,
            "player_preference" to PlayerPreference.INTERNAL.name, "night_mode" to NightMode.OFF.settingValue,
            "transparent_letterbox" to false, "player_stats_hud_enabled" to false
        )

        /** There is something to put back on the page of [entry]: not on one that is only accounts, lists or help. */
        fun has(entry: String) = entry in PAGES

        private const val LAYOUT = "layout_settings"

        private val PAGES: Map<String, PageSettings> by lazy {
            mapOf(
                PopOutPart.SIDEBAR.id to PageSettings(
                    live = { now, new -> now.copy(sideMenuLine = new.sideMenuLine, sideMenuNuTubeLine = new.sideMenuNuTubeLine, sideMenuFit = new.sideMenuFit) },
                    stores = mapOf(
                        LAYOUT to listOf("modern_sidebar_enabled", "glass_sidepanel_enabled", "modern_sidebar_blur_enabled", "sidebar_collapsed_by_default"),
                        "theme_settings" to listOf("settings_skin")
                    ),
                    files = mapOf("launcher_menu_logo" to mapOf("shown" to false))
                ),
                PopOutPart.QUICK_SETTINGS.id to PageSettings(
                    files = mapOf(
                        "launcher_clock" to mapOf("mode" to LauncherClockFormat.Mode.AUTO.name, HomeTopBarOrder.KEY to "", "panel_tile_order" to "", "panel_hidden_tiles" to "") +
                            LauncherClockVisibility.Spot.entries.associate { it.key to it.hiddenByStock },
                        "launcher_weather" to mapOf("units" to "auto")
                    )
                ),
                PopOutPart.NOW_PLAYING.id to PageSettings(
                    files = mapOf(
                        "launcher_now_playing" to mapOf(
                            "card_on_home" to true, "resume_after_video" to false, "playing_dots" to true, "playing_app_in_menu" to true,
                            "card_controls" to NowPlayingControl.entries.filter { it.onByDefault }.joinToString(",") { it.name }
                        ),
                        "launcher_home_sports" to mapOf("card_on_home" to true)
                    )
                ),
                SettingsCategory.APPEARANCE.name to PageSettings(
                    stores = mapOf(
                        "theme_settings" to listOf("amoled_mode", "amoled_surfaces_mode", "selected_theme", "custom_theme_colors", "selected_font", "launcher_skin"),
                        "ambient_mode_settings" to listOf("ambient_enabled", "ambient_timeout_minutes", "ambient_show_during_music")
                    )
                ),
                PopOutPart.CARDS.id to PageSettings(stores = mapOf(LAYOUT to listOf("page_cards"))),
                PopOutPart.CARD_DEPTH.id to PageSettings(stores = mapOf(LAYOUT to SharingCatalog.byOwner.getValue("profile:$LAYOUT").map { it.key }.filter { it.startsWith("card_depth_") })),
                PopOutPart.CUSTOM_POSTERS.id to PageSettings(stores = mapOf(LAYOUT to listOf("custom_poster_enabled_screens", "custom_poster_url_pattern"))),
                SettingsCategory.LAYOUT.name to PageSettings(
                    stores = mapOf(
                        LAYOUT to listOf(
                            "detail_season_posters_enabled", "blur_unwatched_episodes", "detail_page_trailer_button_enabled", "prefer_external_meta_addon_detail",
                            "show_full_release_date", "episode_options_overlay_style", "detail_imdb_ratings_visibility"
                        ),
                        "trailer_settings" to SharingCatalog.byOwner.getValue("profile:trailer_settings").map { it.key },
                        "stream_badge_settings" to listOf("player_badge_source", "show_addon_logo", "show_badges_in_player", "show_file_size_badges", "stream_badge_placement")
                    )
                ),
                SideMenuPages.HOME to PageSettings(
                    stores = mapOf(
                        LAYOUT to listOf(
                            "selected_layout", "modern_hero_landing", "hero_landing_centred_row", "modern_hero_full_screen_backdrop", "classic_focus_gradient_enabled",
                            "hero_section_enabled", "catalog_addon_name_enabled", "catalog_type_suffix_enabled", "modern_poster_labels_enabled", "poster_labels_enabled",
                            "hide_unreleased_content", "home_imdb_ratings_visibility", "hero_description_auto_scroll_enabled",
                            "continue_watching_enabled", "continue_watching_card_style", "use_episode_thumbnails_in_cw", "blur_continue_watching_next_up",
                            "next_up_from_furthest_episode", "show_unaired_next_up", "show_premieres_in_cw", "continue_watching_click_action", "continue_watching_sort_mode",
                            "focused_poster_backdrop_expand_enabled", "focused_poster_backdrop_expand_delay_seconds", "focused_poster_backdrop_trailer_enabled",
                            "focused_poster_backdrop_trailer_muted", "focused_poster_backdrop_trailer_playback_target", "focused_poster_trailer_continue_in_details",
                            "poster_card_width_dp", "poster_card_height_dp", "poster_card_corner_radius_dp", "modern_landscape_posters_enabled",
                            "always_show_landscape_clearlogo", "show_library_badge"
                        )
                    ),
                    files = mapOf("launcher_home_size" to mapOf("interface_percent" to 100, "text_percent" to 100))
                ),
                SideMenuPages.APPS to PageSettings(
                    files = mapOf(
                        "launcher_app_tile_shape" to mapOf(
                            "shape" to AppTileShape.CIRCLE.key, "menu_shape" to AppTileShape.PILL.key, "row_size_v2" to AppsRowSize.BALANCED.key,
                            "row_orientation" to AppsRowOrientation.LANDSCAPE.key, "name_mode" to AppNameMode.FOCUSED.key
                        ),
                        "launcher_apps_row" to mapOf("shown_on_home" to true),
                        "launcher_apps_row_backdrop" to mapOf("mode" to AppsBackdropMode.GLOW.key)
                    )
                ),
                SideMenuPages.SEARCH to PageSettings(live = { now, new ->
                    now.copy(
                        searchOrder = new.searchOrder, searchPreview = new.searchPreview, searchResultsView = new.searchResultsView,
                        searchStartGuide = new.searchStartGuide, searchStartOnDemand = new.searchStartOnDemand
                    )
                }),
                SideMenuPages.CALENDAR to PageSettings(live = { now, new ->
                    now.copy(
                        calendarUpcomingRow = new.calendarUpcomingRow, calendarNewEpisodeCards = new.calendarNewEpisodeCards, calendarHideSpoilers = new.calendarHideSpoilers,
                        calendarSkipNewsTalk = new.calendarSkipNewsTalk, calendarSports = new.calendarSports, calendarView = new.calendarView,
                        calendarOkAction = new.calendarOkAction, calendarHideWatched = new.calendarHideWatched
                    )
                }),
                SideMenuPages.LIVE_TV to PageSettings(live = { now, new -> now.guideLook(new).watching(new) }),
                PopOutPart.LIVE_GUIDE.id to PageSettings(listings = true, live = { now, new ->
                    now.copy(epgRefreshHours = new.epgRefreshHours, epgPastHours = new.epgPastHours, epgFutureDays = new.epgFutureDays)
                }),
                PopOutPart.LIVE_INFO.id to PageSettings(live = { now, new ->
                    now.copy(showProgramDetails = new.showProgramDetails, guideInfoHidden = new.guideInfoHidden, showPlaylistInInfo = new.showPlaylistInInfo)
                }),
                PopOutPart.LIVE_WATCHING.id to PageSettings(live = { now, new -> now.player(new) }),
                PopOutPart.LIVE_HOME.id to PageSettings(live = { now, new ->
                    now.copy(
                        launcherCardShape = new.launcherCardShape, homeRowSource = new.homeRowSource, homeRowTitle = new.homeRowTitle, homeRowSort = new.homeRowSort,
                        homeRowHidePlaceholders = new.homeRowHidePlaceholders, homeRowOpensGuide = new.homeRowOpensGuide, homeRowShowNext = new.homeRowShowNext,
                        homeRowCompact = new.homeRowCompact, onDemandInStreams = new.onDemandInStreams, onDemandStreamsPosition = new.onDemandStreamsPosition,
                        onDemandAutoPlay = new.onDemandAutoPlay
                    )
                }),
                SideMenuPages.SPORTS to PageSettings(),
                SideMenuPages.DISCOVER to PageSettings(),
                SideMenuPages.MUSIC to PageSettings(),
                SideMenuPages.ON_DEMAND to PageSettings(live = { now, new ->
                    now.copy(
                        onDemandAddonPosters = new.onDemandAddonPosters, onDemandPlayDirect = new.onDemandPlayDirect, vodDefaultSort = new.vodDefaultSort,
                        vodHideNonEnglish = new.vodHideNonEnglish, vodMergeDuplicates = new.vodMergeDuplicates
                    )
                }),
                SideMenuPages.RECORDINGS to PageSettings(live = { now, new ->
                    now.copy(
                        autoSkipCommercials = new.autoSkipCommercials, detectCommercials = new.detectCommercials, showCommercialSkip = new.showCommercialSkip,
                        recordingKeepDays = new.recordingKeepDays, recordingOptimization = new.recordingOptimization, recordingSpaceRule = new.recordingSpaceRule,
                        recordPreMinutes = new.recordPreMinutes, recordPostMinutes = new.recordPostMinutes
                    )
                }),
                SideMenuPages.YOUTUBE to PageSettings(
                    files = mapOf(
                        "youtube_settings" to YouTubeSettings.newTvChoices(),
                        "nutube_sponsor_choices" to mapOf("ask_categories" to emptySet<String>(), "offer_highlight" to true),
                        "nutube_still_watching" to mapOf("ask_after_hours" to NuTubeStillWatching.DEFAULT_HOURS)
                    )
                ),
                SettingsCategory.PLAYBACK.name to PageSettings(stores = mapOf("player_settings" to SharingCatalog.byOwner.getValue("profile:player_settings").map { it.key }))
            )
        }
    }
}

/** How the guide looks: the same rows as LiveTvGuideLayoutRows. */
private fun LiveTvSettings.guideLook(new: LiveTvSettings) = copy(
    guideBackdrop = new.guideBackdrop, modernFlags = new.modernFlags, modernSize = new.modernSize, use24HourClock = new.use24HourClock,
    detailedGuideRows = new.detailedGuideRows, markPlayingChannel = new.markPlayingChannel, resumeLastInPreview = new.resumeLastInPreview,
    showChannelLogos = new.showChannelLogos, showChannelNames = new.showChannelNames, showChannelNumbers = new.showChannelNumbers,
    showEpisodeNumbers = new.showEpisodeNumbers, showNowLine = new.showNowLine, showPosters = new.showPosters, showPreview = new.showPreview,
    showProgramTimes = new.showProgramTimes, showQualityBadges = new.showQualityBadges, smallHeader = new.smallHeader, twoLineChannelNames = new.twoLineChannelNames
)

/** What happens when a channel is picked: the same rows as LiveTvWatchingRows. */
private fun LiveTvSettings.watching(new: LiveTvSettings) = copy(
    autoPlayLastChannel = new.autoPlayLastChannel, browseByChannelName = new.browseByChannelName, channelSurf = new.channelSurf, groupsOnHoldLeft = new.groupsOnHoldLeft,
    homePreviewMinutes = new.homePreviewMinutes, infoBannerSeconds = new.infoBannerSeconds, keepLiveOnHome = new.keepLiveOnHome, modernFullBar = new.modernFullBar,
    muteHomePreview = new.muteHomePreview, openFullscreenOnSelect = new.openFullscreenOnSelect, openGroup = new.openGroup, openLiveTvTab = new.openLiveTvTab,
    overlayKeepOpen = new.overlayKeepOpen, overlayMode = new.overlayMode, overlayShowDetails = new.overlayShowDetails, panelBackground = new.panelBackground,
    previewHomeChannels = new.previewHomeChannels, reverseZap = new.reverseZap, showFrameRate = new.showFrameRate, simpleLiveTv = new.simpleLiveTv, zapMode = new.zapMode
)

/** Live TV's picture, sound, clock and buffer. */
private fun LiveTvSettings.player(new: LiveTvSettings) = copy(
    clockMode = new.clockMode, clockPosition = new.clockPosition, clockSize = new.clockSize, clockOpacity = new.clockOpacity, clockBackground = new.clockBackground,
    captionsByDefault = new.captionsByDefault, subtitleAppearance = new.subtitleAppearance, audioPassthrough = new.audioPassthrough, frameRateMode = new.frameRateMode,
    matchResolution = new.matchResolution, timeshiftEnabled = new.timeshiftEnabled, rewindAlways = new.rewindAlways, timeshiftMinutes = new.timeshiftMinutes,
    catchupCache = new.catchupCache, bufferSize = new.bufferSize, adaptiveLiveBufferEnabled = new.adaptiveLiveBufferEnabled, autoReconnect = new.autoReconnect,
    autoBackupChannel = new.autoBackupChannel
)

/** Without the teams, leagues, channels and key someone set up. */
private fun SportsSettings.withNewChoices() = SportsSettings().let { new ->
    copy(
        hideScores = new.hideScores, scoreDelaySeconds = new.scoreDelaySeconds, scoreOnInfoBar = new.scoreOnInfoBar, cornerCard = new.cornerCard,
        pinnedScores = new.pinnedScores, goalPopups = new.goalPopups, bestChannelFirst = new.bestChannelFirst, gameAutoplayChoice = new.gameAutoplayChoice,
        gameAutoplayChecks = new.gameAutoplayChecks, remindMyTeams = new.remindMyTeams, remindMinutes = new.remindMinutes, autoSwitch = new.autoSwitch,
        scoringAlerts = new.scoringAlerts, onlyOnMyChannels = new.onlyOnMyChannels, includeHiddenGroups = new.includeHiddenGroups, videoWindow = new.videoWindow,
        cardDesign = new.cardDesign, showHighlights = new.showHighlights, showCondensed = new.showCondensed
    )
}
