package com.nuvio.tv.mobile.alerts

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.nuvio.tv.livetv.data.BackgroundWork
import com.nuvio.tv.mobile.MobileMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

/**
 * Notifications on a phone or tablet for shows and games about to start. The plan is saved on the phone with one alarm for
 * the next of them, so they come with the app closed and the TV off. [PhoneAlertsHost] and [PhoneAlertRefreshJob] keep
 * the plan up to date, and [PhoneAlertsLink] the TV's.
 */
internal object PhoneAlerts {
    private const val PREFS = "phone_alerts_live"

    /** Where the switches were before; com.nuvio.tv.alerts keeps its own plan there now. */
    private const val OLD_FILE = "phone_alerts"
    private const val KEY_MOVED = "moved"
    private const val KEY_SHOWN = "shown"
    private const val KEY_ASKED = "asked"
    private const val KEY_TV = "tv"
    const val ACTION_FIRE = "com.nuvio.tv.mobile.alerts.FIRE"

    /** An alarm this late (the phone was off) says nothing any more. */
    private const val LATE_MS = 15 * 60_000L
    private const val KEEP_SHOWN_MS = 3 * 24 * 3_600_000L

    /** The switches in Settings. */
    enum class Kind(val key: String) { SHOWS("shows"), GAMES("games"), TWITCH("twitch") }

    private val AlertSource.kind: Kind get() = if (this == AlertSource.GAME) Kind.GAMES else Kind.SHOWS

    private fun prefs(context: Context): SharedPreferences {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_MOVED)) {
            val old = context.applicationContext.getSharedPreferences(OLD_FILE, Context.MODE_PRIVATE)
            val edit = prefs.edit().putBoolean(KEY_MOVED, true)
            (Kind.entries.map { it.key } + KEY_ASKED).filter { it in old }.forEach { edit.putBoolean(it, old.getBoolean(it, true)) }
            edit.apply()
        }
        return prefs
    }

    fun isOn(context: Context, kind: Kind): Boolean = prefs(context).getBoolean(kind.key, true)

    fun setOn(context: Context, kind: Kind, on: Boolean) {
        prefs(context).edit().putBoolean(kind.key, on).apply()
        if (kind == Kind.TWITCH) twitchSwitch.value = on
        arm(context)
    }

    private val twitchSwitch = MutableStateFlow<Boolean?>(null)

    /** The Twitch switch as it changes. */
    fun twitchOn(context: Context): Flow<Boolean> = twitchSwitch.map { it ?: isOn(context, Kind.TWITCH) }

    /** Android allows this app to notify. */
    fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** True once, the first time there is something to notify about: the moment to ask for Android's permission. */
    fun shouldAsk(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33 || allowed(context) || prefs(context).getBoolean(KEY_ASKED, false)) return false
        if (waiting(context).isEmpty() && !PhoneAlertRefreshJob.checksTwitch(context)) return false
        prefs(context).edit().putBoolean(KEY_ASKED, true).apply()
        return true
    }

    /** Whose list: this device's own, or that of the TV the phone is connected with (kept on both). */
    enum class Plan(val key: String) { HERE("plan"), TV("tv_plan") }

    @Synchronized
    fun plan(context: Context, plan: Plan): List<PhoneAlert> = PhoneAlert.decode(prefs(context).getString(plan.key, null))

    /** The sources worked out at least once, even when nothing came of them. */
    fun sources(context: Context, plan: Plan): Set<AlertSource> = AlertSource.entries.filter { prefs(context).getBoolean(plan.key + it.name, false) }.toSet()

    /** Puts [alerts] in place of what was planned from [source]; false when nothing changed. */
    @Synchronized
    fun replace(context: Context, source: AlertSource, alerts: List<PhoneAlert>, plan: Plan = Plan.HERE): Boolean {
        val old = plan(context, plan)
        val new = old.filter { it.source != source } + alerts
        val first = source !in sources(context, plan)
        if (new.toSet() == old.toSet() && !first) return false
        prefs(context).edit().putString(plan.key, PhoneAlert.encode(new)).putBoolean(plan.key + source.name, true).apply()
        if (MobileMode.isPhoneDevice(context)) arm(context)
        return true
    }

    /** The TV this phone is connected with now; another one's list is dropped. */
    @Synchronized
    fun useTv(context: Context, id: String?) {
        if (prefs(context).getString(KEY_TV, null) == id) return
        prefs(context).edit().putString(KEY_TV, id).remove(Plan.TV.key).apply()
        arm(context)
    }

    /** What is still to be notified, soonest first. The TV's own comes first when both know a show. */
    private fun waiting(context: Context): List<PhoneAlert> {
        val shown = shown(context)
        return (plan(context, Plan.TV) + plan(context, Plan.HERE))
            .filter { it.id !in shown && it.sameShow !in shown && isOn(context, it.source.kind) }
            .distinctBy { it.id }.distinctBy { it.sameShow }.sortedBy { it.notifyAt }
    }

    /** The same show or game on the phone's and the TV's playlist, where the channel goes by another key. */
    private val PhoneAlert.sameShow: String get() = "${title.trim().lowercase()}|$startMs"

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
        val own = plan(context, Plan.HERE).mapTo(HashSet()) { it.id }
        due.filter { now < it.startMs + LATE_MS }.forEach { alert ->
            // The app itself shows a message about this phone's games at this same moment while it is open (SportsHost).
            val said = alert.source == AlertSource.GAME && alert.id in own && BackgroundWork.appResumed.value
            if (!said) PhoneAlertNotifier.show(context, alert)
        }
        val shown = shown(context).filterValues { it > now - KEEP_SHOWN_MS } + due.flatMap { listOf(it.id, it.sameShow) }.associateWith { now }
        prefs(context).edit().apply {
            putString(KEY_SHOWN, JSONObject(shown).toString())
            Plan.entries.forEach { putString(it.key, PhoneAlert.encode(plan(context, it).filter { a -> a.notifyAt > now })) }
        }.apply()
        arm(context)
    }

    /** The alerts already notified, by id, with when that was. */
    private fun shown(context: Context): Map<String, Long> = runCatching {
        val o = JSONObject(prefs(context).getString(KEY_SHOWN, null) ?: return emptyMap())
        o.keys().asSequence().associateWith { o.getLong(it) }
    }.getOrDefault(emptyMap())
}
