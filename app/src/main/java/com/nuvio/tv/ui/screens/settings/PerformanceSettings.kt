package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.launch

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
private interface ClearCwCacheEntryPoint {
    fun cwEnrichmentCache(): com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache
    fun calendarRepository(): com.nuvio.tv.core.calendar.CalendarRepository
    fun profileManager(): com.nuvio.tv.core.profile.ProfileManager
}

/** Settings → System → Performance: scrolling and picture options for slower TVs, and clearing the cache. */
@Composable
internal fun PerformanceSettingsContent(
    initialFocusRequester: FocusRequester?,
    viewModel: AdvancedSettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_performance),
            subtitle = stringResource(R.string.settings_performance_subtitle)
        )
        SettingsGroupCard(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)
            ) {
                SettingsToggleRow(
                    title = stringResource(R.string.advanced_fast_horizontal_navigation),
                    subtitle = stringResource(R.string.advanced_fast_horizontal_navigation_subtitle),
                    checked = uiState.fastHorizontalNavigationEnabled,
                    onToggle = {
                        viewModel.onEvent(
                            AdvancedSettingsEvent.SetFastHorizontalNavigationEnabled(
                                !uiState.fastHorizontalNavigationEnabled
                            )
                        )
                    },
                    modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
                )
                SettingsToggleRow(
                    title = stringResource(R.string.advanced_nuvio_focus_scroll),
                    subtitle = stringResource(R.string.advanced_nuvio_focus_scroll_subtitle),
                    checked = uiState.smoothBringIntoViewEnabled,
                    onToggle = {
                        viewModel.onEvent(
                            AdvancedSettingsEvent.SetSmoothBringIntoViewEnabled(
                                !uiState.smoothBringIntoViewEnabled
                            )
                        )
                    }
                )
                SettingsToggleRow(
                    title = stringResource(R.string.advanced_rgb565),
                    subtitle = stringResource(R.string.advanced_rgb565_subtitle),
                    checked = uiState.rgb565Enabled,
                    onToggle = {
                        viewModel.onEvent(
                            AdvancedSettingsEvent.SetRgb565Enabled(
                                !uiState.rgb565Enabled
                            )
                        )
                    }
                )
                SettingsToggleRow(
                    title = stringResource(R.string.advanced_hardware_bitmaps),
                    subtitle = stringResource(R.string.advanced_hardware_bitmaps_subtitle),
                    checked = uiState.hardwareBitmapsEnabled,
                    onToggle = {
                        viewModel.onEvent(
                            AdvancedSettingsEvent.SetHardwareBitmapsEnabled(
                                !uiState.hardwareBitmapsEnabled
                            )
                        )
                    }
                )
                var cleared by remember { mutableStateOf(false) }
                SettingsActionRow(
                    title = stringResource(R.string.advanced_clear_cw_cache),
                    subtitle = if (cleared) {
                        stringResource(R.string.advanced_clear_cw_cache_done)
                    } else {
                        stringResource(R.string.advanced_clear_cw_cache_subtitle)
                    },
                    onClick = {
                        if (!cleared) {
                            val entryPoint = dagger.hilt.android.EntryPointAccessors
                                .fromApplication(
                                    context.applicationContext,
                                    ClearCwCacheEntryPoint::class.java
                                )
                            // The profile the user cleared from, before any switch can land.
                            val profileId = entryPoint.profileManager().activeProfileId.value
                            scope.launch {
                                entryPoint.cwEnrichmentCache().clearAll(profileId)
                                entryPoint.calendarRepository().expireAll()
                                cleared = true
                            }
                        }
                    }
                )
            }
        }
    }
}
