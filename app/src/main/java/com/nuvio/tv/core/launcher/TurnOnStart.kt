package com.nuvio.tv.core.launcher

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import com.nuvio.tv.core.apps.InstalledAppsRepository
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.screens.home.loadPassthroughInputs
import com.nuvio.tv.ui.screens.home.openInput
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface TurnOnStartEntryPoint {
    fun installedApps(): InstalledAppsRepository
}

/** What to open when the TV turns on: an app ([id] is its package) or an HDMI input ([id] is the TV's own id for it). */
internal data class TurnOnTarget(val isInput: Boolean, val id: String, val label: String)

/**
 * "When the TV Turns On" (Settings -> Launcher, off by default, one choice for the whole TV): opens an app or an HDMI
 * input after a restart, once Nuvio is up, and after standby. For a moment afterwards ([holding]) it also stays in front
 * of whatever the TV or the launcher itself brings up as it starts, until the user presses Home or Back.
 */
internal object TurnOnStart {
    private const val TAG = "TurnOnStart"
    private const val PREFS = "launcher_turn_on"
    private const val KEY_KIND = "kind"
    private const val KEY_ID = "id"
    private const val KEY_LABEL = "label"
    private const val KEY_STANDBY = "after_standby"
    private const val KEY_BOOT = "boot_handled"
    private const val KIND_APP = "app"
    private const val KIND_INPUT = "input"

    /** Nuvio first opened later than this after a restart: the user opened it, the TV didn't. */
    private const val BOOT_WINDOW_MS = 5 * 60_000L
    private const val BOOT_HOLD_MS = 15_000L
    private const val WAKE_HOLD_MS = 4_000L
    /** Putting it back in front more often than this would be a fight with the TV. */
    private const val MAX_REOPENS = 2
    /** HDMI inputs can be listed a few seconds after a restart. */
    private const val INPUT_RETRY_MS = 1_000L
    private const val INPUT_TRIES = 10

    private val handler = Handler(Looper.getMainLooper())
    private var holdUntil = 0L
    private var holdFromWake = false
    private var reopens = 0

    /** Opens a target; replaced in tests. */
    internal var opener: (Context, TurnOnTarget) -> Boolean = ::openNow

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun target(context: Context): TurnOnTarget? {
        val prefs = prefs(context)
        val id = prefs.getString(KEY_ID, null)?.takeIf { it.isNotBlank() } ?: return null
        return TurnOnTarget(prefs.getString(KEY_KIND, null) == KIND_INPUT, id, prefs.getString(KEY_LABEL, null) ?: id)
    }

    fun setTarget(context: Context, target: TurnOnTarget?) {
        val edit = prefs(context).edit()
        if (target == null) {
            edit.remove(KEY_KIND).remove(KEY_ID).remove(KEY_LABEL)
        } else {
            edit.putString(KEY_KIND, if (target.isInput) KIND_INPUT else KIND_APP)
                .putString(KEY_ID, target.id).putString(KEY_LABEL, target.label)
                // Chosen now: it counts from the next restart.
                .putInt(KEY_BOOT, bootCount(context))
        }
        edit.apply()
    }

    fun afterStandby(context: Context): Boolean = prefs(context).getBoolean(KEY_STANDBY, true)

    fun setAfterStandby(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_STANDBY, on).apply()

    /** Something opens as the TV wakes. Over another app Android only allows that while the Home button override runs. */
    fun opensOnWake(context: Context): Boolean =
        target(context) != null && afterStandby(context) && !MobileMode.isPhoneDevice(context)

    /** Nuvio came to the front: after a restart that is the moment to open the target. */
    fun nuvioResumed(context: Context) {
        val target = targetHere(context) ?: return
        if (bootDue(context)) {
            prefs(context).edit().putInt(KEY_BOOT, bootCount(context)).apply()
            begin(context, target, BOOT_HOLD_MS, wake = false)
        } else if (holdFromWake && holding()) {
            // The Home some TVs send as they wake; after a restart Nuvio coming up again is the user's Home press.
            reopen(context, target)
        }
    }

    /** The TV came out of standby. */
    fun woke(context: Context) {
        if (!opensOnWake(context)) return
        val target = target(context) ?: return
        prefs(context).edit().putInt(KEY_BOOT, bootCount(context)).apply()
        begin(context, target, WAKE_HOLD_MS, wake = true)
    }

    /**
     * The launcher is about to bring itself up on its own (the TV's launcher came to the front). True when the target
     * was put back in front instead.
     */
    fun takesOver(context: Context): Boolean {
        val target = targetHere(context) ?: return false
        if (!holding()) return false
        // Enough tries: leave the screen as it is rather than put Nuvio over the target.
        return reopens >= MAX_REOPENS || reopen(context, target)
    }

    /** Already opened for this restart: the launcher's own start after it has nothing left to do. */
    fun openedThisBoot(context: Context): Boolean =
        targetHere(context) != null && SystemClock.elapsedRealtime() < BOOT_WINDOW_MS &&
            prefs(context).getInt(KEY_BOOT, -1) == bootCount(context)

    /** Home or Back pressed: from here on the user decides what is in front. */
    fun userTookOver() {
        holdUntil = 0L
        handler.removeCallbacksAndMessages(null)
    }

    private fun targetHere(context: Context): TurnOnTarget? =
        target(context)?.takeUnless { MobileMode.isPhoneDevice(context) }

    private fun bootDue(context: Context): Boolean =
        SystemClock.elapsedRealtime() < BOOT_WINDOW_MS &&
            prefs(context).getInt(KEY_BOOT, -1) != bootCount(context) &&
            context.getSystemService(PowerManager::class.java)?.isInteractive != false

    private fun bootCount(context: Context): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private fun holding(): Boolean = SystemClock.elapsedRealtime() < holdUntil

    private fun begin(context: Context, target: TurnOnTarget, holdMs: Long, wake: Boolean) {
        userTookOver()
        holdUntil = SystemClock.elapsedRealtime() + holdMs
        holdFromWake = wake
        reopens = 0
        Log.i(TAG, "TV turned on (${if (wake) "standby" else "restart"}): opening ${target.id}")
        open(context.applicationContext, target, INPUT_TRIES)
    }

    private fun reopen(context: Context, target: TurnOnTarget): Boolean {
        if (reopens >= MAX_REOPENS) return false
        reopens++
        return opener(context, target)
    }

    private fun open(context: Context, target: TurnOnTarget, triesLeft: Int) {
        if (opener(context, target) || !target.isInput || triesLeft <= 1) return
        handler.postDelayed({ open(context, target, triesLeft - 1) }, INPUT_RETRY_MS)
    }

    private fun openNow(context: Context, target: TurnOnTarget): Boolean =
        if (target.isInput) {
            loadPassthroughInputs(context).any { it.id == target.id } && openInput(context, target.id)
        } else {
            // Through the apps list, so whatever guards an app when it is opened from Nuvio guards it here too.
            EntryPointAccessors.fromApplication(context.applicationContext, TurnOnStartEntryPoint::class.java)
                .installedApps().launch(target.id)
        }
}
