package com.nuvio.tv.ui.screens.settings

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.apps.InstalledAppsViewModel
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.DiscoverProfile
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.calendar.CalendarRepository
import com.nuvio.tv.livetv.calendar.CalendarState
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.SportsViewModel
import com.nuvio.tv.livetv.ui.HomeCardSizeEntryPoint
import com.nuvio.tv.livetv.ui.LiveTvSettingsViewModel
import com.nuvio.tv.ui.discover.DiscoverRatingViewModel
import com.nuvio.tv.livetv.calendar.CalendarViewModel
import com.nuvio.tv.youtube.YouTubeAccountState
import com.nuvio.tv.youtube.YouTubeAccountViewModel
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.mediaextras.LocalMediaAccess
import com.nuvio.tv.mediaextras.MediaAccess
import com.nuvio.tv.mediaextras.MusicSession
import com.nuvio.tv.ui.components.NuvioScrollDefaults
import com.nuvio.tv.core.torrent.TorrentCacheState
import com.nuvio.tv.core.torrent.TorrentSettingsData
import com.nuvio.tv.core.torrent.TorrentState
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.domain.model.AdvancedArea
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.domain.model.SettingsUiStyle
import com.nuvio.tv.launcher.AppIconSettingsState
import com.nuvio.tv.launcher.LauncherEntryPoint
import com.nuvio.tv.livetv.ondemand.OnDemandStatus
import com.nuvio.tv.livetv.ondemand.VodDownloadFolder
import com.nuvio.tv.livetv.ondemand.VodDownloads
import com.nuvio.tv.livetv.ondemand.VodDownloadsEntryPoint
import com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint
import com.nuvio.tv.ui.screens.party.PartyViewModel
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import com.nuvio.tv.core.launcher.ButtonCaptureState
import com.nuvio.tv.core.launcher.ButtonMapperPersistedState
import com.nuvio.tv.data.mediaserver.ServersUiState
import com.nuvio.tv.livetv.data.LiveTvStatus
import com.nuvio.tv.livetv.model.LiveUserState
import com.nuvio.tv.livetv.sync.CloudSyncState
import com.nuvio.tv.livetv.sync.DriveSyncState
import com.nuvio.tv.settings.sharing.SharingRules
import com.nuvio.tv.settings.sharing.SharingViewModel
import com.nuvio.tv.ui.screens.account.AccountUiState
import com.nuvio.tv.ui.screens.account.AccountViewModel
import com.nuvio.tv.ui.screens.discover.ask.AskAccessViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** Stands in for the app where a settings row reaches past its view model for the profile and its downloads. */
class SettingsTestApp : Application(), GeneratedComponentManager<Any> {
    private val profiles = mockk<ProfileManager>(relaxed = true) {
        every { activeProfileId } returns MutableStateFlow(1)
        every { activeProfileReady } returns MutableStateFlow(true)
        every { startupSplashEnabled } returns MutableStateFlow(true)
        every { rememberLastProfileEnabled } returns MutableStateFlow(false)
    }
    private val downloads = mockk<VodDownloads>(relaxed = true) {
        every { folder(any()) } returns MutableStateFlow(VodDownloadFolder("usb", "USB Drive/Nuvio Downloads"))
        every { videoFolder(any()) } returns MutableStateFlow(null)
        every { songFolder(any()) } returns MutableStateFlow(null)
    }
    private val layout = mockk<LayoutPreferenceDataStore>(relaxed = true) { every { pageCards } returns flowOf(null) }
    private val liveTv = mockk<LiveTvPreferences>(relaxed = true) { every { settings } returns MutableStateFlow(LiveTvSettings()) }
    private val calendar = mockk<CalendarRepository>(relaxed = true) {
        every { follows } returns MutableStateFlow(emptyList())
        every { hiddenShows } returns MutableStateFlow(emptyList())
        every { state } returns MutableStateFlow(CalendarState())
    }
    private val component = mockk<GeneratedComponent>(
        moreInterfaces = arrayOf(
            LiveTvStartupEntryPoint::class, VodDownloadsEntryPoint::class, HomeCardSizeEntryPoint::class, CalendarEntryPoint::class, LauncherEntryPoint::class,
            ProfileManagerEntryPoint::class
        )
    ) {
        every { (this@mockk as HomeCardSizeEntryPoint).layoutPreferences() } returns layout
        every { (this@mockk as CalendarEntryPoint).layoutPreferences() } returns layout
        every { (this@mockk as CalendarEntryPoint).liveTvPreferences() } returns liveTv
        every { (this@mockk as CalendarEntryPoint).liveCalendarRepository() } returns calendar
        every { (this@mockk as CalendarEntryPoint).sportsRepository() } returns mockk(relaxed = true) { every { settings } returns MutableStateFlow(SportsSettings()) }
        every { (this@mockk as CalendarEntryPoint).onDemandRepository() } returns mockk(relaxed = true) { every { hasContent } returns MutableStateFlow(true) }
        every { (this@mockk as LiveTvStartupEntryPoint).profileManager() } returns profiles
        every { (this@mockk as ProfileManagerEntryPoint).profileManager() } returns profiles
        every { (this@mockk as LauncherEntryPoint).installedAppsRepository() } returns mockk(relaxed = true) {
            every { apps } returns MutableStateFlow(emptyList())
            every { pinned } returns MutableStateFlow(emptyList())
            every { labels } returns MutableStateFlow(emptyMap())
        }
        every { (this@mockk as VodDownloadsEntryPoint).vodDownloads() } returns downloads
    }

