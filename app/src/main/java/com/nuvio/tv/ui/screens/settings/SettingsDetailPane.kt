@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.staticCompositionLocalOf
import com.nuvio.tv.ui.screens.party.PartySettingsContent
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.R
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.settings.sharing.SharingLaunch
import com.nuvio.tv.settings.sharing.SharingMessages
import com.nuvio.tv.settings.sharing.SharingViewModel
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames

/** Opens another settings page from a row on this one. */
internal val LocalOpenSettingsCategory = staticCompositionLocalOf<(SettingsCategory) -> Unit> { {} }

@Composable
internal fun SettingsDetailPane(
    selectedCategory: SettingsCategory,
    searchPane: @Composable () -> Unit,
    /** Where the page's title goes when its group's tabs are above it; null when it draws its own. */
    pageHeader: SettingsPageHeader?,
    searchJump: SettingsSearchJump?,
    isEssentialMode: Boolean,
    allowDetailAutofocus: Boolean,
    contentFocusRequesters: Map<SettingsCategory, FocusRequester>,
    experienceModeViewModel: ExperienceModeSettingsViewModel,
    onOpenCategory: (SettingsCategory) -> Unit,
    onNavigateToManageProfiles: () -> Unit,
    onNavigateToAddons: () -> Unit,
    onNavigateToPlugins: () -> Unit,
    onNavigateToCollections: () -> Unit,
    isAddonManagementReadOnly: Boolean,
    onNavigateToAuthQrSignIn: () -> Unit,
    onNavigateToSupportersContributors: () -> Unit,
    onNavigateToLicensesAttributions: () -> Unit,
    onNavigateToWatchParty: () -> Unit,
    onNavigateToSportsTeams: () -> Unit = {}
) {
    CompositionLocalProvider(LocalSettingsSearchJump provides searchJump, LocalOpenSettingsCategory provides onOpenCategory, LocalSettingsPageHeader provides pageHeader) {
    when (selectedCategory) {
        SettingsCategory.SEARCH -> searchPane()
        SettingsCategory.VPN -> VpnSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.VPN]
            } else {
                null
            }
        )
        SettingsCategory.SHARING -> SharingSettingsContent(
            initialFocusRequester = contentFocusRequesters[SettingsCategory.SHARING]
        )
        SettingsCategory.PROFILES -> ProfileSettingsContent(
            onManageProfiles = onNavigateToManageProfiles,
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.PROFILES]
            } else {
                null
            }
        )
        SettingsCategory.WATCH_PARTY -> PartySettingsContent(
            onOpen = onNavigateToWatchParty,
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.WATCH_PARTY]
            } else {
                null
            }
        )
        SettingsCategory.APPEARANCE -> ThemeSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.APPEARANCE]
            } else {
                null
            }
        )
        SettingsCategory.HOME_HEADER -> LayoutSettingsContent(
            page = LayoutPage.HEADER,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.HOME_HEADER] else null,
            essentialMode = isEssentialMode
        )
        SettingsCategory.HOME_CONTINUE_WATCHING -> LayoutSettingsContent(
            page = LayoutPage.CONTINUE_WATCHING,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.HOME_CONTINUE_WATCHING] else null,
            essentialMode = isEssentialMode
        )
        SettingsCategory.HOME_POSTERS -> LayoutSettingsContent(
            page = LayoutPage.POSTERS,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.HOME_POSTERS] else null,
            essentialMode = isEssentialMode
        )
        SettingsCategory.DETAIL_PAGE -> LayoutSettingsContent(
            page = LayoutPage.DETAIL,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.DETAIL_PAGE] else null,
            essentialMode = isEssentialMode
        )
        SettingsCategory.STREAM_LIST -> LayoutSettingsContent(
            page = LayoutPage.STREAMS,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.STREAM_LIST] else null,
            essentialMode = isEssentialMode
        )
        SettingsCategory.HOME_APPS -> HomeAppsSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.HOME_APPS] else null
        )
        SettingsCategory.HOME_ROWS -> HomeRowsSettingsContent(
            canReorder = !isAddonManagementReadOnly,
            essentialMode = isEssentialMode,
            onNavigateToCollections = onNavigateToCollections,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.HOME_ROWS] else null
        )
        SettingsCategory.AMBIENT -> AmbientModeSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.AMBIENT] else null
        )
        SettingsCategory.PLAYBACK -> if (isEssentialMode) {
            EssentialPlaybackSettingsContent(
                initialFocusRequester = if (allowDetailAutofocus) {
                    contentFocusRequesters[SettingsCategory.PLAYBACK]
                } else {
                    null
                }
            )
        } else {
            PlaybackSettingsContent(
                page = PlaybackPage.PLAYER,
                initialFocusRequester = if (allowDetailAutofocus) {
                    contentFocusRequesters[SettingsCategory.PLAYBACK]
                } else {
                    null
                }
            )
        }
        SettingsCategory.STREAM_SELECTION -> PlaybackSettingsContent(
            page = PlaybackPage.STREAM_SELECTION,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.STREAM_SELECTION] else null
        )
        SettingsCategory.AUDIO -> PlaybackSettingsContent(
            page = PlaybackPage.AUDIO,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.AUDIO] else null
        )
        SettingsCategory.SUBTITLES -> PlaybackSettingsContent(
            page = PlaybackPage.SUBTITLES,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.SUBTITLES] else null
        )
        SettingsCategory.SKIP_UP_NEXT -> PlaybackSettingsContent(
            page = PlaybackPage.SKIP_UP_NEXT,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.SKIP_UP_NEXT] else null
        )
        SettingsCategory.PICTURE -> PlaybackSettingsContent(
            page = PlaybackPage.PICTURE,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.PICTURE] else null
        )
        SettingsCategory.PLAYBACK_ADVANCED -> PlaybackSettingsContent(
            page = PlaybackPage.ADVANCED,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.PLAYBACK_ADVANCED] else null
        )
        SettingsCategory.P2P -> PlaybackSettingsContent(
            page = PlaybackPage.P2P,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.P2P] else null
        )
        SettingsCategory.YOUTUBE -> YouTubeSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.YOUTUBE]
            } else {
                null
            }
        )
        SettingsCategory.LAUNCHER_BUTTONS -> ButtonMapperSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.LAUNCHER_BUTTONS]
            } else {
                null
            }
        )
        SettingsCategory.DEFAULT_LAUNCHER -> DefaultLauncherSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.DEFAULT_LAUNCHER]
            } else {
                null
            }
        )
        SettingsCategory.MUSIC -> MusicSettingsPage(
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.MUSIC] else null
        )
        SettingsCategory.MUSIC_ACCOUNTS -> MusicAccountsSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.MUSIC_ACCOUNTS] else null
        )
        SettingsCategory.GENERAL -> GeneralSettingsContent(
            essentialMode = isEssentialMode,
            experienceModeViewModel = experienceModeViewModel,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.GENERAL] else null
        )
        SettingsCategory.PERFORMANCE -> PerformanceSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.PERFORMANCE] else null
        )
        SettingsCategory.UPDATES -> UpdatesSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.UPDATES] else null
        )
        SettingsCategory.ABOUT -> AboutSettingsContent(
            essentialMode = isEssentialMode,
            onNavigateToSupportersContributors = onNavigateToSupportersContributors,
            onNavigateToLicensesAttributions = onNavigateToLicensesAttributions,
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.ABOUT]
            } else {
                null
            }
        )
        SettingsCategory.ADDONS -> AddonsSettingsContent(
            onNavigateToAddons = onNavigateToAddons,
            onNavigateToPlugins = onNavigateToPlugins,
            showPlugins = AppFeaturePolicy.pluginsEnabled && !isEssentialMode,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.ADDONS] else null
        )
        SettingsCategory.MEDIA_SERVERS -> MediaServersSettingsPage(
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.MEDIA_SERVERS] else null
        )
        SettingsCategory.DEBRID -> DebridSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.DEBRID] else null
        )
        SettingsCategory.USENET -> UsenetSettingsContent(
            initialFocusRequester = contentFocusRequesters.getValue(SettingsCategory.USENET)
        )
        SettingsCategory.INFO_RATINGS -> InfoRatingsSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.INFO_RATINGS] else null,
            essentialMode = isEssentialMode
        )
        SettingsCategory.ACCOUNT -> AccountSettingsInline(
            onNavigateToAuthQrSignIn = onNavigateToAuthQrSignIn,
            onManageProfiles = onNavigateToManageProfiles,
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.ACCOUNT]
            } else {
                null
            }
        )
        SettingsCategory.TRACKING -> TrackingSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.TRACKING]
            } else {
                null
            }
        )
        SettingsCategory.DEBUG -> DebugSettingsContent()
        SettingsCategory.LIVE_TV -> LiveTvSettingsContent(
            page = LiveTvPage.SOURCES,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.LIVE_TV] else null
        )
        SettingsCategory.LIVE_CHANNELS -> LiveTvSettingsContent(
            page = LiveTvPage.CHANNELS,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.LIVE_CHANNELS] else null
        )
        SettingsCategory.LIVE_GUIDE -> LiveTvSettingsContent(
            page = LiveTvPage.GUIDE,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.LIVE_GUIDE] else null
        )
        SettingsCategory.LIVE_WATCHING -> LiveTvSettingsContent(
            page = LiveTvPage.WATCHING,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.LIVE_WATCHING] else null
        )
        SettingsCategory.RECORDINGS -> LiveTvSettingsContent(
            page = LiveTvPage.RECORDINGS,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.RECORDINGS] else null
        )
        SettingsCategory.ON_DEMAND -> LiveTvSettingsContent(
            page = LiveTvPage.ON_DEMAND,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.ON_DEMAND] else null
        )
        SettingsCategory.PARENTAL -> LiveTvSettingsContent(
            page = LiveTvPage.PARENTAL,
            initialFocusRequester = if (allowDetailAutofocus) contentFocusRequesters[SettingsCategory.PARENTAL] else null
        )
        SettingsCategory.SIDE_MENU -> SideMenuSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.SIDE_MENU]
            } else {
                null
            },
            essentialMode = isEssentialMode
        )
        SettingsCategory.CALENDAR -> CalendarSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.CALENDAR]
            } else {
                null
            }
        )
        SettingsCategory.SPORTS -> SportsSettingsContent(
            onOpenTeams = onNavigateToSportsTeams,
            initialFocusRequester = if (allowDetailAutofocus) {
                contentFocusRequesters[SettingsCategory.SPORTS]
            } else {
                null
            }
        )
    }
}
}

