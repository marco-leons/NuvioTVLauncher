package com.nuvio.tv.mobile.alerts

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.nuvio.tv.MainActivity
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.livetv.data.BackgroundWork
import org.json.JSONObject
import java.util.Date

/**
 * Notifications on a phone or tablet for shows and games about to start. The plan is saved on the phone with one alarm for
 * the next of them, so they come with the app closed and the TV off. [PhoneAlertsHost] and [PhoneAlertRefreshJob] keep
 * the plan up to date.
 */
internal object PhoneAlerts {
    private const val PREFS = "phone_alerts"
    private const val KEY_PLAN = "plan"
    private const val KEY_SHOWN = "shown"
    private const val KEY_ASKED = "asked"
    private const val CHANNEL = "phone_alerts"
    const val ACTION_FIRE = "com.nuvio.tv.mobile.alerts.FIRE"

    /** An alarm this late (the phone was off) says nothing any more. */
    private const val LATE_MS = 15 * 60_000L
    private const val KEEP_SHOWN_MS = 3 * 24 * 3_600_000L

    /** The switches in Settings. */
    enum class Kind(val key: String) { SHOWS("shows"), GAMES("games") }

    private val AlertSource.kind: Kind get() = if (this == AlertSource.GAME) Kind.GAMES else Kind.SHOWS

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isOn(context: Context, kind: Kind): Boolean = prefs(context).getBoolean(kind.key, true)

    fun setOn(context: Context, kind: Kind, on: Boolean) {
        prefs(context).edit().putBoolean(kind.key, on).apply()
        arm(context)
    }

    /** Android allows this app to notify. */
    fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** True once, the first time there is something to notify about: the moment to ask for Android's permission. */
    fun shouldAsk(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33 || allowed(context) || prefs(context).getBoolean(KEY_ASKED, false) || waiting(context).isEmpty()) return false
        prefs(context).edit().putBoolean(KEY_ASKED, true).apply()
        return true
    }

    @Synchronized
    fun plan(context: Context): List<PhoneAlert> = PhoneAlert.decode(prefs(context).getString(KEY_PLAN, null))

    /** Puts [alerts] in place of what was planned from [source]. */
    @Synchronized
    fun replace(context: Context, source: AlertSource, alerts: List<PhoneAlert>) {
        val old = plan(context)
        val new = old.filter { it.source != source } + alerts
        if (new == old) return
        prefs(context).edit().putString(KEY_PLAN, PhoneAlert.encode(new)).apply()
        arm(context)
    }

    /** What is still to be notified, soonest first. */
    private fun waiting(context: Context): List<PhoneAlert> {
        val shown = shown(context)
        return plan(context).filter { it.id !in shown && isOn(context, it.source.kind) }.distinctBy { it.id }.sortedBy { it.notifyAt }
    }

    /** Sets the alarm for the next notification. */
    @Synchronized
    fun arm(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(
            context.applicationContext, 0, Intent(context.applicationContext, PhoneAlertReceiver::class.java).setAction(ACTION_FIRE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val next = waiting(context).firstOrNull() ?: return alarms.cancel(pending)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.notifyAt, pending)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.notifyAt, pending)
    }

    /** The alarm went off: notifies what is due and sets the next alarm. */
    @Synchronized
    fun fire(context: Context, now: Long = System.currentTimeMillis()) {
        val due = waiting(context).filter { it.notifyAt <= now }
        due.filter { now < it.startMs + LATE_MS }.forEach { alert ->
            // The app itself shows a message about a game at this same moment while it is open (SportsHost).
            if (alert.source != AlertSource.GAME || !BackgroundWork.appResumed.value) notify(context, alert)
        }
        val shown = shown(context).filterValues { it > now - KEEP_SHOWN_MS } + due.associate { it.id to it.startMs }
        prefs(context).edit()
            .putString(KEY_SHOWN, JSONObject(shown).toString())
            .putString(KEY_PLAN, PhoneAlert.encode(plan(context).filter { it.notifyAt > now }))
            .apply()
        arm(context)
    }

    /** The alerts already notified, by id, with when they start. */
    private fun shown(context: Context): Map<String, Long> = runCatching {
        val o = JSONObject(prefs(context).getString(KEY_SHOWN, null) ?: return emptyMap())
        o.keys().asSequence().associateWith { o.getLong(it) }
    }.getOrDefault(emptyMap())

    private fun notify(context: Context, alert: PhoneAlert) {
        if (!allowed(context)) return
        val text = context.withAppLocale()
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, text.getString(R.string.phone_alerts_title), NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val time = DateFormat.getTimeFormat(context).format(Date(alert.startMs))
        val open = PendingIntent.getActivity(
            context, alert.id.hashCode(),
            Intent(Intent.ACTION_VIEW, Uri.parse(alert.link), context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            alert.id, 0,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_splash_logo)
                .setContentTitle(alert.title)
                .setContentText(
                    if (alert.channelName == null) text.getString(R.string.phone_alerts_starts, time)
                    else text.getString(R.string.phone_alerts_starts_on, time, alert.channelName)
                )
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }
}
