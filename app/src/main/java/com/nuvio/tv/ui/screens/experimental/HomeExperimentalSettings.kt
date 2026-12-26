package com.nuvio.tv.ui.screens.experimental

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.APPS_SORT_THEMSELVES
import com.nuvio.tv.core.apps.TV_INPUTS_AMONG_APPS
import com.nuvio.tv.core.launcher.AccessibilityWatchdog
import com.nuvio.tv.core.launcher.DATA_USED_TODAY
import com.nuvio.tv.core.launcher.LauncherAccessibilityService
import com.nuvio.tv.core.notification.LauncherNotificationListenerService
import com.nuvio.tv.core.notification.MutedApps
import com.nuvio.tv.core.notification.NOTIFICATION_POPUPS
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.home.AERIAL_ON_HOME
import com.nuvio.tv.ui.screens.home.DAY_NIGHT_SKY
import com.nuvio.tv.ui.screens.home.DIM_WATCHED
import com.nuvio.tv.ui.screens.home.HIDE_WATCHED
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Experimental › Settings: what is new on Home. */
val HOME_EXPERIMENTS = ExperimentalSection(R.string.experimental_section_home, listOf(AERIAL_ON_HOME, DAY_NIGHT_SKY, DIM_WATCHED, HIDE_WATCHED, DATA_USED_TODAY))

/** Experimental › Settings: what is new on the Apps row. */
val APPS_EXPERIMENTS = ExperimentalSection(R.string.experimental_section_apps, listOf(APPS_SORT_THEMSELVES, TV_INPUTS_AMONG_APPS))

/** Experimental › Settings: what is new about other apps' notifications. */
val NOTIFICATION_EXPERIMENTS = ExperimentalSection(R.string.experimental_section_notifications, listOf(NOTIFICATION_POPUPS)) { NotificationRows() }

/** What the pop-ups still need from Android, while it is missing, and the muted apps. */
@Composable
private fun NotificationRows() {
    val context = LocalContext.current
    val popups by remember { NOTIFICATION_POPUPS.on(context) }.collectAsState()
    var access by remember { mutableStateOf(LauncherNotificationListenerService.isAccessGranted(context)) }
    LifecycleResumeEffect(Unit) {
        access = LauncherNotificationListenerService.isAccessGranted(context)
        onPauseOrDispose { }
    }
    if (!access) SettingsActionRow(
        title = stringResource(R.string.notification_access_title),
        subtitle = stringResource(R.string.notification_popups_need_access),
        onClick = { LauncherNotificationListenerService.openAccessSettings(context) }
    )
    AccessibilityServiceRow(popups)
    MutedAppsRow()
}

/** For something that shows over other apps: turns Nuvio's accessibility service on once it is [needed], or has a row to do it by hand. */
@Composable
internal fun AccessibilityServiceRow(needed: Boolean) {
    val context = LocalContext.current
    var service by remember { mutableStateOf(LauncherAccessibilityService.isServiceEnabled(context)) }
    LaunchedEffect(needed) {
        if (needed && !service) service = AccessibilityWatchdog.ensureEnabled(context)
    }
    LifecycleResumeEffect(Unit) {
        service = LauncherAccessibilityService.isServiceEnabled(context)
        onPauseOrDispose { }
    }
    if (needed && !service) SettingsActionRow(
        title = stringResource(R.string.notification_popups_service),
        subtitle = stringResource(R.string.notification_popups_need_service),
        onClick = { LauncherAccessibilityService.openAccessibilitySettings(context) }
    )
}

@Composable
private fun MutedAppsRow() {
    val context = LocalContext.current
    val muted = remember { MutedApps.flow(context) }.collectAsState().value.orEmpty()
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(
        title = stringResource(R.string.muted_apps),
        subtitle = stringResource(R.string.muted_apps_sub),
        value = if (muted.isEmpty()) stringResource(R.string.muted_apps_none) else muted.size.toString(),
        enabled = muted.isNotEmpty() || open,
        onClick = { open = true }
    )
    if (open && muted.isEmpty()) open = false
    if (!open) return
    val names by produceState(emptyMap<String, String>(), muted) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            muted.associateWith { name -> runCatching { pm.getApplicationLabel(pm.getApplicationInfo(name, 0)).toString() }.getOrDefault(name) }
        }
    }
    val first = remember { FocusRequester() }
    val listed = names.filterKeys { it in muted }.entries.sortedBy { it.value.lowercase() }
    LaunchedEffect(listed.size) { first.tryRequestFocus() }
    NuvioMenuDialog(title = stringResource(R.string.muted_apps), subtitle = stringResource(R.string.muted_apps_pick), onDismiss = { open = false }, suppressFirstKeyUp = false) {
        listed.forEachIndexed { i, (name, label) ->
            NuvioMenuRow(label, onClick = { MutedApps.setMuted(context, name, false) }, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier)
        }
    }
}
