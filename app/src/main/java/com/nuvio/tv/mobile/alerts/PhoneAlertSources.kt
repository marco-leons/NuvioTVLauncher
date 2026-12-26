package com.nuvio.tv.mobile.alerts

import android.content.Context
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.calendar.CalendarFollow
import com.nuvio.tv.livetv.calendar.bestHit
import com.nuvio.tv.livetv.calendar.start
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.SportsSettings
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Works out this device's own alerts, and again whenever what you follow changes, for as long as it is collected.
 * [saved]: what was worked out last time; [keep] gets each source's new list.
 */
@OptIn(FlowPreview::class)
internal suspend fun planAlerts(context: Context, saved: () -> List<PhoneAlert>, keep: (AlertSource, List<PhoneAlert>) -> Unit): Unit = coroutineScope {
    val entry = EntryPointAccessors.fromApplication(context, CalendarEntryPoint::class.java)
    val prefs = entry.liveTvPreferences()
    val calendar = entry.liveCalendarRepository()
    val sports = entry.sportsRepository()
    prefs.activeProfileReady.first { it }
    launch {
        prefs.userState.map { it.reminders }.distinctUntilChanged().collect {
            keep(AlertSource.REMINDER, PhoneAlertPlanner.reminders(it, System.currentTimeMillis()))
        }
    }
    calendar.start()
    launch {
        combine(calendar.state, prefs.calendarFollows) { state, follows -> state to follows }.debounce(2_000).collect { (state, follows) ->
            // Not looked up yet: what was planned last time stays.
            if (state.updatedAt == 0L) return@collect
            keep(AlertSource.BELL, PhoneAlertPlanner.bells(state.entries, CalendarFollow.decode(follows), System.currentTimeMillis(), calendar::bestHit))
        }
    }
    launch {
        combine(sports.known, prefs.sportsMineJson, prefs.sportsSettingsJson, prefs.sportsShowInSidebar) { events, follows, settings, shown ->
            val s = SportsSettings.fromJson(settings)
            Triple(events, SportsFollows.fromJson(follows), if (shown == null) s else s.copy(showInSidebar = shown))
        }.debounce(2_000).collect { (events, follows, settings) ->
            keep(AlertSource.GAME, PhoneAlertPlanner.games(events, saved(), follows, settings, System.currentTimeMillis()))
        }
    }
}
