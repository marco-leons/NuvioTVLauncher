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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * With the app closed. A few times a day it asks the TV what is coming and reads your teams' games again, for new ones and
 * ones that moved. Every quarter of an hour, when signed in to Twitch, it asks who is live.
 */
class PhoneAlertRefreshJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = HashMap<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        running[params.jobId] = scope.launch {
            try {
                val entry = EntryPointAccessors.fromApplication(applicationContext, PhoneAlertsEntryPoint::class.java)
                if (params.jobId == TWITCH) {
                    entry.twitchAlerts().check()
                } else {
                    launch { entry.phoneAlertsLink().sync(fresh = true) }
                    if (PhoneAlerts.isOn(applicationContext, PhoneAlerts.Kind.GAMES)) {
                        refreshGames(applicationContext, { PhoneAlerts.plan(applicationContext, PhoneAlerts.Plan.HERE) }) { source, alerts ->
                            PhoneAlerts.replace(applicationContext, source, alerts)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("PhoneAlerts", "Couldn't refresh", e)
            }
        }.also { job -> job.invokeOnCompletion { if (it == null) jobFinished(params, false) } }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return true
    }

    companion object {
        private const val COMING = 10_020
        private const val TWITCH = 10_021

        fun schedule(context: Context) = schedule(context, COMING, 6 * 3_600_000L)

        /** Only runs while [on]: signed in, and not switched off. */
        fun scheduleTwitch(context: Context, on: Boolean) {
            if (on) schedule(context, TWITCH, 15 * 60_000L) else context.getSystemService(JobScheduler::class.java)?.cancel(TWITCH)
        }

        fun checksTwitch(context: Context): Boolean = pending(context.getSystemService(JobScheduler::class.java), TWITCH)

        private fun pending(scheduler: JobScheduler?, id: Int) = scheduler?.allPendingJobs?.any { it.id == id } == true

        private fun schedule(context: Context, id: Int, every: Long) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (pending(scheduler, id)) return
            scheduler.scheduleSafely(
                JobInfo.Builder(id, ComponentName(context, PhoneAlertRefreshJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(every)
                    .setPersisted(true)
                    .build()
            )
        }
    }
}

/** Reads the followed games now and gives [keep] the new list. [saved]: the list so far. */
internal suspend fun refreshGames(context: Context, saved: () -> List<PhoneAlert>, keep: (AlertSource, List<PhoneAlert>) -> Unit) {
    val entry = EntryPointAccessors.fromApplication(context, SportsEntryPoint::class.java)
    val prefs = entry.sportsLivePrefs()
    val follows = SportsFollows.fromJson(prefs.sportsMineJson.first())
    val settings = SportsSettings.fromJson(prefs.sportsSettingsJson.first()).copy(showInSidebar = prefs.sportsShowInSidebarNow())
    if (!settings.showInSidebar || (follows.isEmpty && follows.reminders.isEmpty())) return
    val events = entry.sportsRepository().refreshFollowedGames(follows)
    keep(AlertSource.GAME, PhoneAlertPlanner.games(events, saved(), follows, settings, System.currentTimeMillis()))
}
