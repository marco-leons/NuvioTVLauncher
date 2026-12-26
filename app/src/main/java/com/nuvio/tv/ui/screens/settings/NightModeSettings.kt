package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.AccessibilityWatchdog
import com.nuvio.tv.core.night.NightSchedule
import com.nuvio.tv.livetv.record.repeatTime
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.screens.home.LauncherClockFormat

private enum class NightDialog { START, END, DIM, WARM }

/** Settings → Appearance → Night Mode (see [NightSchedule]). */
@Composable
internal fun NightModeSettingsCard() {
    val context = LocalContext.current
    val settings by NightSchedule.settings.collectAsStateWithLifecycle()
    val active by NightSchedule.active.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<NightDialog?>(null) }

    SettingsGroupCard(
        modifier = Modifier.fillMaxWidth(),
        title = stringResource(R.string.audio_night_mode),
        subtitle = stringResource(R.string.night_desc)
    ) {
        SettingsToggleRow(
            title = stringResource(R.string.audio_night_mode),
            subtitle = nightModeStatus(),
            checked = active,
            onToggle = NightSchedule::toggle
        )
        SettingsToggleRow(
            title = stringResource(R.string.night_scheduled),
            subtitle = stringResource(R.string.night_scheduled_desc),
            checked = settings.scheduled,
            onToggle = { NightSchedule.set(settings.copy(scheduled = !settings.scheduled)) }
        )
        SettingsActionRow(
            title = stringResource(R.string.night_start),
            subtitle = null,
            value = nightTime(settings.from),
            enabled = settings.scheduled,
            onClick = { dialog = NightDialog.START }
        )
        // Also when it's switched on by hand.
        SettingsActionRow(
            title = stringResource(R.string.night_end),
            subtitle = null,
            value = nightTime(settings.until),
            onClick = { dialog = NightDialog.END }
        )
        SettingsActionRow(
            title = stringResource(R.string.night_dim),
            subtitle = null,
            value = stringResource(settings.dim.label),
            onClick = { dialog = NightDialog.DIM }
        )
        SettingsActionRow(
            title = stringResource(R.string.night_warm),
            subtitle = null,
            value = stringResource(settings.warm.label),
            onClick = { dialog = NightDialog.WARM }
        )
        SettingsToggleRow(
            title = stringResource(R.string.night_quiet),
            subtitle = stringResource(R.string.night_quiet_desc),
            checked = settings.quieterLoudScenes,
            onToggle = { NightSchedule.set(settings.copy(quieterLoudScenes = !settings.quieterLoudScenes)) }
        )
        // A phone doesn't get Nuvio's accessibility service, and has a night light of its own.
        if (!MobileMode.isPhoneDevice(context)) SettingsToggleRow(
            title = stringResource(R.string.night_apps),
            subtitle = stringResource(R.string.night_apps_desc),
            checked = settings.otherApps,
            onToggle = {
                NightSchedule.set(settings.copy(otherApps = !settings.otherApps))
                if (!settings.otherApps) AccessibilityWatchdog.ensureEnabled(context)
            }
        )
    }

    when (val open = dialog) {
        null -> Unit
        NightDialog.START, NightDialog.END -> {
            val start = open == NightDialog.START
            SettingsSingleChoiceDialog(
                title = stringResource(if (start) R.string.night_start else R.string.night_end),
                // The other time isn't offered: Night Mode would have no length.
                options = HALF_HOURS.filter { it != if (start) settings.until else settings.from }
                    .map { SettingsPickerOption(it, nightTime(it)) },
                selectedValue = if (start) settings.from else settings.until,
                onOptionSelected = {
                    NightSchedule.set(if (start) settings.copy(from = it) else settings.copy(until = it))
                    dialog = null
                },
                onDismiss = { dialog = null }
            )
        }
        NightDialog.DIM, NightDialog.WARM -> {
            val dim = open == NightDialog.DIM
            SettingsSingleChoiceDialog(
                title = stringResource(if (dim) R.string.night_dim else R.string.night_warm),
                options = NightSchedule.Level.entries.map { SettingsPickerOption(it, stringResource(it.label)) },
                selectedValue = if (dim) settings.dim else settings.warm,
                onOptionSelected = {
                    NightSchedule.set(if (dim) settings.copy(dim = it) else settings.copy(warm = it))
                    dialog = null
                },
                onDismiss = { dialog = null }
            )
        }
    }
}

private val HALF_HOURS = (0 until 24 * 60 step 30).toList()

@Composable
private fun nightTime(minuteOfDay: Int): String = repeatTime(minuteOfDay, LauncherClockFormat.is24(LocalContext.current))

/** "On until 07:00", "From 22:00" or "Off", here and on the gear panel's tile. */
@Composable
internal fun nightModeStatus(): String {
    val settings by NightSchedule.settings.collectAsStateWithLifecycle()
    val active by NightSchedule.active.collectAsStateWithLifecycle()
    return when {
        active -> stringResource(R.string.night_on_until, nightTime(settings.until))
        settings.scheduled -> stringResource(R.string.night_from, nightTime(settings.from))
        else -> stringResource(R.string.audio_night_mode_off)
    }
}
