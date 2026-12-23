package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.core.apps.AppHidden
import com.nuvio.tv.core.notification.LauncherNotificationItem
import com.nuvio.tv.core.notification.LauncherNotificationListenerService
import com.nuvio.tv.launcher.launcherApps
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * The apps (package names) whose notifications stay out of the gear panel, picked in Edit Panel. They aren't cleared,
 * only not listed there. Kept with [GearPanelTiles], so Settings Sync carries them to other TVs.
 */
internal object GearNotifications {
    private const val KEY = "hidden_notifications"

    private val _hidden = MutableStateFlow<Set<String>?>(null)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(GearPanelTiles.PREFS, Context.MODE_PRIVATE)

    fun hidden(context: Context): StateFlow<Set<String>?> {
        if (_hidden.value == null) _hidden.value = AppHidden.decode(prefs(context).getString(KEY, null))
        return _hidden
    }

    fun toggle(context: Context, packageName: String) {
        val now = hidden(context).value.orEmpty()
        val next = if (packageName in now) now - packageName else now + packageName
        prefs(context).edit().putString(KEY, AppHidden.encode(next)).apply()
        _hidden.value = next
    }

    /** Settings Sync wrote this from another TV: read it again. */
    fun reload(context: Context) { _hidden.value = null; hidden(context) }
}

/** The notifications waiting now that the gear panel may list, newest first. */
@Composable
internal fun rememberGearNotifications(): List<LauncherNotificationItem> {
    val context = LocalContext.current
    val hidden = remember { GearNotifications.hidden(context) }.collectAsState().value.orEmpty()
    val all by LauncherNotificationListenerService.notifications.collectAsStateWithLifecycle()
    return remember(all, hidden) { all.filter { it.packageName !in hidden } }
}

/** Edit Panel's Choose Notifications: every app, the ones with a notification waiting first. */
@Composable
internal fun GearNotificationsPicker(focus: FocusRequester) {
    val context = LocalContext.current
    val hidden = remember { GearNotifications.hidden(context) }.collectAsState().value.orEmpty()
    // Read once, so the list doesn't move under the highlight. Apps without an icon of their own (the TV's system
    // apps) are only known while they have a notification waiting, or once they are switched off.
    val apps = produceState(initialValue = emptyList<Pair<String, String>>()) {
        val waiting = LauncherNotificationListenerService.notifications.value.map { it.packageName to it.appName }
        val installed = launcherApps(context).apps.first().map { it.packageName to it.label }
        val off = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            GearNotifications.hidden(context).value.orEmpty().mapNotNull { name ->
                runCatching { name to pm.getApplicationLabel(pm.getApplicationInfo(name, 0)).toString() }.getOrNull()
            }
        }
        value = (waiting + (installed + off).sortedBy { it.second.lowercase() }).distinctBy { it.first }
    }.value
    // The list can take longer than Edit Panel waits for its first row.
    LaunchedEffect(apps.isEmpty()) {
        if (apps.isEmpty()) return@LaunchedEffect
        withFrameNanos { }
        focus.tryRequestFocus()
    }
    LazyColumn(
        contentPadding = PaddingValues(vertical = NuvioTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        items(apps, key = { it.first }) { app ->
            SettingsToggleRow(
                title = app.second,
                subtitle = null,
                checked = app.first !in hidden,
                onToggle = { GearNotifications.toggle(context, app.first) },
                modifier = if (app == apps.first()) Modifier.focusRequester(focus) else Modifier
            )
        }
    }
}
