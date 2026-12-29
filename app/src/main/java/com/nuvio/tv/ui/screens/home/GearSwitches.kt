package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppsRowVisibility
import com.nuvio.tv.core.launcher.NavigationSounds
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.HomeCatalogSettingsSyncService
import com.nuvio.tv.data.local.*
import com.nuvio.tv.domain.model.HomeImdbRatingsVisibility
import com.nuvio.tv.launcher.LauncherMenuLogo
import com.nuvio.tv.launcher.LauncherNowPlayingSettings
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.sports.SportsRepository
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.thumbs.SeekThumbSettings
import com.nuvio.tv.livetv.ui.BarPart
import com.nuvio.tv.livetv.ui.GuideInfoPart
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.music.MusicSettings
import com.nuvio.tv.ui.screens.settings.SettingsSearchResult
import com.nuvio.tv.youtube.YouTubeSettings
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** An on/off setting the gear panel can switch by itself: whether it's on, and changing that. */
internal class GearSwitch(val on: Flow<Boolean>, val set: suspend (Boolean) -> Unit)

/**
 * The settings the gear panel switches in place, each doing just what its row in Settings does. One that asks something
 * first, restarts the app, sits behind a lock or only counts together with another setting isn't here on purpose: its
 * tile opens Settings.
 */
