package com.nuvio.tv.ui.screens.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.findActivity
import com.nuvio.tv.updater.UpdateChannel
import com.nuvio.tv.updater.UpdateUiState
import com.nuvio.tv.updater.UpdateViewModel

/** The app's own updates, on the About page. */
@Composable
internal fun UpdateSettings(initialFocusRequester: FocusRequester?, modifier: Modifier = Modifier) {
    val viewModel: UpdateViewModel = hiltViewModel(LocalContext.current.findActivity() as ComponentActivity) // The side menu's settings are in a window of their own
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.consumeFeedbackMessage() } // What an earlier visit's check found
    UpdateRows(
        state,
        first = if (initialFocusRequester != null) modifier.focusRequester(initialFocusRequester) else modifier,
        onChannel = viewModel::setUpdateChannel,
        onCheck = { viewModel.checkForUpdates(force = true, showNoUpdateFeedback = true) },
        onAutoInstall = viewModel::setAutoInstallEnabled,
        onNotice = viewModel::setAutoInstallNoticeEnabled,
        onBanner = viewModel::setUpdateBannerEnabled,
        onOptimize = viewModel::setOptimizeDuringInstall
    )
}

/** Which updates, looking for one now, and how they get in. The check tells how it went in its own row. */
@Composable
internal fun UpdateRows(
    state: UpdateUiState,
    first: Modifier,
    onChannel: (UpdateChannel) -> Unit,
    onCheck: () -> Unit,
    onAutoInstall: (Boolean) -> Unit,
    onNotice: (Boolean) -> Unit,
    onBanner: (Boolean) -> Unit,
    onOptimize: (Boolean) -> Unit
) {
    val privateTester = BuildConfig.NUVIO_CHANNEL == "test"
    if (!privateTester) {
        val beta = state.updateChannel == UpdateChannel.BETA
        SettingsActionRow(
            title = stringResource(R.string.about_update_channel_title),
            subtitle = stringResource(R.string.setting_about_channel),
            onClick = { onChannel(if (beta) UpdateChannel.STABLE else UpdateChannel.BETA) },
            modifier = first,
            mark = { PairMark(stringResource(R.string.update_channel_stable), stringResource(R.string.update_channel_beta), beta) }
        )
    }
    SettingsActionRow(
        title = stringResource(R.string.about_check_updates),
        subtitle = stringResource(R.string.about_check_updates_subtitle),
        value = when {
            state.isChecking -> stringResource(R.string.update_checking)
            state.feedbackMessage != null -> state.feedbackMessage
            state.isUpdateAvailable -> stringResource(R.string.update_found)
            else -> null
        },
        end = RowEnd.NOTHING,
        onClick = { if (!state.isChecking) onCheck() },
        modifier = if (privateTester) first else Modifier
    )

    val auto = stringResource(R.string.about_update_auto_install_title)
    if (state.autoInstallSupported) {
        SettingsToggleRow(auto, stringResource(R.string.about_update_auto_install_subtitle), state.autoInstallEnabled, { onAutoInstall(!state.autoInstallEnabled) })
        SettingsUnder(auto, shown = state.autoInstallEnabled) {
            SettingsToggleRow(
                stringResource(R.string.about_update_auto_install_notice_title), stringResource(R.string.about_update_auto_install_notice_subtitle),
                state.autoInstallNoticeEnabled, { onNotice(!state.autoInstallNoticeEnabled) }
            )
        }
    }
    // With them installed by themselves there is nothing to offer.
    @Composable
    fun Banner() = SettingsToggleRow(
        stringResource(R.string.about_update_banner_title), stringResource(R.string.about_update_banner_subtitle),
        state.updateBannerEnabled, { onBanner(!state.updateBannerEnabled) }
    )
    if (state.autoInstallSupported) SettingsUnder(auto, shown = !state.autoInstallEnabled, whileOn = false) { Banner() } else Banner()

    if (state.optimizeDuringInstallSupported) SettingsToggleRow(
        stringResource(R.string.about_update_optimize_install_title), stringResource(R.string.about_update_optimize_install_subtitle),
        state.optimizeDuringInstall, { onOptimize(!state.optimizeDuringInstall) }
    )
}
