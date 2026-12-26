package com.nuvio.tv.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.InstalledAppsViewModel
import com.nuvio.tv.core.launcher.AccessibilityWatchdog
import com.nuvio.tv.core.launcher.TurnOnStart
import com.nuvio.tv.core.launcher.TurnOnTarget
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.screens.home.inputLabel
import com.nuvio.tv.ui.screens.home.loadPassthroughInputs

/** Settings -> Launcher: When the TV Turns On, and whether that counts for waking from standby ([TurnOnStart]). */
@Composable
internal fun TurnOnStartSettings() {
    val context = LocalContext.current
    if (remember { MobileMode.isPhoneDevice(context) }) return
    var target by remember { mutableStateOf(TurnOnStart.target(context)) }
    var afterStandby by remember { mutableStateOf(TurnOnStart.afterStandby(context)) }
    var choosing by remember { mutableStateOf(false) }
    PageRow(
        label = stringResource(R.string.launcher_settings_turn_on),
        icon = Icons.Default.PowerSettingsNew,
        description = stringResource(R.string.launcher_settings_turn_on_desc),
        value = target?.label ?: stringResource(R.string.launcher_settings_off),
        onClick = { choosing = true }
    )
    if (target != null) {
        SettingsToggleRow(
            title = stringResource(R.string.launcher_settings_turn_on_standby),
            subtitle = stringResource(R.string.launcher_settings_turn_on_standby_desc),
            checked = afterStandby,
            onToggle = {
                afterStandby = !afterStandby
                TurnOnStart.setAfterStandby(context, afterStandby)
                if (afterStandby) AccessibilityWatchdog.ensureEnabled(context)
            }
        )
    }
    if (choosing) {
        val viewModel: InstalledAppsViewModel = hiltViewModel()
        val apps by viewModel.apps.collectAsState()
        val inputs = remember {
            loadPassthroughInputs(context).map { TurnOnTarget(isInput = true, id = it.id, label = inputLabel(context, it)) }
        }
        TurnOnTargetDialog(
            choices = inputs + apps.map { TurnOnTarget(isInput = false, id = it.packageName, label = it.label) },
            selected = target,
            onSelect = {
                target = it
                TurnOnStart.setTarget(context, it)
                // Opening something over another app as the TV wakes needs the Home button override.
                if (it != null && afterStandby) AccessibilityWatchdog.ensureEnabled(context)
                choosing = false
            },
            onDismiss = { choosing = false }
        )
    }
}

/** Off, then [choices]: the TV's HDMI inputs (a separate box has none) and every installed app. */
@Composable
internal fun TurnOnTargetDialog(
    choices: List<TurnOnTarget>,
    selected: TurnOnTarget?,
    onSelect: (TurnOnTarget?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tvInput = stringResource(R.string.profile_tv_inputs_label)
    SettingsSingleChoiceDialog(
        title = stringResource(R.string.launcher_settings_turn_on),
        options = listOf(SettingsPickerOption<TurnOnTarget?>(null, stringResource(R.string.launcher_settings_off))) +
            choices.map { SettingsPickerOption<TurnOnTarget?>(it, it.label, trailing = tvInput.takeIf { _ -> it.isInput }) },
        // By id: an app or input can have been renamed since.
        selectedValue = choices.firstOrNull { it.id == selected?.id && it.isInput == selected.isInput },
        onOptionSelected = onSelect,
        onDismiss = onDismiss
    )
}
