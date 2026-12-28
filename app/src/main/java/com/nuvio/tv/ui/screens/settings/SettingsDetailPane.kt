@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.screens.party.PartySettingsContent
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.R
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.domain.model.AdvancedArea
import com.nuvio.tv.domain.model.ExperienceMode
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo

@Composable
internal fun SettingsDetailPane(
    selectedCategory: SettingsCategory,
    searchPane: @Composable () -> Unit,
    searchJump: SettingsSearchJump?,
    depth: SettingsDepth,
    allowDetailAutofocus: Boolean,
    contentFocusRequesters: Map<SettingsCategory, FocusRequester>,
    experienceModeViewModel: ExperienceModeSettingsViewModel,
    integrationSection: IntegrationSettingsSection,
    onSelectIntegrationSection: (IntegrationSettingsSection) -> Unit,
    integrationHubReturnSection: IntegrationSettingsSection,
    integrationHubFocusRequester: FocusRequester,
    integrationDebridFocusRequester: FocusRequester,
    integrationUsenetFocusRequester: FocusRequester,
    integrationTmdbFocusRequester: FocusRequester,
    integrationMdbListFocusRequester: FocusRequester,
    integrationAnimeSkipFocusRequester: FocusRequester,
    onSharingBack:()->Unit,
    onNavigateToManageProfiles: () -> Unit,
    onNavigateToAddons: () -> Unit,
    onNavigateToPlugins: () -> Unit,
    onNavigateToCatalogOrder: () -> Unit,
    onNavigateToCollections: () -> Unit,
    onNavigateToDiscoverTaste: () -> Unit,
    onNavigateToDiscoverRoute: (String) -> Unit,
    isAddonManagementReadOnly: Boolean,
    isPrimaryProfile: Boolean,
    onNavigateToAuthQrSignIn: () -> Unit,
    onNavigateToSupportersContributors: () -> Unit,
    onNavigateToLicensesAttributions: () -> Unit,
    onNavigateToWatchParty: () -> Unit,
    onNavigateToSportsTeams: () -> Unit = {}
) {
    val onPages = rowsOnPages(selectedCategory, contentFocusRequesters[selectedCategory].takeIf { allowDetailAutofocus })
    // The link to the page comes first, so it gets the highlight instead of the first row.
    val rowFocusRequesters = if (onPages != null) contentFocusRequesters - selectedCategory else contentFocusRequesters
    CompositionLocalProvider(LocalSettingsSearchJump provides searchJump, LocalSettingsDepth provides depth, LocalRowsOnPages provides onPages) {
    when (selectedCategory) {
        SettingsCategory.SEARCH -> searchPane()
        SettingsCategory.HOME_PAGE, SettingsCategory.APPS_PAGE, SettingsCategory.RECORDINGS_PAGE, SettingsCategory.DOWNLOADS_PAGE,
        SettingsCategory.RADIO_PAGE -> PageLinkSettingsContent(selectedCategory, if (allowDetailAutofocus) rowFocusRequesters[selectedCategory] else null)
        SettingsCategory.VPN -> VpnSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.VPN]
            } else {
                null
            }
        )
        SettingsCategory.EXPERIENCE -> EssentialAdvancedSettingsContent(
            experienceModeViewModel = experienceModeViewModel,
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.EXPERIENCE]
            } else {
                null
            }
        )
        SettingsCategory.SHARING -> {
            val accountViewModel: com.nuvio.tv.ui.screens.account.AccountViewModel = hiltViewModel()
            val accountUiState by accountViewModel.uiState.collectAsStateWithLifecycle()
            SharingSettingsContent(
                onBack = onSharingBack,
                onManageProfiles = onNavigateToManageProfiles,
                // The account belongs to the main profile.
                accountItems = if (isPrimaryProfile) {
                    com.nuvio.tv.ui.screens.account.rememberAccountSettingsItems(accountUiState, accountViewModel, onNavigateToAuthQrSignIn)
                } else {
                    null
                },
                initialFocusRequester = rowFocusRequesters[SettingsCategory.SHARING],
                allowDetailAutofocus = allowDetailAutofocus
            )
        }
        SettingsCategory.WATCH_PARTY -> PartySettingsContent(
            onOpen = onNavigateToWatchParty,
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.WATCH_PARTY]
            } else {
                null
            }
        )
        SettingsCategory.APPEARANCE -> ThemeSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.APPEARANCE]
            } else {
                null
            }
        )
        SettingsCategory.LAYOUT -> LayoutSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.LAYOUT]
            } else {
                null
            },
            onNavigateToCatalogOrder = onNavigateToCatalogOrder.takeIf { !isAddonManagementReadOnly },
            onNavigateToCollections = onNavigateToCollections
        )
        SettingsCategory.NOTIFICATIONS -> NotificationsSettingsContent(if (allowDetailAutofocus) rowFocusRequesters[SettingsCategory.NOTIFICATIONS] else null)
        SettingsCategory.PLAYBACK -> if (!depth.shows(AdvancedArea.PLAYBACK)) {
            EssentialPlaybackSettingsContent(
                initialFocusRequester = if (allowDetailAutofocus) {
                    rowFocusRequesters[SettingsCategory.PLAYBACK]
                } else {
                    null
                }
            )
        } else {
            PlaybackSettingsContent(
                initialFocusRequester = if (allowDetailAutofocus) {
                    rowFocusRequesters[SettingsCategory.PLAYBACK]
                } else {
                    null
                }
            )
        }
        SettingsCategory.YOUTUBE -> YouTubeSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.YOUTUBE]
            } else {
                null
            }
        )
        SettingsCategory.LAUNCHER_BUTTONS -> ButtonMapperSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.LAUNCHER_BUTTONS]
            } else {
                null
            }
        )
        SettingsCategory.DEFAULT_LAUNCHER -> DefaultLauncherSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.DEFAULT_LAUNCHER]
            } else {
                null
            }
        )
        SettingsCategory.ADVANCED -> if (!depth.all) {
            EssentialAdvancedSettingsContent(
                experienceModeViewModel = experienceModeViewModel,
                initialFocusRequester = if (allowDetailAutofocus) {
                    rowFocusRequesters[SettingsCategory.ADVANCED]
                } else {
                    null
                }
            )
        } else {
            AdvancedSettingsContent(
                initialFocusRequester = if (allowDetailAutofocus) {
                    rowFocusRequesters[SettingsCategory.ADVANCED]
                } else {
                    null
                },
                experienceModeViewModel = experienceModeViewModel
            )
        }
        SettingsCategory.DISCOVER -> DiscoverSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) rowFocusRequesters[SettingsCategory.DISCOVER] else null,
            onOpenTaste = onNavigateToDiscoverTaste,
            onOpenRoute = onNavigateToDiscoverRoute
        )
        SettingsCategory.INTEGRATION -> IntegrationSettingsContent(
            selectedSection = integrationSection,
            onSelectSection = onSelectIntegrationSection,
            hubReturnSection = integrationHubReturnSection,
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.INTEGRATION]
            } else {
                null
            },
            hubFocusRequester = integrationHubFocusRequester,
            debridFocusRequester = integrationDebridFocusRequester,
            usenetFocusRequester = integrationUsenetFocusRequester,
            tmdbFocusRequester = integrationTmdbFocusRequester,
            mdbListFocusRequester = integrationMdbListFocusRequester,
            animeSkipFocusRequester = integrationAnimeSkipFocusRequester,
            autoFocusEnabled = allowDetailAutofocus
        )
        SettingsCategory.ABOUT -> AboutSettingsContent(
            onNavigateToSupportersContributors = onNavigateToSupportersContributors,
            onNavigateToLicensesAttributions = onNavigateToLicensesAttributions,
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.ABOUT]
            } else {
                null
            }
        )
        SettingsCategory.CONTENT_DISCOVERY -> ContentDiscoverySettingsContent(
            onNavigateToAddons = onNavigateToAddons,
            onNavigateToPlugins = onNavigateToPlugins,
            showPlugins = AppFeaturePolicy.pluginsEnabled && depth.all,
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.CONTENT_DISCOVERY]
            } else {
                null
            }
        )
        SettingsCategory.DEBUG -> DebugSettingsContent()
        SettingsCategory.LIVE_TV -> LiveTvSettingsContent(
            page = LiveTvPage.HUB,
            onOpenSharing = { com.nuvio.tv.settings.sharing.SharingLaunch.pending.value = com.nuvio.tv.settings.sharing.SharingLaunch.Mode.SYNC },
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.LIVE_TV]
            } else {
                null
            }
        )
        SettingsCategory.ON_DEMAND -> LiveTvSettingsContent(
            page = LiveTvPage.ON_DEMAND,
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.ON_DEMAND]
            } else {
                null
            }
        )
        SettingsCategory.SIDE_MENU -> SideMenuSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.SIDE_MENU]
            } else {
                null
            }
        )
        SettingsCategory.CALENDAR -> CalendarSettingsContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.CALENDAR]
            } else {
                null
            }
        )
        SettingsCategory.MUSIC -> com.nuvio.tv.mediaextras.MusicSettingsCategoryContent(
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.MUSIC]
            } else {
                null
            }
        )
        SettingsCategory.SPORTS -> SportsSettingsContent(
            onOpenTeams = onNavigateToSportsTeams,
            initialFocusRequester = if (allowDetailAutofocus) {
                rowFocusRequesters[SettingsCategory.SPORTS]
            } else {
                null
            }
        )
    }
}
}

