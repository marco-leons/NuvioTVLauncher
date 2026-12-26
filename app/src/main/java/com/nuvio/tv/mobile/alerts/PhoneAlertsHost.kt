package com.nuvio.tv.mobile.alerts

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.core.phonelink.TvLinkState
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** While the app is open on a phone or tablet: keeps [PhoneAlerts]' plan the same as what you follow. Nothing on a TV. */
@SuppressLint("InlinedApi") // shouldAsk is false below Android 13
@Composable
internal fun PhoneAlertsHost() {
    if (!rememberIsPhoneDevice()) return
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        val app = context.applicationContext
        val entry = EntryPointAccessors.fromApplication(app, PhoneAlertsEntryPoint::class.java)
        PhoneAlertRefreshJob.schedule(app)
        launch(Dispatchers.Default) {
            planAlerts(app, { PhoneAlerts.plan(app, PhoneAlerts.Plan.HERE) }) { source, alerts -> PhoneAlerts.replace(app, source, alerts) }
        }
        launch(Dispatchers.Default) { keepTvPlanned(entry) }
        launch(Dispatchers.Default) { keepTwitchChecked(app, entry.twitchAlerts()) }
        while (true) {
            delay(ASK_EVERY_MS)
            if (PhoneAlerts.shouldAsk(context)) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

private const val ASK_EVERY_MS = 5_000L
private const val SYNC_AGAIN_MS = 60_000L

/** The TV's list: now, when another TV is chosen, and when the phone connects with it for something else. */
private suspend fun keepTvPlanned(entry: PhoneAlertsEntryPoint): Unit = coroutineScope {
    val link = entry.tvLink()
    val alerts = entry.phoneAlertsLink()
    var synced = 0L
    launch {
        link.selectedId.collectLatest {
            synced = SystemClock.elapsedRealtime()
            alerts.sync()
        }
    }
    launch {
        link.state.map { it is TvLinkState.Connected }.distinctUntilChanged().filter { it }.collect {
            if (SystemClock.elapsedRealtime() - synced < SYNC_AGAIN_MS) return@collect
            synced = SystemClock.elapsedRealtime()
            alerts.sync()
        }
    }
}

/** Has Twitch looked at while the phone is signed in there and the switch is on. */
private suspend fun keepTwitchChecked(context: Context, twitch: TwitchAlerts) {
    combine(twitch.signedIn, PhoneAlerts.twitchOn(context)) { signedIn, on -> signedIn && on }.distinctUntilChanged().collect { on ->
        PhoneAlertRefreshJob.scheduleTwitch(context, on)
        if (on) twitch.check() else twitch.forget()
    }
}
