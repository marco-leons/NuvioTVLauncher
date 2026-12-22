@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)

package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.NuvioTheme

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.core.player.LastPlaybackDiagnostics
import com.nuvio.tv.data.local.Dv7HandlingMode
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.ui.components.MemberBrandWordmark
import androidx.compose.material.icons.automirrored.filled.OpenInNew

@Composable
fun AboutScreen(
    onNavigateToSupportersContributors: () -> Unit = {},
    onNavigateToLicensesAttributions: () -> Unit = {},
    onBackPress: () -> Unit = {}
) {
    BackHandler { onBackPress() }

    SettingsStandaloneScaffold(
        title = stringResource(R.string.about_title),
        subtitle = stringResource(R.string.about_subtitle)
    ) {
        AboutSettingsContent(
            onNavigateToSupportersContributors = onNavigateToSupportersContributors,
            onNavigateToLicensesAttributions = onNavigateToLicensesAttributions
        )
    }
}

/** Settings → System → About & Diagnostics. Live TV Reports opens in place of the page. */
@Composable
internal fun AboutSettingsContent(
    onNavigateToSupportersContributors: () -> Unit = {},
    onNavigateToLicensesAttributions: () -> Unit = {},
    initialFocusRequester: FocusRequester? = null,
    essentialMode: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val advancedViewModel: AdvancedSettingsViewModel = hiltViewModel()
    val uiState by advancedViewModel.uiState.collectAsStateWithLifecycle()
    val playbackViewModel: PlaybackSettingsViewModel = hiltViewModel()
    val playerSettings by playbackViewModel.playerSettings.collectAsStateWithLifecycle(initialValue = PlayerSettings())
    val lastPlayback by playbackViewModel.lastPlaybackDiagnostics.collectAsStateWithLifecycle(initialValue = LastPlaybackDiagnostics.EMPTY)
    var showSentryDialog by remember { mutableStateOf(false) }

    var showReports by remember { mutableStateOf(false) }
    // Back from the reports: the highlight returns to the row that opened them.
    var backFromReports by remember { mutableStateOf(false) }
    val reportsRow = remember { FocusRequester() }
    if (showReports) {
        val firstReport = remember { FocusRequester() }
        BackHandler { showReports = false; backFromReports = true }
        LaunchedEffect(Unit) { firstReport.requestFocusAfterFrames() }
        LiveTvSettingsContent(page = LiveTvPage.REPORTS, initialFocusRequester = firstReport)
        return
    }

    val listState = rememberSettingsSearchListState()
    LaunchedEffect(backFromReports) {
        if (backFromReports) {
            listState.scrollToItem(1)
            reportsRow.requestFocusAfterFrames()
            backFromReports = false
        }
    }
    // Going up to the first row brings the logo above it back into view.
    var firstRowFocused by remember { mutableStateOf(false) }
    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
    val aboutBringIntoViewSpec = remember(listState, defaultBringIntoViewSpec) {
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        object : BringIntoViewSpec {
            override val scrollAnimationSpec = defaultBringIntoViewSpec.scrollAnimationSpec

            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val scrolled = listState.firstVisibleItemScrollOffset
                return if (firstRowFocused && listState.firstVisibleItemIndex == 0 && offset + scrolled + size <= containerSize) {
                    -scrolled.toFloat()
                } else {
                    defaultBringIntoViewSpec.calculateScrollDistance(offset, size, containerSize)
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_about_diagnostics),
            subtitle = stringResource(R.string.settings_about_diagnostics_subtitle)
        )
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides aboutBringIntoViewSpec) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item(key = "about") {
                        SettingsGroupCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = NuvioTheme.spacing.sm),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MemberBrandWordmark(
                                    height = 40.dp,
                                    contentDescription = stringResource(R.string.cd_nuvio_logo)
                                )

                                Text(
                                    text = stringResource(R.string.about_made_with_love),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NuvioTheme.colors.TextSecondary,
                                    textAlign = TextAlign.Center
                                )

                                Text(
                                    text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NuvioTheme.colors.TextSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                            SettingsActionRow(
                                title = stringResource(R.string.about_privacy_policy),
                                subtitle = stringResource(R.string.about_privacy_policy_subtitle),
                                trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                                modifier = Modifier
                                    .onFocusChanged { firstRowFocused = it.isFocused }
                                    .then(if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier),
                                onClick = {
                                    val intent = Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://nuvio.tv/privacy-policy")
                                    )
                                    context.startActivity(intent)
                                }
                            )

                            if (AppFeaturePolicy.supportNuvioEnabled) {
                                SettingsActionRow(
                                    title = stringResource(R.string.support_nuvio_name),
                                    subtitle = stringResource(R.string.about_supporters_contributors_subtitle),
                                    trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    onClick = onNavigateToSupportersContributors
                                )
                            }

                            SettingsActionRow(
                                title = stringResource(R.string.about_licenses_attributions),
                                subtitle = stringResource(R.string.about_licenses_attributions_subtitle),
                                trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                onClick = onNavigateToLicensesAttributions
                            )
                        }
                    }

                    item(key = "diagnostics") {
                        SettingsGroupCard(
                            modifier = Modifier.fillMaxWidth(),
                            title = stringResource(R.string.advanced_section_diagnostics)
                        ) {
                            if (!essentialMode) {
                                SettingsToggleRow(
                                    title = stringResource(R.string.advanced_sentry_reports),
                                    subtitle = stringResource(R.string.advanced_sentry_reports_subtitle),
                                    checked = uiState.sentryEnabled,
                                    onToggle = { showSentryDialog = true }
                                )
                                if (com.nuvio.tv.data.repository.playbackReportsAvailable) SettingsToggleRow(
                                    title = stringResource(R.string.advanced_playback_issue_reports),
                                    subtitle = stringResource(R.string.advanced_playback_issue_reports_subtitle),
                                    checked = uiState.playbackIssueReportsEnabled,
                                    onToggle = {
                                        advancedViewModel.onEvent(
                                            AdvancedSettingsEvent.SetPlaybackIssueReportsEnabled(
                                                !uiState.playbackIssueReportsEnabled
                                            )
                                        )
                                    }
                                )
                                SettingsToggleRow(
                                    title = stringResource(R.string.advanced_player_stats_hud),
                                    subtitle = stringResource(R.string.advanced_player_stats_hud_subtitle),
                                    checked = uiState.playerStatsHudEnabled,
                                    onToggle = {
                                        advancedViewModel.onEvent(
                                            AdvancedSettingsEvent.SetPlayerStatsHudEnabled(
                                                !uiState.playerStatsHudEnabled
                                            )
                                        )
                                    }
                                )
                            }
                            SettingsActionRow(
                                title = stringResource(R.string.settings_live_reports),
                                subtitle = stringResource(R.string.settings_live_reports_subtitle),
                                onClick = { showReports = true },
                                modifier = Modifier.focusRequester(reportsRow)
                            )
                        }
                    }

                    if (!essentialMode && playerSettings.internalPlayerEngine in setOf(InternalPlayerEngine.EXOPLAYER, InternalPlayerEngine.AUTO)) {
                        item(key = "dv_conversion_mode") {
                            val overrideEnabled = playerSettings.dv7HandlingMode == Dv7HandlingMode.DV81_LIBDOVI
                            var showModeDialog by remember { mutableStateOf(false) }
                            val modeOptions = listOf(
                                SettingsPickerOption(
                                    -1,
                                    stringResource(R.string.dv7_libdovi_mode_none_title),
                                    stringResource(R.string.dv7_libdovi_mode_none_sub)
                                ),
                                SettingsPickerOption(0, stringResource(R.string.dv7_libdovi_mode_0_title), stringResource(R.string.dv7_libdovi_mode_0_sub)),
                                SettingsPickerOption(1, stringResource(R.string.dv7_libdovi_mode_1_title), stringResource(R.string.dv7_libdovi_mode_1_sub)),
                                SettingsPickerOption(2, stringResource(R.string.dv7_libdovi_mode_2_title), stringResource(R.string.dv7_libdovi_mode_2_sub)),
                                SettingsPickerOption(3, stringResource(R.string.dv7_libdovi_mode_3_title), stringResource(R.string.dv7_libdovi_mode_3_sub)),
                                SettingsPickerOption(4, stringResource(R.string.dv7_libdovi_mode_4_title), stringResource(R.string.dv7_libdovi_mode_4_sub))
                            )
                            val effectiveOverride = if (overrideEnabled) playerSettings.dv7LibdoviModeOverride else -1
                            val currentLabel = modeOptions.firstOrNull { it.value == effectiveOverride }?.title
                                ?: modeOptions.first().title
                            SettingsGroupCard(
                                modifier = Modifier.fillMaxWidth(),
                                title = stringResource(R.string.advanced_section_dv_diagnostics)
                            ) {
                                SettingsActionRow(
                                    title = stringResource(R.string.dv7_libdovi_mode_row_title),
                                    subtitle = stringResource(R.string.dv7_libdovi_mode_caption),
                                    value = currentLabel,
                                    onClick = { showModeDialog = true },
                                    enabled = overrideEnabled
                                )
                            }
                            if (showModeDialog) {
                                SettingsSingleChoiceDialog(
                                    title = stringResource(R.string.dv7_libdovi_mode_row_title),
                                    subtitle = stringResource(R.string.dv7_libdovi_mode_caption),
                                    options = modeOptions,
                                    selectedValue = effectiveOverride,
                                    onOptionSelected = { value ->
                                        scope.launch { playbackViewModel.setDv7LibdoviModeOverride(value) }
                                        showModeDialog = false
                                    },
                                    onDismiss = { showModeDialog = false },
                                    width = 460.dp,
                                    maxHeight = 360.dp
                                )
                            }
                        }

                        diagnosticsCardItems(
                            diagnostics = lastPlayback,
                            dvCurrentlyEnabled = playerSettings.dv7HandlingMode != Dv7HandlingMode.OFF
                        )
                    }
                }
            }
            SettingsVerticalScrollIndicators(state = listState)
        }
    }

    if (showSentryDialog) {
        SentrySettingsDialog(
            enabled = uiState.sentryEnabled,
            onConfirm = {
                advancedViewModel.onEvent(
                    AdvancedSettingsEvent.SetSentryEnabled(!uiState.sentryEnabled)
                )
            },
            onDismiss = { showSentryDialog = false }
        )
    }
}
