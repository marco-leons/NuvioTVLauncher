package com.nuvio.tv.mobile.alerts

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.calendar.CalendarFollow
import com.nuvio.tv.livetv.calendar.bestHit
import com.nuvio.tv.livetv.calendar.start
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** While the app is open on a phone or tablet: keeps [PhoneAlerts]' plan the same as what you follow. Nothing on a TV. */
@SuppressLint("InlinedApi") // shouldAsk is false below Android 13
@Composable
internal fun PhoneAlertsHost() {
    if (!rememberIsPhoneDevice()) return
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        PhoneAlertRefreshJob.schedule(context)
        launch { withContext(Dispatchers.Default) { keepPlanned(context.applicationContext) } }
        while (true) {
            delay(ASK_EVERY_MS)
            if (PhoneAlerts.shouldAsk(context)) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

private const val ASK_EVERY_MS = 5_000L

@OptIn(FlowPreview::class)
private suspend fun keepPlanned(context: Context): Unit = coroutineScope {
    val entry = EntryPointAccessors.fromApplication(context, CalendarEntryPoint::class.java)
    val prefs = entry.liveTvPreferences()
    val calendar = entry.liveCalendarRepository()
    val sports = entry.sportsRepository()
    prefs.activeProfileReady.first { it }
    launch {
        prefs.userState.map { it.reminders }.distinctUntilChanged().collect {
            PhoneAlerts.replace(context, AlertSource.REMINDER, PhoneAlertPlanner.reminders(it, System.currentTimeMillis()))
        }
    }
    calendar.start()
    launch {
        combine(calendar.state, prefs.calendarFollows) { state, follows -> state to follows }.debounce(2_000).collect { (state, follows) ->
            // Not looked up yet: what was planned last time stays.
            if (state.updatedAt == 0L) return@collect
            PhoneAlerts.replace(
                context, AlertSource.BELL,
                PhoneAlertPlanner.bells(state.entries, CalendarFollow.decode(follows), System.currentTimeMillis(), calendar::bestHit)
            )
        }
    }
    launch {
        combine(sports.known, prefs.sportsMineJson, prefs.sportsSettingsJson, prefs.sportsShowInSidebar) { events, follows, settings, shown ->
            val s = SportsSettings.fromJson(settings)
            Triple(events, SportsFollows.fromJson(follows), if (shown == null) s else s.copy(showInSidebar = shown))
        }.debounce(2_000).collect { (events, follows, settings) ->
            PhoneAlerts.replace(
                context, AlertSource.GAME,
                PhoneAlertPlanner.games(events, PhoneAlerts.plan(context), follows, settings, System.currentTimeMillis())
            )
        }
    }
}