/** Account & Profiles. Copy Profiles opens its steps in place of the page. */
@Composable
private fun AccountSettingsInline(
    onNavigateToAuthQrSignIn: () -> Unit,
    onManageProfiles: () -> Unit,
    initialFocusRequester: FocusRequester?
) {
    val accountViewModel: com.nuvio.tv.ui.screens.account.AccountViewModel = hiltViewModel()
    val accountUiState by accountViewModel.uiState.collectAsStateWithLifecycle()
    val sharing: SharingViewModel = hiltViewModel()
    val copyMessage by sharing.message.collectAsStateWithLifecycle()
    var copying by remember { mutableStateOf(false) }
    var copyTarget by remember { mutableStateOf<Int?>(null) }
    // Back from the copy steps: the highlight returns to the row that opened them.
    var backFromCopy by remember { mutableStateOf(false) }
    val copyRow = remember { FocusRequester() }

    // Copy settings picked for a profile on the profile screen.
    val launch by SharingLaunch.pending.collectAsStateWithLifecycle()
    LaunchedEffect(launch) {
        if (launch != SharingLaunch.Mode.COPY) return@LaunchedEffect
        copyTarget = SharingLaunch.copyTarget
        SharingLaunch.copyTarget = null
        SharingLaunch.pending.value = null
        copying = true
    }

    if (copying) {
        CopySettingsSteps(sharing, copyTarget, initialFocusRequester, onClose = { copying = false; copyTarget = null; backFromCopy = true })
        return
    }
    LaunchedEffect(backFromCopy) { if (backFromCopy) { copyRow.requestFocusAfterFrames(); backFromCopy = false } }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_account_profiles_title),
            subtitle = stringResource(R.string.settings_account_profiles_subtitle)
        )
        copyMessage?.let {
            SettingsActionRow(stringResource(SharingMessages.of(it)), stringResource(R.string.sharing_dismiss), onClick = sharing::clearMessage)
        }
        SettingsGroupCard(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            com.nuvio.tv.ui.screens.account.AccountSettingsContent(
                uiState = accountUiState,
                viewModel = accountViewModel,
                onNavigateToAuthQrSignIn = onNavigateToAuthQrSignIn,
                onManageProfiles = onManageProfiles,
                onCopyProfiles = { copying = true },
                copyFocusRequester = copyRow,
                initialFocusRequester = initialFocusRequester
            )
        }
    }
}
