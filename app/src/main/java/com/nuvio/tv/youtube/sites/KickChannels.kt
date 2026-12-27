package com.nuvio.tv.youtube.sites

import android.content.Context

/** The Kick channels you opened, the last one first. Kick gives its lists only to apps it has approved, so these are the tab. */
internal object KickChannels {
    private const val PREFS = "nutube_kick_channels"
    private const val KEY = "names"
    private const val MOST = 40

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(context: Context): List<String> = prefs(context).getString(KEY, null).orEmpty().lines().filter { it.isNotBlank() }

    fun opened(context: Context, name: String) = save(context, (listOf(name) + all(context).filterNot { it.equals(name, ignoreCase = true) }).take(MOST))

    fun remove(context: Context, name: String) = save(context, all(context).filterNot { it.equals(name, ignoreCase = true) })

    private fun save(context: Context, names: List<String>) = prefs(context).edit().putString(KEY, names.joinToString("\n")).apply()

    /** The channel in what was typed: its name, or its address on kick.com. Null when it can't be one. */
    fun nameIn(typed: String): String? =
        typed.trim().substringBefore('?').trimEnd('/').substringAfterLast('/').removePrefix("@").replace(" ", "")
            .takeIf { name -> name.length in 2..40 && name.all { it.isLetterOrDigit() || it == '_' || it == '-' } }

    fun player(name: String): String = "https://player.kick.com/$name?autoplay=true&muted=false"
}
