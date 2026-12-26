package com.nuvio.tv.core.profile

/** A profile's time limits. Minutes; the bedtime ones count from midnight. */
data class KidsLimits(val dailyMinutes: Int? = null, val bedFrom: Int? = null, val bedUntil: Int = DEFAULT_BED_UNTIL) {
    val any: Boolean get() = dailyMinutes != null || bedFrom != null

    companion object { const val DEFAULT_BED_UNTIL = 7 * 60 }
}

/** Why a profile can't be used now. */
enum class KidsTimeUp { LIMIT, BEDTIME }

/** The sums behind [KidsTime], kept apart from Android so they can be tested. Times are in milliseconds. */
internal object KidsTimeRules {
    const val MINUTE = 60_000L
    private const val DAY_MINUTES = 24 * 60

    /** A new day starts at 4 in the morning, so watching past midnight stays on the same day. */
    const val DAY_STARTS_AT_HOUR = 4

    fun inBedtime(limits: KidsLimits, minuteOfDay: Int): Boolean {
        val from = limits.bedFrom ?: return false
        return if (from <= limits.bedUntil) minuteOfDay in from until limits.bedUntil
        else minuteOfDay >= from || minuteOfDay < limits.bedUntil
    }

    fun timeUp(limits: KidsLimits, usedMs: Long, passLeftMs: Long, minuteOfDay: Int): KidsTimeUp? = when {
        passLeftMs > 0 -> null
        inBedtime(limits, minuteOfDay) -> KidsTimeUp.BEDTIME
        limits.dailyMinutes != null && usedMs >= limits.dailyMinutes * MINUTE -> KidsTimeUp.LIMIT
        else -> null
    }

    /** How long until [timeUp], when it goes on being used; null when nothing ends it. */
    fun left(limits: KidsLimits, usedMs: Long, passLeftMs: Long, minuteOfDay: Int): Long? {
        if (!limits.any) return null
        val daily = limits.dailyMinutes?.let { (it * MINUTE - usedMs).coerceAtLeast(0L) }
        val bed = limits.bedFrom?.let {
            if (inBedtime(limits, minuteOfDay)) 0L else Math.floorMod(it - minuteOfDay, DAY_MINUTES) * MINUTE
        }
        return maxOf(minOf(daily ?: Long.MAX_VALUE, bed ?: Long.MAX_VALUE), passLeftMs)
    }

    /** The notice to give with [leftMs] to go: 10 or 1 (minutes), or null when it is too early. */
    fun notice(leftMs: Long): Int? = when {
        leftMs <= MINUTE -> 1
        leftMs <= 10 * MINUTE -> 10
        else -> null
    }
}