@Singleton
internal class GearSwitches @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val live: LiveTvPreferences,
    private val liveRepository: LiveTvRepository,
    private val sports: SportsRepository,
    private val layout: LayoutPreferenceDataStore,
    private val catalogSync: HomeCatalogSettingsSyncService,
    private val player: PlayerSettingsDataStore,
    private val devicePlayer: DeviceLocalPlayerPreferences,
    private val trailers: TrailerSettingsDataStore,
    private val badges: StreamBadgeSettingsDataStore,
    private val ambient: AmbientModeDataStore,
    private val theme: ThemeDataStore,
    private val profiles: ProfileManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val byLabel = mutableMapOf<Int, GearSwitch>()
    /** Rows whose name isn't a string resource, by that name. */
    private val byName = mutableMapOf<String, GearSwitch>()

    init {
        liveTv()
        sports()
        homeAndMenu()
        details()
        player()
        launcher()
    }

    fun find(setting: SettingsSearchResult): GearSwitch? =
        setting.titleRes?.let(byLabel::get) ?: byName[setting.stableTitle].takeIf { setting.titleRes == null }

    internal val labels: Set<Int> get() = byLabel.keys
    internal val names: Set<String> get() = byName.keys

    /** Switches it over. Not tied to the panel, which may close before it's saved. */
    fun toggle(switch: GearSwitch) {
        scope.launch { switch.set(!switch.on.first()) }
    }

    private fun add(@StringRes label: Int, on: Flow<Boolean>, set: suspend (Boolean) -> Unit) {
        byLabel[label] = GearSwitch(on, set)
    }

    private fun liveSwitch(on: (LiveTvSettings) -> Boolean, set: LiveTvSettings.(Boolean) -> LiveTvSettings) =
        GearSwitch(live.settings.map { on(it) }) { value -> live.updateSettings { it.set(value) } }

    private fun live(@StringRes label: Int, on: (LiveTvSettings) -> Boolean, set: LiveTvSettings.(Boolean) -> LiveTvSettings) {
        byLabel[label] = liveSwitch(on, set)
    }

    private fun live(name: String, on: (LiveTvSettings) -> Boolean, set: LiveTvSettings.(Boolean) -> LiveTvSettings) {
        byName[name] = liveSwitch(on, set)
    }

    /** One line of the guide's info panel. */
    private fun guideInfo(@StringRes label: Int, part: String) = live(label, { part !in BarPart.parse(it.guideInfoHidden) }) { shown ->
        val hidden = BarPart.parse(guideInfoHidden)
        copy(guideInfoHidden = BarPart.join(if (shown) hidden - part else hidden + part))
    }

    private fun sport(name: String, on: (SportsSettings) -> Boolean, set: SportsSettings.(Boolean) -> SportsSettings) {
        byName[name] = GearSwitch(sports.settings.map { on(it) }) { value -> sports.updateSettings { it.set(value) } }
    }

    private fun play(@StringRes label: Int, on: (PlayerSettings) -> Boolean, set: suspend PlayerSettingsDataStore.(Boolean) -> Unit) =
        add(label, player.playerSettings.map { on(it) }) { player.set(it) }

    private fun liveTv() {
        live(R.string.iptv_settings_show_update_banners, { it.showImportProgress }) { copy(showImportProgress = it) }
        // Channels
        live(R.string.iptv_settings_also_clean_group_names, { it.cleanGroupNames }) { copy(cleanGroupNames = it) }
        live(R.string.iptv_settings_clean_vod_group_names, { it.cleanVodGroupNames }) { copy(cleanVodGroupNames = it) }
        add(R.string.iptv_settings_hide_stray_entries, live.settings.map { it.hideStrayEntries }) { on ->
            live.updateSettings { it.copy(hideStrayEntries = on) }
            liveRepository.rebuildChannelList()
        }
        live(R.string.iptv_settings_show_favorites, { it.showFavoritesGroup }) { copy(showFavoritesGroup = it) }
        live(R.string.iptv_settings_show_recently_watched, { it.showRecentGroup }) { copy(showRecentGroup = it) }
        live(R.string.iptv_settings_show_all_channels, { it.showAllChannelsGroup }) { copy(showAllChannelsGroup = it) }
        live(R.string.iptv_settings_group_by_playlist, { it.groupPlaylistHeadings }) { copy(groupPlaylistHeadings = it) }
        live(R.string.iptv_settings_show_channel_counts, { it.showGroupCounts }) { copy(showGroupCounts = it) }
        live(R.string.iptv_group_duplicate_channels, { it.groupDuplicateChannels }) { copy(groupDuplicateChannels = it) }
        live(R.string.iptv_settings_number_channels_1_2_3_in_each_group, { it.sequentialNumbers }) { copy(sequentialNumbers = it) }
        // On demand
        live(R.string.iptv_settings_merge_duplicates, { it.vodMergeDuplicates }) { copy(vodMergeDuplicates = it) }
        live(R.string.iptv_settings_hide_non_english_titles, { it.vodHideNonEnglish }) { copy(vodHideNonEnglish = it) }
        live(R.string.iptv_settings_play_straight_from_my_provider, { it.onDemandPlayDirect }) { copy(onDemandPlayDirect = it) }
        live(R.string.iptv_settings_use_posters_from_my_addons, { it.onDemandAddonPosters }) { copy(onDemandAddonPosters = it) }
        live(R.string.iptv_settings_preview_channels_behind_search, { it.searchPreview }) { copy(searchPreview = it) }
        live(R.string.iptv_settings_on_demand_in_streams, { it.onDemandInStreams }) { copy(onDemandInStreams = it) }
        live(R.string.iptv_settings_let_auto_play_pick_on_demand, { it.onDemandAutoPlay }) { copy(onDemandAutoPlay = it) }
        // Guide
        live(R.string.iptv_settings_show_info_panel, { it.showProgramDetails }) { copy(showProgramDetails = it) }
        live(R.string.iptv_settings_show_preview_window, { it.showPreview }) { copy(showPreview = it) }
        live(R.string.iptv_settings_smaller_info_panel_preview, { it.smallHeader }) { copy(smallHeader = it) }
        live(R.string.iptv_settings_show_posters, { it.showPosters }) { copy(showPosters = it) }
        live(R.string.iptv_settings_show_playlist_name_in_info_panel, { it.showPlaylistInInfo }) { copy(showPlaylistInInfo = it) }
        guideInfo(R.string.iptv_settings_show_channel_name_logo, GuideInfoPart.CHANNEL)
        guideInfo(R.string.iptv_settings_show_live_catch_up_tags, GuideInfoPart.TAGS)
        guideInfo(R.string.iptv_settings_show_title, GuideInfoPart.TITLE)
        guideInfo(R.string.iptv_settings_show_start_end_time, GuideInfoPart.TIME)
        guideInfo(R.string.iptv_settings_show_time_left, GuideInfoPart.LEFT)
        guideInfo(R.string.iptv_settings_show_category, GuideInfoPart.CATEGORY)
        guideInfo(R.string.iptv_settings_show_progress_bar, GuideInfoPart.PROGRESS)
        guideInfo(R.string.iptv_settings_show_description, GuideInfoPart.DESCRIPTION)
        live(R.string.iptv_settings_show_channel_names, { it.showChannelNames }) { copy(showChannelNames = it) }
        live(R.string.iptv_settings_two_line_channel_names, { it.twoLineChannelNames }) { copy(twoLineChannelNames = it) }
        live(R.string.iptv_settings_show_channel_numbers, { it.showChannelNumbers }) { copy(showChannelNumbers = it) }
        live(R.string.iptv_settings_show_channel_logos, { it.showChannelLogos }) { copy(showChannelLogos = it) }
        live(R.string.iptv_settings_outline_the_playing_channel, { it.markPlayingChannel }) { copy(markPlayingChannel = it) }
        live(R.string.iptv_settings_show_times_in_the_guide, { it.showProgramTimes }) { copy(showProgramTimes = it) }
        live(R.string.iptv_settings_show_episode_numbers, { it.showEpisodeNumbers }) { copy(showEpisodeNumbers = it) }
        live(R.string.iptv_settings_show_the_now_line, { it.showNowLine }) { copy(showNowLine = it) }
        live(R.string.iptv_settings_quality_badges, { it.showQualityBadges }) { copy(showQualityBadges = it) }
        live(R.string.iptv_settings_frame_rate_on_the_info_bar, { it.showFrameRate }) { copy(showFrameRate = it) }
        live(R.string.iptv_settings_24_hour_clock, { it.use24HourClock }) { copy(use24HourClock = it) }
        // Watching
        live(R.string.iptv_settings_play_last_channel_in_the_preview, { it.resumeLastInPreview }) { copy(resumeLastInPreview = it) }
        live(R.string.iptv_settings_start_in_full_screen, { it.autoPlayLastChannel }) { copy(autoPlayLastChannel = it) }
        live(R.string.iptv_settings_simple_live_tv, { it.simpleLiveTv }) { copy(simpleLiveTv = it) }
        live(R.string.iptv_settings_ok_opens_full_screen, { it.openFullscreenOnSelect }) { copy(openFullscreenOnSelect = it) }
        live(R.string.iptv_settings_land_on_channel_names_like_a_cable_box, { it.browseByChannelName }) { copy(browseByChannelName = it) }
        live(R.string.iptv_settings_groups_on_hold_left, { it.groupsOnHoldLeft }) { copy(groupsOnHoldLeft = it) }
        live(R.string.iptv_settings_overlay_mode, { it.overlayMode }) { copy(overlayMode = it) }
        live(R.string.iptv_settings_channel_surfing_browse_before_switching, { it.channelSurf }) { copy(channelSurf = it) }
        live(R.string.iptv_settings_reverse_channel_up_down, { it.reverseZap }) { copy(reverseZap = it) }
        live(R.string.iptv_settings_captions_on_by_default, { it.captionsByDefault }) { copy(captionsByDefault = it) }
        live(R.string.iptv_settings_audio_passthrough, { it.audioPassthrough }) { copy(audioPassthrough = it) }
        live(R.string.iptv_settings_pause_and_rewind_live_tv, { it.timeshiftEnabled }) { copy(timeshiftEnabled = it) }
        live(R.string.iptv_settings_faster_catch_up_skipping, { it.catchupCache }) { copy(catchupCache = it) }
        live(R.string.iptv_settings_adaptive_live_buffer, { it.adaptiveLiveBufferEnabled }) { copy(adaptiveLiveBufferEnabled = it) }
        live(R.string.iptv_settings_reconnect_automatically, { it.autoReconnect }) { copy(autoReconnect = it) }
        live(R.string.iptv_settings_switch_to_a_backup_channel, { it.autoBackupChannel }) { copy(autoBackupChannel = it) }
        // Recordings
        live(R.string.iptv_settings_skip_commercials, { it.showCommercialSkip }) { copy(showCommercialSkip = it) }
        live(R.string.iptv_dvr_detect, { it.detectCommercials }) { copy(detectCommercials = it, showCommercialSkip = showCommercialSkip || it) }
        live(R.string.iptv_dvr_auto_skip, { it.autoSkipCommercials }) { copy(autoSkipCommercials = it, detectCommercials = detectCommercials || it) }
        // Calendar
        live("New Episode Cards", { it.calendarNewEpisodeCards }) { copy(calendarNewEpisodeCards = it) }
        live("Your Shows in the Upcoming Row", { it.calendarUpcomingRow }) { copy(calendarUpcomingRow = it) }
        live("Games for Teams You Follow", { it.calendarSports }) { copy(calendarSports = it) }
        live("Hide Spoilers", { it.calendarHideSpoilers }) { copy(calendarHideSpoilers = it) }
        live("Airing Today: Leave Out News and Talk Shows", { it.calendarSkipNewsTalk }) { copy(calendarSkipNewsTalk = it) }
    }

    private fun sports() {
        sport("Hide Scores", { it.hideScores }) { copy(hideScores = it) }
        sport("Score on the Info Bar", { it.scoreOnInfoBar }) { copy(scoreOnInfoBar = it) }
        sport("Pinned Scoreboards", { it.pinnedScores }) { copy(pinnedScores = it) }
        sport("Score Pop-ups While Watching", { it.goalPopups }) { copy(goalPopups = it) }
        sport("Video Window in Sports", { it.videoWindow }) { copy(videoWindow = it) }
        sport("Only Games on My Channels", { it.onlyOnMyChannels }) { copy(onlyOnMyChannels = it) }
        sport("Best Channel First", { it.bestChannelFirst }) { copy(bestChannelFirst = it) }
        sport("Remind Me About My Teams", { it.remindMyTeams }) { copy(remindMyTeams = it) }
        sport("Switch to the Game Automatically", { it.autoSwitch }) { copy(autoSwitch = it) }
        sport("Scoring Alerts for My Teams", { it.scoringAlerts }) { copy(scoringAlerts = it) }
        sport("Show Highlights", { it.showHighlights }) { copy(showHighlights = it) }
        sport("Show Condensed Games", { it.showCondensed }) { copy(showCondensed = it) }
    }

    private fun homeAndMenu() {
        add(R.string.layout_fullscreen_hero_backdrop, layout.modernHeroFullScreenBackdropEnabled, layout::setModernHeroFullScreenBackdropEnabled)
        add(R.string.layout_classic_focus_gradient, layout.classicFocusGradientEnabled, layout::setClassicFocusGradientEnabled)
        add(R.string.layout_show_hero, layout.heroSectionEnabled, layout::setHeroSectionEnabled)
        add(R.string.layout_hero_description_auto_scroll, layout.heroDescriptionAutoScrollEnabled, layout::setHeroDescriptionAutoScrollEnabled)
        add(R.string.layout_hide_unreleased, layout.hideUnreleasedContent) {
            layout.setHideUnreleasedContent(it)
            catalogSync.triggerPush()
        }
        add(R.string.layout_overall_ratings, layout.homeImdbRatingsVisibility.map { it.showRatings }) {
            layout.setHomeImdbRatingsVisibility(if (it) HomeImdbRatingsVisibility.SHOW_ALL else HomeImdbRatingsVisibility.HIDE_ALL)
        }
        add(R.string.layout_landscape_posters, layout.modernLandscapePostersEnabled, layout::setModernLandscapePostersEnabled)
        add(R.string.layout_always_show_landscape_clearlogo, layout.alwaysShowLandscapeClearlogo, layout::setAlwaysShowLandscapeClearlogo)
        // Continue Watching
        add(R.string.layout_cw_enabled, layout.continueWatchingEnabled, layout::setContinueWatchingEnabled)
        add(R.string.layout_next_up_furthest_episode, layout.nextUpFromFurthestEpisode, layout::setNextUpFromFurthestEpisode)
        add(R.string.layout_show_unaired_next_up, layout.showUnairedNextUp, layout::setShowUnairedNextUp)
        add(R.string.youtube_settings_continue_watching_on_home, YouTubeSettings.homeRowChanges.map { YouTubeSettings.continueWatchingOnHome(context) }) {
            YouTubeSettings.setContinueWatchingOnHome(context, it)
        }
        // Side menu
        add(R.string.layout_modern_sidebar, layout.modernSidebarEnabled, layout::setModernSidebarEnabled)
        add(R.string.layout_modern_sidebar_blur, layout.modernSidebarBlurEnabled, layout::setModernSidebarBlurEnabled)
        add(R.string.layout_hide_floating_pill, layout.sidebarCollapsedByDefault, layout::setSidebarCollapsedByDefault)
        add(R.string.layout_collapse_sidebar, layout.sidebarCollapsedByDefault, layout::setSidebarCollapsedByDefault)
        live("Line Above Live TV", { it.sideMenuLine }) { copy(sideMenuLine = it) }
        live(R.string.side_menu_line_above_nutube, { it.sideMenuNuTubeLine }) { copy(sideMenuNuTubeLine = it) }
        live("Shrink the Menu to Fit", { it.sideMenuFit }) { copy(sideMenuFit = it) }
        add(R.string.launcher_settings_playing_in_menu, LauncherNowPlayingSettings.playingAppInMenu(context)) {
            LauncherNowPlayingSettings.setPlayingAppInMenu(context, it)
        }
        add(R.string.launcher_settings_menu_logo, LauncherMenuLogo.shown(context)) { LauncherMenuLogo.setShown(context, it) }
    }

    /** A movie's or show's page, its trailers and its streams. */
    private fun details() {
        add(R.string.random_episode_title, layout.randomEpisodeEnabled, layout::setRandomEpisodeEnabled)
        add(R.string.layout_season_posters, layout.detailSeasonPostersEnabled, layout::setDetailSeasonPostersEnabled)
        add(R.string.layout_blur_unwatched, layout.blurUnwatchedEpisodes, layout::setBlurUnwatchedEpisodes)
        add(R.string.layout_show_full_release_date, layout.showFullReleaseDate, layout::setShowFullReleaseDate)
        add(R.string.layout_trailer_button, layout.detailPageTrailerButtonEnabled, layout::setDetailPageTrailerButtonEnabled)
        add(R.string.audio_autoplay_trailers, trailers.settings.map { it.enabled }, trailers::setEnabled)
        add(R.string.layout_trailer_play_in_background, trailers.settings.map { it.playInBackground }, trailers::setPlayInBackground)
        add(R.string.layout_trailer_pause_on_scroll, trailers.settings.map { it.pauseOnScroll }, trailers::setPauseOnScroll)
        add(R.string.layout_trailer_4k, trailers.settings.map { it.allow4k }, trailers::setAllow4k)
        add(R.string.layout_trailer_subtitles, trailers.settings.map { it.subtitlesEnabled }, trailers::setSubtitlesEnabled)
        add(R.string.settings_stream_size_badges_title, badges.settings.map { it.showFileSizeBadges }, badges::setShowFileSizeBadges)
        add(R.string.settings_stream_addon_logo_title, badges.settings.map { it.showAddonLogo }, badges::setShowAddonLogo)
    }

    private fun player() {
        play(R.string.playback_external_forward_subtitles, { it.externalPlayerForwardSubtitles }) { setExternalPlayerForwardSubtitles(it) }
        play(R.string.playback_external_send_skip_segments, { it.externalPlayerSendSkipSegments }) { setExternalPlayerSendSkipSegments(it) }
        play(R.string.playback_skip_intro, { it.skipIntroEnabled }) { setSkipIntroEnabled(it) }
        play(R.string.playback_loading_overlay, { it.loadingOverlayEnabled }) { setLoadingOverlayEnabled(it) }
        play(R.string.playback_show_loading_status, { it.showPlayerLoadingStatus }) { setShowPlayerLoadingStatus(it) }
        play(R.string.playback_pause_overlay, { it.pauseOverlayEnabled }) { setPauseOverlayEnabled(it) }
        play(R.string.playback_osd_clock, { it.osdClockEnabled }) { setOsdClockEnabled(it) }
        play(R.string.playback_parental_guide, { it.parentalGuideEnabled }) { setParentalGuideEnabled(it) }
        play(R.string.playback_exo_chapters_title, { it.exoChaptersEnabled }) { setExoChaptersEnabled(it) }
        // Sound and subtitles
        play(R.string.audio_skip_silence, { it.skipSilence }) { setSkipSilence(it) }
        play(R.string.audio_remember_delay_per_device, { it.rememberAudioDelayPerDevice }) { setRememberAudioDelayPerDevice(it) }
        play(R.string.sub_use_forced_subtitles, { it.subtitleStyle.useForcedSubtitles }) { setUseForcedSubtitles(it) }
        play(R.string.sub_strip_sdh, { it.subtitleStyle.stripSdh }) { setSubtitleStripSdh(it) }
        play(R.string.sub_hdr_style, { it.subtitleStyle.hdrStyleEnabled }) { setSubtitleHdrStyleEnabled(it) }
        play(R.string.sub_hdr_dim_player_controls, { it.subtitleStyle.hdrDimPlayerControls }) { setSubtitleHdrDimPlayerControls(it) }
        // Picking a stream and what plays next
        play(R.string.best_match_title, { it.bestMatch }) { setBestMatch(it) }
        play(R.string.autoplay_preload_next_episode, { it.preloadNextEpisodeSources }) { setPreloadNextEpisodeSources(it) }
        play(R.string.autoplay_reuse_last_link, { it.streamReuseLastLinkEnabled }) { setStreamReuseLastLinkEnabled(it) }
        play(R.string.autoplay_next_episode, { it.streamAutoPlayNextEpisodeEnabled }) { setStreamAutoPlayNextEpisodeEnabled(it) }
        play(R.string.essential_autoplay_next_episode, { it.streamAutoPlayNextEpisodeEnabled }) { setStreamAutoPlayNextEpisodeEnabled(it) }
        play(R.string.autoplay_next_episode_fallback, { it.streamAutoPlayNextEpisodeFallbackEnabled }) { setStreamAutoPlayNextEpisodeFallbackEnabled(it) }
        play(R.string.still_watching_setting_title, { it.stillWatchingEnabled }) { setStillWatchingEnabled(it) }
        play(R.string.autoplay_prefer_binge_group, { it.streamAutoPlayPreferBingeGroupForNextEpisode }) { setStreamAutoPlayPreferBingeGroupForNextEpisode(it) }
        play(R.string.autoplay_reuse_binge_group, { it.streamAutoPlayReuseBingeGroup }) { setStreamAutoPlayReuseBingeGroup(it) }
        play(R.string.autoplay_post_play_recommendations, { it.postPlayRecommendationsEnabled }) { setPostPlayRecommendationsEnabled(it) }
        // Picture
        add(R.string.playback_true_black_letterbox, devicePlayer.transparentLetterbox, devicePlayer::setTransparentLetterbox)
        SeekThumbSettings.load(context)
        add(R.string.iptv_thumbs_title, SeekThumbSettings.values.map { it.enabled }) { on -> SeekThumbSettings.update(context) { it.copy(enabled = on) } }
        add(R.string.advanced_player_stats_hud, devicePlayer.playerStatsHudEnabled, devicePlayer::setPlayerStatsHudEnabled)
    }

    /** The launcher itself, Music, the screensaver and the look. */
    private fun launcher() {
        spot(R.string.launcher_settings_show_home_clock, LauncherClockVisibility.Spot.HOME_CLOCK)
        spot(R.string.launcher_settings_show_home_weather, LauncherClockVisibility.Spot.HOME_WEATHER)
        spot(R.string.launcher_settings_show_ambient_clock, LauncherClockVisibility.Spot.AMBIENT_CLOCK)
        spot(R.string.launcher_settings_show_ambient_weather, LauncherClockVisibility.Spot.AMBIENT_WEATHER)
        add(R.string.launcher_settings_now_playing_card, LauncherNowPlayingSettings.cardOnHome(context)) { LauncherNowPlayingSettings.setCardOnHome(context, it) }
        add(R.string.launcher_settings_playing_dots, LauncherNowPlayingSettings.playingDots(context)) { LauncherNowPlayingSettings.setPlayingDots(context, it) }
        add(R.string.launcher_settings_sports_scores, HomeSportsScores.enabled(context)) { HomeSportsScores.setEnabled(context, it) }
        add(R.string.launcher_settings_apps_row_shown, AppsRowVisibility.changes.map { AppsRowVisibility.shown(context) }) { AppsRowVisibility.set(context, it) }
        add(R.string.launcher_settings_navigation_sounds, NavigationSounds.enabled(context)) { NavigationSounds.setEnabled(context, it) }
        add(R.string.appearance_startup_splash, profiles.startupSplashEnabled, profiles::setStartupSplashEnabled)
        add(R.string.advanced_remember_last_profile, profiles.rememberLastProfileEnabled, profiles::setRememberLastProfileEnabled)
        add(R.string.advanced_fast_horizontal_navigation, layout.fastHorizontalNavigationEnabled, layout::setFastHorizontalNavigationEnabled)
        add(R.string.advanced_nuvio_focus_scroll, layout.smoothBringIntoViewEnabled, layout::setSmoothBringIntoViewEnabled)
        add(R.string.appearance_amoled_mode, theme.amoledMode, theme::setAmoledMode)
        add(R.string.ambient_mode_music_title, ambient.settings.map { it.showDuringMusic }, ambient::setShowDuringMusic)

        MusicSettings.init(context)
        add(R.string.music_settings_autoplay, MusicSettings.autoplay) { MusicPlayer.setAutoplay(it) }
        add(R.string.music_settings_keep_playing, MusicSettings.keepPlayingWhileBrowsing) { MusicSettings.setKeepPlayingWhileBrowsing(it) }
        add(R.string.music_settings_hide_explicit, MusicSettings.hideExplicit) { MusicPlayer.setHideExplicit(it) }
        add(R.string.music_settings_skip_silence, MusicSettings.skipSilence) { MusicPlayer.setSkipSilence(it) }
        add(R.string.music_settings_wifi_only, MusicSettings.wifiOnlyDownloads) { MusicSettings.setWifiOnlyDownloads(it) }
    }

    private fun spot(@StringRes label: Int, spot: LauncherClockVisibility.Spot) {
        LauncherClockVisibility.hidden(context) // Fills the flow.
        add(label, LauncherClockVisibility.flow.map { spot !in it.orEmpty() }) { LauncherClockVisibility.setShown(context, spot, it) }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface GearSwitchesEntryPoint {
    fun gearSwitches(): GearSwitches
}

/** The settings the panel can switch in place. */
@Composable
internal fun rememberGearSwitches(): GearSwitches {
    val context = LocalContext.current
    return remember { EntryPointAccessors.fromApplication(context.applicationContext, GearSwitchesEntryPoint::class.java).gearSwitches() }
}
