package com.nuvio.tv.core.apps

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.launcher.ExperimentalSwitch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.pow

/** The Apps row puts the apps used most first, instead of the order the user made. */
val APPS_SORT_THEMSELVES = ExperimentalSwitch("apps_row_sorts_itself", R.string.apps_sort_themselves, R.string.apps_sort_themselves_sub)

/**
 * How much each app is used, for each profile on its own. Every time one is opened counts, and counts twice as much as a
 * time two weeks earlier: a new favourite moves up within days, and one that isn't used any more goes back. Stays on this TV.
 */
object AppUse {
    private const val PREFS = "launcher_app_use"
    private const val DAY_MS = 86_400_000L
    private const val DOUBLES_IN_DAYS = 14.0
    /** Jan 1 2026: what a time counts for is told from here, so what was counted before never has to be changed. */
    private const val START_MS = 1_767_225_600_000L

    /** An app opens window after window; those are all one time. */
    private const val SAME_TIME_MS = 10 * 60_000L
    private var last: Pair<String, Long>? = null

    private val _changes = MutableStateFlow(0)
    /** Goes up each time an app was opened. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    /** [packageName] was opened. */
    @Synchronized
    fun note(context: Context, packageName: String, now: Long = System.currentTimeMillis()) {
        last?.let { (name, at) -> if (name == packageName && now - at in 0 until SAME_TIME_MS) return }
        last = packageName to now
        val prefs = prefs(context)
        val sum = (prefs.getString(packageName, null)?.toDoubleOrNull() ?: 0.0) + worth(now)
        if (!sum.isFinite()) return
        prefs.edit().putString(packageName, sum.toString()).apply()
        _changes.value++
    }

    /** A deleted profile's apps: its id is given to the next new profile. */
    fun forget(context: Context, profileId: Int) = prefs(context, profileId).edit().clear().apply()

    internal fun worth(at: Long): Double = 2.0.pow((at - START_MS).toDouble() / DAY_MS / DOUBLES_IN_DAYS)

    /** [tiles] with the most used first; a folder counts as much as its apps together. The rest keep their order. */
    fun sort(context: Context, tiles: List<InstalledApp>): List<InstalledApp> {
        val counted = prefs(context).all.mapValues { (_, sum) -> (sum as? String)?.toDoubleOrNull() ?: 0.0 }
        return sort(tiles, counted)
    }

    internal fun sort(tiles: List<InstalledApp>, counted: Map<String, Double>): List<InstalledApp> =
        tiles.sortedByDescending { tile -> (tile.folder?.apps ?: listOf(tile.packageName)).sumOf { counted[it] ?: 0.0 } }

    private fun prefs(context: Context, profileId: Int = ActiveProfile.id) =
        context.applicationContext.getSharedPreferences(ActiveProfile.prefsName(PREFS, profileId), Context.MODE_PRIVATE)
}
