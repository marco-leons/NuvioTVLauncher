package com.nuvio.tv.ui.screens.experimental

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.AccessibilityWatchdog
import com.nuvio.tv.core.launcher.LauncherAccessibilityService
import com.nuvio.tv.ui.screens.ambient.SCREENSAVER_OFF_AFTER
import com.nuvio.tv.ui.screens.ambient.SCREENSAVER_SCENE
import com.nuvio.tv.ui.screens.settings.SettingsActionRow

/** Experimental › Settings: what is new about the screensaver. */
val SCREENSAVER_EXPERIMENTS = ExperimentalSection(R.string.experimental_section_screensaver, emptyList()) { ScreensaverRows() }

@Composable
private fun ScreensaverRows() {
    val context = LocalContext.current
    ExperimentalChoiceRow(SCREENSAVER_SCENE) { stringResource(it.label) }
    ExperimentalChoiceRow(SCREENSAVER_OFF_AFTER) {
        if (it == 0) stringResource(R.string.screensaver_off_never) else pluralStringResource(R.plurals.ambient_mode_timeout_minutes, it, it)
    }
    val turnsOff = SCREENSAVER_OFF_AFTER.of(remember { SCREENSAVER_OFF_AFTER.saved(context) }.collectAsState().value) > 0
    var service by remember { mutableStateOf(LauncherAccessibilityService.isServiceEnabled(context)) }
    LaunchedEffect(turnsOff) { if (turnsOff && !service) service = AccessibilityWatchdog.ensureEnabled(context) }
    LifecycleResumeEffect(Unit) {
        service = LauncherAccessibilityService.isServiceEnabled(context)
        onPauseOrDispose { }
    }
    if (turnsOff && !service) SettingsActionRow(
        title = stringResource(R.string.notification_popups_service),
        subtitle = stringResource(R.string.screensaver_off_needs_service),
        onClick = { LauncherAccessibilityService.openAccessibilitySettings(context) }
    )
}
