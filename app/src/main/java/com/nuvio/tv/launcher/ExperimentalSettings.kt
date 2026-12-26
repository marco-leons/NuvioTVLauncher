package com.nuvio.tv.launcher

import android.content.Context
import androidx.annotation.StringRes
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A switch in Experimental › Settings, off until it is turned on. [key] is saved, so it must never change. */
class ExperimentalSwitch(val key: String, @param:StringRes val title: Int, @param:StringRes val about: Int) {
    fun on(context: Context): StateFlow<Boolean> = ExperimentalSettings.on(context, key)
    fun set(context: Context, on: Boolean) = ExperimentalSettings.set(context, key, on)
}

/** Where every [ExperimentalSwitch] is kept. Setup Sync carries this store, so keys and passwords don't belong in it. */
object ExperimentalSettings {
    const val PREFS = "launcher_experimental"
    private val switches = ConcurrentHashMap<String, MutableStateFlow<Boolean>>()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun flow(context: Context, key: String) = switches.getOrPut(key) { MutableStateFlow(prefs(context).getBoolean(key, false)) }

    internal fun on(context: Context, key: String): StateFlow<Boolean> = flow(context, key).asStateFlow()

    internal fun set(context: Context, key: String, on: Boolean) {
        prefs(context).edit().putBoolean(key, on).apply()
        flow(context, key).value = on
    }

    /** Settings Sync wrote this from another TV: read it again. */
    fun reload(context: Context) = switches.forEach { (key, flow) -> flow.value = prefs(context).getBoolean(key, false) }
}
