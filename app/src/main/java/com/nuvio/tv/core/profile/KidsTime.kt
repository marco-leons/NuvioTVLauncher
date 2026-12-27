package com.nuvio.tv.core.profile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.SystemClock
import android.widget.Toast
import com.nuvio.tv.MainActivity
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppPin
import com.nuvio.tv.core.launcher.LauncherInFront
import com.nuvio.tv.core.media.NowPlaying
import com.nuvio.tv.core.media.SleepTimer
import com.nuvio.tv.core.util.formatRuntimeMinutes
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.mobile.MobileMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * Time limits per profile: so much a day, and a bedtime. What counts is a video playing in Nuvio or, on a TV, another
 * app or a website in front; browsing Home and music don't. They only hold while there is a PIN ([AppPin]), which gives more time.
 * Main thread only, except [timeUpNow].
 */
object KidsTime {
    private const val PREFS = "launcher_kids_time"
    /** On this device only: what was used today, and the extra time given. */
    val LOCAL_KEYS = setOf("used", "day", "pass")
    private const val TICK_MS = 5_000L
    /** Longer than this between two looks: the app was held still, and what happened meanwhile isn't known. */
    private const val MAX_STEP_MS = 60_000L
    /** Before this day (2024) the TV has no right time yet, as just after it starts. */
    private const val FIRST_REAL_DAY = 19_723L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _timeUp = MutableStateFlow<KidsTimeUp?>(null)
    /** Why the profile in use is closed now, or null when it isn't. */
    val timeUp: StateFlow<KidsTimeUp?> = _timeUp.asStateFlow()

    /** A website is open on the Web page: like another app in front, all of that time counts. */
    @Volatile var siteOpen = false

    private var started = false
    private var dreaming = false
    private var lastTick = 0L
    private var noticed: Pair<Int, Int>? = null

    private fun prefs(context: Context): SharedPreferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun limits(context: Context, profileId: Int): KidsLimits = prefs(context).run {
        KidsLimits(
            dailyMinutes = getInt("$profileId.limit", 0).takeIf { it > 0 },
            bedFrom = getInt("$profileId.bed_from", -1).takeIf { it >= 0 },
            bedUntil = getInt("$profileId.bed_until", KidsLimits.DEFAULT_BED_UNTIL)
        )
    }

    fun setLimits(context: Context, profileId: Int, limits: KidsLimits) {
        prefs(context).edit()
            .putInt("$profileId.limit", limits.dailyMinutes ?: 0)
            .putInt("$profileId.bed_from", limits.bedFrom ?: -1)
            .putInt("$profileId.bed_until", limits.bedUntil)
            .apply()
        refresh(context)
    }

    /** The profile was removed: the next one with its number starts without limits. */
    fun forget(context: Context, profileId: Int) {
        val prefs = prefs(context)
        val edit = prefs.edit()
        prefs.all.keys.filter { it.startsWith("$profileId.") }.forEach { edit.remove(it) }
        edit.apply()
    }

    fun usedTodayMinutes(context: Context, profileId: Int): Int = (usedMs(context, profileId) / KidsTimeRules.MINUTE).toInt()

    /** Whether going from the profile in use to [profileId] needs the PIN: out of the limits, to a profile without any. */
    suspend fun switchNeedsPin(context: Context, profileId: Int): Boolean =
        profileId != ActiveProfile.id && limits(context, ActiveProfile.id).any && !limits(context, profileId).any && AppPin.awaitSet(context)

    /** Opens the profile in use for [minutes] more; null is the rest of the day. */
    fun giveMore(context: Context, minutes: Int?) {
        val now = LocalDateTime.now()
        val restOfDay = java.time.Duration.between(now, now.minusHours(DAY_START).toLocalDate().plusDays(1).atTime(DAY_START.toInt(), 0)).toMillis()
        prefs(context).edit().putLong("${ActiveProfile.id}.pass", System.currentTimeMillis() + (minutes?.let { it * KidsTimeRules.MINUTE } ?: restOfDay)).apply()
        noticed = null
        refresh(context)
    }

    /** Quick, for the main thread: whether the profile in use is closed, read now. */
    fun timeUpNow(context: Context): KidsTimeUp? {
        val id = ActiveProfile.id
        val limits = limits(context, id)
        if (!limits.any || AppPin.isSet(context) != true) return null
        return KidsTimeRules.timeUp(limits, usedMs(context, id), passLeft(context, id), minuteOfDay())
            // A bedtime means nothing until the TV knows the time.
            ?.takeIf { it != KidsTimeUp.BEDTIME || today() >= FIRST_REAL_DAY }
    }

