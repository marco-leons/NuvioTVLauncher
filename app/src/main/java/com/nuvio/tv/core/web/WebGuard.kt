package com.nuvio.tv.core.web

import android.content.Context
import android.os.SystemClock
import com.nuvio.tv.core.apps.AppGate
import com.nuvio.tv.core.apps.AppLocks

/**
 * Keeps the Web page from being a way round the limits: a locked app's website asks for that app's PIN, and a profile
 * with an age limit needs the PIN for the page itself. Main thread only.
 */
object WebGuard {
    /** Apps the PIN was given for since the Web page was opened. */
    private val passed = mutableSetOf<String>()
    private var openFor: Int? = null
    private var inside = 0
    private var leftAt = 0L

    /** True when [address] may not simply open: the PIN is asked, and [open] runs once it was right. */
    fun holds(context: Context, address: String, open: () -> Unit): Boolean {
        val app = lockedAppOf(hostOf(address), AppLocks.all(context) - passed) ?: return false
        return AppGate.holds(context, app) { passed += app; open() }
    }

    /** Whether the PIN was given for the Web page on [profile], which has an age limit. */
    fun isOpenFor(profile: Int): Boolean = openFor == profile && !gone()

    fun openFor(profile: Int) { openFor = profile }

    /** The Web page or a website is on screen. */
    fun entered() {
        if (inside++ == 0 && gone(ignoreInside = true)) reset()
    }

    fun left() {
        inside = (inside - 1).coerceAtLeast(0)
        leftAt = SystemClock.elapsedRealtime()
    }

    /** From the page to a website and back there is a moment without either. */
    private fun gone(ignoreInside: Boolean = false) = (ignoreInside || inside == 0) && SystemClock.elapsedRealtime() - leftAt > GRACE_MS

    private fun reset() {
        openFor = null
        passed.clear()
    }

    private const val GRACE_MS = 5_000L
}

/** Sites whose name isn't in their app's package name. */
private val OTHER_NAMES = mapOf("youtu" to "youtube", "primevideo" to "amazonvideo", "x" to "twitter")

/** Apps that are named after their maker, or nothing like their site. */
private val KNOWN_APPS = mapOf(
    "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
    "bsky" to listOf("xyz.blueskyweb.app"),
    "jit" to listOf("org.jitsi.meet"),
    "max" to listOf("com.wbd.stream", "com.hbo.hbonow"),
    "hbomax" to listOf("com.wbd.stream", "com.hbo.hbonow")
)

/** Makers with many apps: their own site isn't one of them. */
private val MAKERS = setOf("google", "android", "amazon", "apple", "microsoft", "samsung")
private val BEFORE_COUNTRY = setOf("co", "com", "org", "net")

/** The app out of [locked] that the website [host] belongs to: "m.youtube.com" is "com.google.android.youtube.tv". */
internal fun lockedAppOf(host: String, locked: Set<String>): String? {
    if (locked.isEmpty()) return null
    val name = host.split('.').dropLast(1).run { if (size > 1 && last() in BEFORE_COUNTRY) dropLast(1) else this }.lastOrNull() ?: return null
    if (name in MAKERS) return null
    val names = setOfNotNull(name, OTHER_NAMES[name])
    return locked.firstOrNull { app -> app in KNOWN_APPS[name].orEmpty() || app.split('.').drop(1).any { it in names } }
}
