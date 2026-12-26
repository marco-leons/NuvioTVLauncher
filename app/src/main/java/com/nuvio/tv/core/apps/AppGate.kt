package com.nuvio.tv.core.apps

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.nuvio.tv.core.profile.KidsTime
import com.nuvio.tv.ui.screens.apps.AppPinActivity

/** Which app the PIN was given for, and for how long that counts. Kept apart from Android so it can be tested. */
internal class AppPass {
    private var granted: String? = null
    private var until = 0L
    private var inFront = false

    /** The PIN was right for [packageName]: it may open now, and again for a moment (Home can come up over it first). */
    fun grant(packageName: String, now: Long) {
        granted = packageName
        until = now + GRACE_MS
        inFront = false
    }

    /** [packageName] came to the front (null: Nuvio did). The app it was given for keeps it until another one does. */
    fun front(packageName: String?) { inFront = packageName != null && packageName == granted }

    fun allows(packageName: String, now: Long): Boolean = packageName == granted && (inFront || now < until)

    /** The app that has the pass while it is in front. */
    val holder: String? get() = granted.takeIf { inFront }

    companion object { const val GRACE_MS = 30_000L }
}

/** Whether an app may open now, asked wherever Nuvio opens one and by its accessibility service for the rest. */
object AppGate {
    enum class Verdict { OPEN, NEEDS_PIN, TIME_UP }

    private val pass = AppPass()

    /** Quick, for the main thread: the service asks on every window change. */
    fun check(context: Context, packageName: String): Verdict = when {
        KidsTime.timeUpNow(context) != null -> Verdict.TIME_UP
        !AppLocks.isLocked(context, packageName) -> Verdict.OPEN
        synchronized(pass) { pass.allows(packageName, SystemClock.elapsedRealtime()) } -> Verdict.OPEN
        // Not known yet counts as set: the PIN screen waits for it, and opens the app if there turns out to be none.
        AppPin.isSet(context) != false -> Verdict.NEEDS_PIN
        else -> Verdict.OPEN
    }

    /**
     * True when [packageName] may not simply open: what has to come first is on screen, and [open] runs once that is
     * done. Asked again for the same app, the same screen comes back to the front.
     */
    fun holds(context: Context, packageName: String, open: () -> Unit): Boolean = when (check(context, packageName)) {
        Verdict.OPEN -> false
        Verdict.NEEDS_PIN -> { AppPinActivity.ask(context, packageName, open); true }
        Verdict.TIME_UP -> { KidsTime.show(context); true }
    }

    /** Whether any app can be held back at all, so the service leaves the rest alone. */
    fun watches(context: Context): Boolean = AppLocks.get(context).isNotEmpty() || KidsTime.watches(context)

    /** An app opened outside Nuvio came to the front (the accessibility service). True when it was covered. */
    fun cover(context: Context, packageName: String): Boolean {
        val verdict = check(context, packageName)
        synchronized(pass) {
            // A sign-in or permission window over the app is not leaving it: only an app that can be opened counts.
            if (pass.holder == null || packageName == pass.holder || context.canBeOpened(packageName)) pass.front(packageName)
        }
        return when (verdict) {
            Verdict.OPEN -> false
            Verdict.NEEDS_PIN -> AppPinActivity.ask(context, packageName, open = null)
            Verdict.TIME_UP -> KidsTime.show(context)
        }
    }

    /** Nuvio itself came to the front. */
    fun nuvioInFront() = synchronized(pass) { pass.front(null) }

    /** The PIN was given for [packageName] (or for the folder it is opened from). */
    fun grant(packageName: String) = synchronized(pass) { pass.grant(packageName, SystemClock.elapsedRealtime()) }

    private fun Context.canBeOpened(packageName: String): Boolean = openIntent(packageName) != null
}

/** What opens [packageName]: its TV entry, else its phone one. */
internal fun Context.openIntent(packageName: String): Intent? =
    packageManager.getLeanbackLaunchIntentForPackage(packageName) ?: packageManager.getLaunchIntentForPackage(packageName)
