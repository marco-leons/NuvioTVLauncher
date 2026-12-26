package com.nuvio.tv.core.launcher

import android.content.Context
import android.net.TrafficStats
import android.os.SystemClock
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ExperimentalSwitch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** The gear panel has a tile with how much the TV has downloaded and sent today. */
val DATA_USED_TODAY = ExperimentalSwitch("data_used_today", R.string.data_used_today, R.string.data_used_today_sub)

/**
 * How much the whole TV has used today, over Wi-Fi and cable. Android only tells an app the total since the TV was turned
 * on, so that is looked at every few minutes, and what came on top is added to the day. Nothing runs while the switch is off.
 */
object DataUsed {
    private const val PREFS = "launcher_data_used"
    private const val LOOK_EVERY_MS = 3 * 60_000L

    /** [day] (as an epoch day) and its [bytes]; [total] is what Android had counted at [at], [bootAt] when the TV was turned on. */
    internal data class Count(val day: Long, val bytes: Long, val total: Long, val at: Long, val bootAt: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _today = MutableStateFlow<Long?>(null)
    /** Null until it is known, and on a TV that doesn't count. */
    val today: StateFlow<Long?> = _today.asStateFlow()

    fun start(context: Context) {
        val app = context.applicationContext
        scope.launch {
            DATA_USED_TODAY.on(app).collectLatest { on ->
                if (!on) {
                    // Turned on again later, it begins anew rather than adding what was used in between.
                    prefs(app).edit().clear().apply()
                    _today.value = null
                    return@collectLatest
                }
                while (true) {
                    look(app)
                    delay(LOOK_EVERY_MS)
                }
            }
        }
    }

    /** Counts what was used since the last look; the tile asks for it when the panel opens. */
    @Synchronized
    fun look(context: Context) {
        if (!DATA_USED_TODAY.on(context).value) return
        val received = TrafficStats.getTotalRxBytes()
        val sent = TrafficStats.getTotalTxBytes()
        if (received < 0 || sent < 0) return
        val now = System.currentTimeMillis()
        val count = next(load(context), received + sent, now, bootAt = now - SystemClock.elapsedRealtime(), zone = ZoneId.systemDefault())
        prefs(context).edit().putLong("day", count.day).putLong("bytes", count.bytes).putLong("total", count.total).putLong("at", count.at).putLong("boot", count.bootAt).apply()
        _today.value = count.bytes
    }

    internal fun next(last: Count?, total: Long, now: Long, bootAt: Long, zone: ZoneId): Count {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = date.toEpochDay()
        val midnight = date.atStartOfDay(zone).toInstant().toEpochMilli()
        // Since when [total] minus what was counted already was used. The first time, all of it if the TV was turned on today.
        val restarted = last == null || total < last.total || kotlin.math.abs(bootAt - last.bootAt) > BOOT_SLACK_MS
        val from = if (restarted) bootAt else last!!.at
        val fresh = when {
            last == null && bootAt < midnight -> 0L
            restarted -> total
            else -> total - last!!.total
        }
        val sameDay = last?.day == day
        // Across midnight without a look in between (Nuvio wasn't running): only today's share of that time.
        val share = if (sameDay || from >= midnight || now <= from) 1.0 else (now - midnight).toDouble() / (now - from)
        return Count(day, (if (sameDay) last!!.bytes else 0L) + (fresh * share).toLong(), total, now, bootAt)
    }

    /** The clock being set moves the time the TV was turned on by a little; a restart by more. */
    private const val BOOT_SLACK_MS = 60_000L

    private fun load(context: Context): Count? = prefs(context).run {
        if (!contains("day")) null else Count(getLong("day", 0), getLong("bytes", 0), getLong("total", 0), getLong("at", 0), getLong("boot", 0))
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
