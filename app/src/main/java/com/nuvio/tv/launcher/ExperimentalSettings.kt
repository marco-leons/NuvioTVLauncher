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

/** A setting in Experimental › Settings with a few [options] to pick from; the first until another is picked. [key] and the options' names are saved. */
class ExperimentalChoice<T>(val key: String, @param:StringRes val title: Int, @param:StringRes val about: Int, val options: List<T>) {
    /** What is saved, for [of]. */
    fun saved(context: Context): StateFlow<String?> = ExperimentalSettings.choice(context, key)
    fun of(saved: String?): T = options.firstOrNull { it.toString() == saved } ?: options.first()
    fun get(context: Context): T = of(saved(context).value)
    fun set(context: Context, option: T) = ExperimentalSettings.choose(context, key, option.toString())
}

/** Where every [ExperimentalSwitch] and [ExperimentalChoice] is kept. Setup Sync carries this store, so keys and passwords don't belong in it. */
object ExperimentalSettings {
    const val PREFS = "launcher_experimental"
    private val switches = ConcurrentHashMap<String, MutableStateFlow<Boolean>>()
    private val choices = ConcurrentHashMap<String, MutableStateFlow<String?>>()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun flow(context: Context, key: String) = switches.getOrPut(key) { MutableStateFlow(prefs(context).getBoolean(key, false)) }

    internal fun on(context: Context, key: String): StateFlow<Boolean> = flow(context, key).asStateFlow()

    internal fun set(context: Context, key: String, on: Boolean) {
        prefs(context).edit().putBoolean(key, on).apply()
        flow(context, key).value = on
    }

    private fun choiceFlow(context: Context, key: String) = choices.getOrPut(key) { MutableStateFlow(prefs(context).getString(key, null)) }

    internal fun choice(context: Context, key: String): StateFlow<String?> = choiceFlow(context, key).asStateFlow()

    internal fun choose(context: Context, key: String, option: String) {
        prefs(context).edit().putString(key, option).apply()
        choiceFlow(context, key).value = option
    }

    /** Settings Sync wrote this from another TV: read it again. */
    fun reload(context: Context) {
        switches.forEach { (key, flow) -> flow.value = prefs(context).getBoolean(key, false) }
        choices.forEach { (key, flow) -> flow.value = prefs(context).getString(key, null) }
    }
}