    override fun generatedComponent(): Any = component
}

/** The whole Settings screen, with its rail and pages, on made-up view models. */
internal class SettingsScreenHarness(
    private val style: SettingsUiStyle = SettingsUiStyle.ZEN,
    private val skin: AppSkin = AppSkin.CLASSIC,
    mode: ExperienceMode = ExperienceMode.ADVANCED,
) {
    val areas = MutableStateFlow(emptySet<AdvancedArea>())
    private val store = ViewModelStore()
    val owner = object : ViewModelStoreOwner {
        override val viewModelStore = store
    }

    private inline fun <reified T : ViewModel> put(model: T) =
        store.put("androidx.lifecycle.ViewModelProvider.DefaultKey:" + T::class.java.canonicalName, model)

    init {
        put(mockk<ProfileSettingsViewModel>(relaxed = true) {
            every { isPrimaryProfileActive } returns MutableStateFlow(true)
            every { isAddonManagementReadOnly } returns MutableStateFlow(false)
        })
        put(mockk<ExperienceModeSettingsViewModel>(relaxed = true) {
            every { this@mockk.mode } returns flowOf(mode)
            every { advancedAreas } returns areas
            every { setAreaAdvanced(any(), any()) } answers {
                areas.value = if (secondArg()) areas.value + firstArg<AdvancedArea>() else areas.value - firstArg<AdvancedArea>()
            }
        })
        put(mockk<PageResetViewModel>(relaxed = true))
        put(mockk<PartyViewModel>(relaxed = true) { every { party.available } returns MutableStateFlow(false) })
        put(mockk<ThemeSettingsViewModel>(relaxed = true) {
            every { uiState } returns MutableStateFlow(
                ThemeSettingsUiState(themesLoaded = true, selectedTheme = AppTheme.OCEAN, settingsUiStyle = style, settingsSkin = skin, launcherSkin = skin)
            )
            every { appIconState } returns MutableStateFlow(AppIconSettingsState())
            every { consumeStyleFocusRestore() } returns false
        })
        put(mockk<LayoutSettingsViewModel>(relaxed = true) {
            every { uiState } returns MutableStateFlow(LayoutSettingsUiState())
            every { streamBadgeUiState } returns MutableStateFlow(StreamBadgeSettingsUiState())
            every { customPosterQrState } returns MutableStateFlow(CustomPosterQrState())
        })
        put(mockk<AmbientModeSettingsViewModel>(relaxed = true) { every { uiState } returns MutableStateFlow(AmbientModeSettingsUiState()) })
        put(mockk<PlaybackSettingsViewModel>(relaxed = true) {
            every { playerSettings } returns flowOf(PlayerSettings())
            every { transparentLetterbox } returns flowOf(false)
            every { zeroDoviLevel5 } returns flowOf(false)
            every { releaseDecoderOnBackground } returns flowOf(false)
            every { torrentSettingsFlow } returns flowOf(TorrentSettingsData())
            every { torrentCacheState } returns MutableStateFlow(TorrentCacheState())
            every { torrentState } returns MutableStateFlow(TorrentState.Idle)
            every { installedAddonNames } returns flowOf(emptyList())
            every { enabledPluginNames } returns flowOf(emptyList())
        })
        put(mockk<TraktViewModel>(relaxed = true) { every { uiState } returns MutableStateFlow(TraktUiState()) })
        put(mockk<SimklSettingsViewModel>(relaxed = true) { every { uiState } returns MutableStateFlow(SimklSettingsUiState()) })
        put(mockk<MdbListTrackerViewModel>(relaxed = true) {
            every { uiState } returns MutableStateFlow(MdbListTrackerUiState())
            every { libraryLists } returns MutableStateFlow(MdbListLibraryListsUiState())
        })
        put(mockk<TrackingSettingsViewModel>(relaxed = true) {
            every { uiState } returns MutableStateFlow(TrackingSettingsUiState())
            every { rewatchUpgradeRequested } returns MutableStateFlow(false)
        })
        // The rest is only on the panels beside the side menu's pages
        put(mockk<LiveTvSettingsViewModel>(relaxed = true) {
            every { settings } returns MutableStateFlow(LiveTvSettings())
            every { onDemand.status } returns MutableStateFlow(OnDemandStatus())
            every { onDemand.hasContent } returns MutableStateFlow(true)
            every { playlists } returns MutableStateFlow(emptyList())
            every { epgSources } returns MutableStateFlow(emptyList())
            every { userState } returns MutableStateFlow(LiveUserState())
            every { status } returns MutableStateFlow(LiveTvStatus())
            every { accounts } returns MutableStateFlow(emptyMap())
            every { profiles } returns MutableStateFlow(emptyList())
            every { hiddenPlaylistsByProfile } returns MutableStateFlow(emptyMap())
            every { posterTest } returns MutableStateFlow(null)
            every { cloudSync.state } returns MutableStateFlow(CloudSyncState())
            every { cloudSync.enabledParts } returns MutableStateFlow(emptySet())
            every { cloudSync.connection } returns MutableStateFlow(DriveSyncState())
            every { cloudSync.vault } returns null
        })
        put(mockk<AskAccessViewModel>(relaxed = true) { every { hasKeyKnown } returns MutableStateFlow(true) })
        put(mockk<SharingViewModel>(relaxed = true) {
            every { rules } returns MutableStateFlow(SharingRules())
            every { profileList } returns MutableStateFlow(emptyList())
            every { profileManager.activeProfileId } returns MutableStateFlow(1)
            every { busy } returns MutableStateFlow(false)
            every { message } returns MutableStateFlow(null)
        })
        put(mockk<AccountViewModel>(relaxed = true) { every { uiState } returns MutableStateFlow(AccountUiState()) })
        put(mockk<ButtonMapperViewModel>(relaxed = true) {
            every { persistedState } returns MutableStateFlow(ButtonMapperPersistedState())
            every { captureState } returns MutableStateFlow(ButtonCaptureState.Idle)
            every { installedApps } returns MutableStateFlow(emptyList())
        })
        put(mockk<AdvancedSettingsViewModel>(relaxed = true) { every { uiState } returns MutableStateFlow(AdvancedSettingsUiState()) })
        put(mockk<DebugSettingsViewModel>(relaxed = true) { every { uiState } returns MutableStateFlow(DebugSettingsUiState()) })
        put(mockk<TvSetupViewModel>(relaxed = true) { every { state } returns MutableStateFlow(TvSetupViewModel.State()) })
        put(mockk<MediaServersViewModel>(relaxed = true) {
            every { uiState } returns MutableStateFlow(ServersUiState())
            every { refreshing } returns MutableStateFlow(null)
        })
        put(mockk<SportsViewModel>(relaxed = true) {
            every { settings } returns MutableStateFlow(SportsSettings())
            every { follows } returns MutableStateFlow(SportsFollows())
            every { repo.settings } returns MutableStateFlow(SportsSettings())
        })
        put(mockk<CalendarViewModel>(relaxed = true) { every { settings } returns MutableStateFlow(LiveTvSettings()) })
        put(mockk<DiscoverRatingViewModel>(relaxed = true) {
            every { loadedProfile } returns MutableStateFlow(DiscoverProfile())
            every { trackerSignedIn } returns MutableStateFlow(true)
        })
        put(mockk<InstalledAppsViewModel>(relaxed = true) { every { apps } returns MutableStateFlow(emptyList()) })
        put(mockk<IconPackSettingsViewModel>(relaxed = true) { every { uiState } returns MutableStateFlow(IconPackSettingsUiState()) })
        put(mockk<com.nuvio.tv.ui.screens.search.SearchSourcesViewModel>(relaxed = true) {
            every { state } returns MutableStateFlow(null)
            every { hiddenTypes } returns MutableStateFlow(emptySet())
        })
        put(mockk<YouTubeViewModel>(relaxed = true))
        put(mockk<DebridSettingsViewModel>(relaxed = true) { every { uiState } returns MutableStateFlow(DebridSettingsUiState()) })
        put(mockk<UsenetSourcesViewModel>(relaxed = true) {
            every { uiState } returns MutableStateFlow(UsenetSourcesUiState())
            every { phoneSetup } returns MutableStateFlow(null)
            every { providerTune } returns MutableStateFlow(null)
            every { indexerStatuses } returns MutableStateFlow(emptyMap())
            every { stats } returns MutableStateFlow(UsenetStatsUi())
        })
        put(mockk<TmdbSettingsViewModel>(relaxed = true) { every { uiState } returns MutableStateFlow(TmdbSettingsUiState()) })
        put(mockk<MDBListSettingsViewModel>(relaxed = true) { every { uiState } returns MutableStateFlow(MDBListSettingsUiState()) })
        put(mockk<AnimeSkipSettingsViewModel>(relaxed = true) {
            every { clientId } returns MutableStateFlow("")
            every { enabled } returns MutableStateFlow(true)
        })
        put(mockk<YouTubeAccountViewModel>(relaxed = true) { every { state } returns MutableStateFlow(YouTubeAccountState()) })
    }

    @OptIn(ExperimentalFoundationApi::class) // LocalBringIntoViewSpec
    @Composable
    fun Content(content: @Composable () -> Unit = { SettingsScreen(showBuiltInHeader = true) }) {
        val context = LocalContext.current
        val access = remember { MediaAccess(1, MusicSession(context, 1), openVideos = {}) }
        NuvioTheme(appTheme = AppTheme.OCEAN, settingsUiStyle = style, launcherSkin = skin) {
            CompositionLocalProvider(
                LocalViewModelStoreOwner provides owner,
                LocalBringIntoViewSpec provides NuvioScrollDefaults.smoothScrollSpec, // As MainActivity does
                LocalMediaAccess provides access,
                content = content)
        }
    }
}