@Composable
private fun EssentialAdvancedSettingsContent(
    experienceModeViewModel: ExperienceModeSettingsViewModel,
    initialFocusRequester: FocusRequester?
) {
    var showConfirmation by remember { mutableStateOf(false) }
    val phone = com.nuvio.tv.mobile.rememberIsPhoneDevice() // No launcher role, and its menu has no such look

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_advanced),
            subtitle = stringResource(R.string.advanced_areas_page_sub)
        )
        val areas = AdvancedArea.entries.filter { !phone || it != AdvancedArea.LAUNCHER && it != AdvancedArea.SIDE_MENU }
        SettingsGroupCard(modifier = Modifier.fillMaxWidth(), title = stringResource(R.string.advanced_areas_title)) {
            areas.forEachIndexed { i, area ->
                AdvancedAreaRow(area, if (i == 0 && initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier)
            }
        }
        SettingsGroupCard(modifier = Modifier.fillMaxWidth(), title = stringResource(R.string.advanced_everything_title)) {
            SettingsActionRow(
                title = stringResource(R.string.experience_mode_switch_to_advanced),
                subtitle = stringResource(R.string.experience_mode_switch_to_advanced_subtitle),
                value = stringResource(R.string.experience_mode_essential),
                onClick = { showConfirmation = true }
            )
        }
    }

    if (showConfirmation) {
        ExperienceModeConfirmationDialog(
            targetMode = ExperienceMode.ADVANCED,
            onConfirm = { experienceModeViewModel.setMode(ExperienceMode.ADVANCED) },
            onDismiss = { showConfirmation = false }
        )
    }
}
