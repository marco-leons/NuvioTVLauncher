package com.nuvio.tv.mobile.alerts

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.nuvio.tv.core.util.scheduleSafely
import com.nuvio.tv.livetv.sports.SportsEntryPoint
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.refreshFollowedGames
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** A few times a day with the app closed: reads your teams' games again, for new ones and ones that moved. */
class PhoneAlertRefreshJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            runCatching { refresh() }.onFailure { Log.w("PhoneAlerts", "Couldn't refresh the games", it) }
            jobFinished(params, false)
        }
        return true
    }

    private suspend fun refresh() {
        val entry = EntryPointAccessors.fromApplication(applicationContext, SportsEntryPoint::class.java)
        val prefs = entry.sportsLivePrefs()
        val follows = SportsFollows.fromJson(prefs.sportsMineJson.first())
        val settings = SportsSettings.fromJson(prefs.sportsSettingsJson.first()).copy(showInSidebar = prefs.sportsShowInSidebarNow())
        if (!settings.showInSidebar || !PhoneAlerts.isOn(this, PhoneAlerts.Kind.GAMES)) return
        if (follows.isEmpty && follows.reminders.isEmpty()) return
        val events = entry.sportsRepository().refreshFollowedGames(follows)
        PhoneAlerts.replace(this, AlertSource.GAME, PhoneAlertPlanner.games(events, PhoneAlerts.plan(this), follows, settings, System.currentTimeMillis()))
    }

    override fun onStopJob(params: JobParameters): Boolean {
        scope.cancel()
        return true
    }

    companion object {
        private const val JOB_ID = 10_020
        private const val EVERY_MS = 6 * 3_600_000L

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(JOB_ID) != null) return
            scheduler.scheduleSafely(
                JobInfo.Builder(JOB_ID, ComponentName(context, PhoneAlertRefreshJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(EVERY_MS)
                    .setPersisted(true)
                    .build()
            )
        }
    }
}
