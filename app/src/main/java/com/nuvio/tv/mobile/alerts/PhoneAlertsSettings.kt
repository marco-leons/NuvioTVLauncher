package com.nuvio.tv.mobile.alerts

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.mobile.MobileRemote
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import dagger.hilt.android.EntryPointAccessors

/** Whether the notification switches are open. Kept here like [com.nuvio.tv.mobile.MobileCameras], so turning the phone keeps them. */
internal object PhoneAlertsSettings {
    var open by mutableStateOf(false)
}

/** Settings shows them from its root. */
@Composable
internal fun PhoneAlertsSettingsHost() {
    if (PhoneAlertsSettings.open) {
        val app = LocalContext.current.applicationContext
        val entry = remember { EntryPointAccessors.fromApplication(app, PhoneAlertsEntryPoint::class.java) }
        val tv by entry.tvLink().selectedId.collectAsStateWithLifecycle()
        val twitch by remember { entry.twitchAlerts().signedIn }.collectAsStateWithLifecycle(true)
        PhoneAlertsDialog(hasTv = tv != null, twitchSignedIn = twitch) { PhoneAlertsSettings.open = false }
    }
    DisposableEffect(Unit) { onDispose { PhoneAlertsSettings.open = false } }
}

/** The phone's notification switches. */
@Composable
internal fun PhoneAlertsDialog(hasTv: Boolean, twitchSignedIn: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(PhoneAlerts.allowed(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = PhoneAlerts.allowed(context) }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.phone_alerts_title)) {
        if (!allowed) {
            SettingsActionRow(
                title = stringResource(R.string.phone_alerts_allow),
                subtitle = stringResource(R.string.phone_alerts_allow_sub),
                onClick = { openAndroidSettings(context) }
            )
        }
        KindSwitch(PhoneAlerts.Kind.SHOWS, stringResource(R.string.phone_alerts_shows), stringResource(R.string.phone_alerts_shows_sub))
        KindSwitch(PhoneAlerts.Kind.GAMES, stringResource(R.string.phone_alerts_games), stringResource(R.string.phone_alerts_games_sub))
        KindSwitch(
            PhoneAlerts.Kind.TWITCH, stringResource(R.string.phone_alerts_twitch),
            stringResource(if (twitchSignedIn) R.string.phone_alerts_twitch_sub else R.string.phone_alerts_twitch_signed_out)
        )
        if (!hasTv) {
            SettingsActionRow(
                title = stringResource(R.string.phone_alerts_connect_tv),
                subtitle = stringResource(R.string.phone_alerts_connect_tv_sub),
                onClick = {
                    onDismiss()
                    MobileRemote.open = true
                }
            )
        }
    }
}

@Composable
private fun KindSwitch(kind: PhoneAlerts.Kind, title: String, subtitle: String) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(PhoneAlerts.isOn(context, kind)) }
    SettingsToggleRow(title = title, subtitle = subtitle, checked = on, onToggle = {
        on = !on
        PhoneAlerts.setOn(context, kind, on)
    })
}

private fun openAndroidSettings(context: Context) {
    val page = if (android.os.Build.VERSION.SDK_INT >= 26) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
    }
    runCatching { context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