    /** Whether the profile in use has limits that hold, so other apps are watched for them. */
    fun watches(context: Context): Boolean = limits(context, ActiveProfile.id).any && AppPin.isSet(context) == true

    /** Looks again now: another profile, other limits, or extra time. */
    fun refresh(context: Context) { _timeUp.value = timeUpNow(context) }

    /** Nuvio to the front, where Time's Up shows. Android can refuse it while another app is there. */
    fun show(context: Context): Boolean {
        refresh(context)
        return runCatching {
            context.applicationContext.startActivity(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }.isSuccess
    }

    /** Called when the launcher starts. */
    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { dreaming = intent.action == Intent.ACTION_DREAMING_STARTED }
        }, IntentFilter(Intent.ACTION_DREAMING_STARTED).apply { addAction(Intent.ACTION_DREAMING_STOPPED) })
        lastTick = SystemClock.elapsedRealtime()
        scope.launch {
            while (true) {
                tick(app)
                delay(TICK_MS)
            }
        }
    }

    private fun tick(app: Context) {
        val now = SystemClock.elapsedRealtime()
        val step = (now - lastTick).coerceIn(0L, MAX_STEP_MS)
        lastTick = now
        val watching = watches(app) && LauncherInFront.screenIsOn.value && !dreaming
        val otherApp = !LauncherInFront.nuvioIsOn.value && !MobileMode.isPhoneDevice(app)
        if (watching && _timeUp.value == null && (otherApp || siteOpen || videoPlaying(app))) addUsed(app, ActiveProfile.id, step)
        val before = _timeUp.value
        refresh(app)
        if (!watching) return
        if (_timeUp.value == null) return notice(app)
        // Also what was started again behind Time's Up, with the remote's play button or by voice.
        if (before == null || soundPlaying(app)) SleepTimer.pauseEverything(app)
        if (before == null && otherApp) show(app)
    }

    private fun notice(app: Context) {
        val id = ActiveProfile.id
        val left = KidsTimeRules.left(limits(app, id), usedMs(app, id), passLeft(app, id), minuteOfDay()) ?: return
        val step = KidsTimeRules.notice(left)
        if (step == null) { noticed = null; return }
        val last = noticed
        if (last != null && last.first == id && last.second <= step) return
        noticed = id to step
        val minutes = ((left + KidsTimeRules.MINUTE - 1) / KidsTimeRules.MINUTE).toInt().coerceAtLeast(1)
        val shown = app.withAppLocale()
        Toast.makeText(app, shown.getString(R.string.kids_time_left, formatRuntimeMinutes(minutes).orEmpty()), Toast.LENGTH_LONG).show()
    }

    private fun soundPlaying(context: Context) = context.getSystemService(AudioManager::class.java)?.isMusicActive == true

    /** Sound that isn't Nuvio's own Music, radio or a video carried on as audio. */
    internal fun videoPlaying(context: Context) = soundPlaying(context) && NowPlaying.inApp.value?.isPlaying != true

    private fun usedMs(context: Context, id: Int): Long {
        val prefs = prefs(context)
        val today = today()
        return if (today >= FIRST_REAL_DAY && prefs.getLong("$id.day", 0L) != today) 0L else prefs.getLong("$id.used", 0L)
    }

    private fun addUsed(context: Context, id: Int, step: Long) {
        val used = usedMs(context, id) + step
        val today = today()
        prefs(context).edit().putLong("$id.used", used).apply { if (today >= FIRST_REAL_DAY) putLong("$id.day", today) }.apply()
    }

    private fun passLeft(context: Context, id: Int): Long =
        (prefs(context).getLong("$id.pass", 0L) - System.currentTimeMillis()).takeIf { it in 1..24 * 60 * KidsTimeRules.MINUTE } ?: 0L

    private const val DAY_START = KidsTimeRules.DAY_STARTS_AT_HOUR.toLong()

    private fun today(): Long = LocalDateTime.now().minusHours(DAY_START).toLocalDate().toEpochDay()

    private fun minuteOfDay(): Int = LocalDateTime.now().run { hour * 60 + minute }
}
