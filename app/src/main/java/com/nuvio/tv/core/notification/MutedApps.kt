package com.nuvio.tv.core.notification

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The apps whose notifications Nuvio leaves out: of its bell, of its panels and of the pop-ups over other apps. */
object MutedApps {
    private const val PREFS = "launcher_muted_apps"
    private const val KEY = "packages"
    private val _packages = MutableStateFlow<Set<String>?>(null)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(context: Context): Set<String> =
        _packages.value ?: prefs(context).getStringSet(KEY, null).orEmpty().toSet().also { _packages.value = it }

    fun flow(context: Context): StateFlow<Set<String>?> { get(context); return _packages.asStateFlow() }

    fun setMuted(context: Context, packageName: String, muted: Boolean) {
        val now = get(context).let { if (muted) it + packageName else it - packageName }
        prefs(context).edit().putStringSet(KEY, now).apply()
        _packages.value = now
        LauncherNotificationListenerService.instance?.refreshActiveNotifications()
    }

    /** Settings Sync wrote this from another TV: read it again. */
    fun reload(context: Context) {
        _packages.value = null
        get(context)
        LauncherNotificationListenerService.instance?.refreshActiveNotifications()
    }
}
