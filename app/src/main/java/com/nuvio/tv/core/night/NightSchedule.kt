package com.nuvio.tv.core.night

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.annotation.StringRes
import com.nuvio.tv.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Calendar
import java.util.TimeZone

/**
 * Night Mode (Settings → Appearance → Night Mode): between two times of day, or when switched on by hand, the picture
 * is dimmer and warmer ([NightPicture]) and loud scenes are quieter (NightModeAudioProcessor). One setting per
 * device; Settings Sync carries it to the others. Main thread only, except [lowersLoudScenes].
 */
internal object NightSchedule {
    enum class Level(@param:StringRes val label: Int) {
        OFF(R.string.audio_night_mode_off),
        LIGHT(R.string.audio_night_mode_light),
        MEDIUM(R.string.audio_night_mode_medium),
        STRONG(R.string.audio_night_mode_strong)
    }

    /** [from] and [until] are minutes after midnight; the same time twice is the whole day. */
    data class Settings(
        val scheduled: Boolean = false,
        val from: Int = 22 * 60,
        val until: Int = 7 * 60,
        val dim: Level = Level.MEDIUM,
        val warm: Level = Level.MEDIUM,
        val quieterLoudScenes: Boolean = true,
        val otherApps: Boolean = false
    )

    /** Switched by hand: this until [endsAt], whatever the times say. */
    data class ByHand(val on: Boolean, val endsAt: Long)

    const val PREFS = "launcher_night"
    /** These two stay on this device. */
    const val KEY_HAND_ON = "hand_on"
    const val KEY_HAND_ENDS = "hand_ends"

    private lateinit var app: Context
    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings
    private val _active = MutableStateFlow(false)
    /** Night Mode is on right now. */
    val active: StateFlow<Boolean> = _active
    private val _lowersLoudScenes = MutableStateFlow(false)
    /** Players make loud scenes quieter right now. Read on the players' threads too. */
    val lowersLoudScenes: StateFlow<Boolean> = _lowersLoudScenes

    private var byHand: ByHand? = null
    private var ticking = false

    private val clock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = update(gently = true)
    }

    /** Called once, when the app's process starts. */
    fun start(context: Context) {
        app = context.applicationContext
        NightPicture.start(app)
        reload()
    }

    /** Reads the settings again (Settings Sync wrote them from another device). */
    fun reload() {
        val prefs = prefs()
        val usual = Settings()
        fun level(key: String, usual: Level) = Level.entries.firstOrNull { it.name == prefs.getString(key, null) } ?: usual
        _settings.value = Settings(
            scheduled = prefs.getBoolean("scheduled", usual.scheduled),
            from = prefs.getInt("from", usual.from),
            until = prefs.getInt("until", usual.until),
            dim = level("dim", usual.dim),
            warm = level("warm", usual.warm),
            quieterLoudScenes = prefs.getBoolean("quieter", usual.quieterLoudScenes),
            otherApps = prefs.getBoolean("other_apps", usual.otherApps)
        )
        byHand = if (prefs.contains(KEY_HAND_ENDS)) ByHand(prefs.getBoolean(KEY_HAND_ON, false), prefs.getLong(KEY_HAND_ENDS, 0L)) else null
        update(gently = false)
    }

    fun set(settings: Settings) {
        val before = _settings.value
        _settings.value = settings
        prefs().edit()
            .putBoolean("scheduled", settings.scheduled)
            .putInt("from", settings.from)
            .putInt("until", settings.until)
            .putString("dim", settings.dim.name)
            .putString("warm", settings.warm.name)
            .putBoolean("quieter", settings.quieterLoudScenes)
            .putBoolean("other_apps", settings.otherApps)
            .apply()
        // New times count at once: what was switched by hand was about the old ones.
        if (before.scheduled != settings.scheduled || before.from != settings.from || before.until != settings.until) setByHand(null)
        update(gently = false)
    }

    /** On now until the end time, or off now until the next start. */
    fun toggle() {
        setByHand(byHandFor(!_active.value, _settings.value, System.currentTimeMillis(), TimeZone.getDefault()))
        update(gently = false)
    }

    /** Other apps are dimmed by the accessibility service, so it has to stay on for that. */
    fun needsService(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("other_apps", false)

    private fun setByHand(value: ByHand?) {
        if (byHand == value) return
        byHand = value
        prefs().edit().apply {
            if (value == null) remove(KEY_HAND_ON).remove(KEY_HAND_ENDS)
            else putBoolean(KEY_HAND_ON, value.on).putLong(KEY_HAND_ENDS, value.endsAt)
        }.apply()
    }

    private fun update(gently: Boolean) {
        val now = System.currentTimeMillis()
        if ((byHand?.endsAt ?: Long.MAX_VALUE) <= now) setByHand(null)
        val on = isOn(_settings.value, byHand, now, TimeZone.getDefault())
        _active.value = on
        _lowersLoudScenes.value = on && _settings.value.quieterLoudScenes
        NightPicture.show(on, _settings.value, gently)
        tick(_settings.value.scheduled || byHand != null)
    }

    /** Android's once-a-minute clock broadcast, only sent while the screen is on; nothing runs with Night Mode unused. */
    private fun tick(wanted: Boolean) {
        if (wanted == ticking) return
        ticking = wanted
        if (!wanted) return app.unregisterReceiver(clock)
        app.registerReceiver(clock, IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
        })
    }

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun isOn(settings: Settings, byHand: ByHand?, now: Long, zone: TimeZone): Boolean {
        if (byHand != null && now < byHand.endsAt) return byHand.on
        if (!settings.scheduled) return false
        val at = Calendar.getInstance(zone).apply { timeInMillis = now }.let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        return if (settings.from < settings.until) at in settings.from until settings.until
        else at >= settings.from || at < settings.until
    }

    /** What to remember when it's switched [on] by hand, or null when the times say the same anyway. */
    internal fun byHandFor(on: Boolean, settings: Settings, now: Long, zone: TimeZone): ByHand? =
        if (isOn(settings, null, now, zone) == on) null
        else ByHand(on, next(if (on) settings.until else settings.from, now, zone))

    /** The next time the clock shows [minuteOfDay]. */
    private fun next(minuteOfDay: Int, now: Long, zone: TimeZone): Long = Calendar.getInstance(zone).apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
        set(Calendar.MINUTE, minuteOfDay % 60)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
    }.timeInMillis
}
