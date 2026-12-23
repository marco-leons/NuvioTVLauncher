package com.nuvio.tv.ui.screens.home

import android.content.Context
import com.nuvio.tv.core.apps.AppOrder
import com.nuvio.tv.core.profile.ActiveProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The gear panel's own pins ([GearPin.id]), in the order they were picked, for each profile on its own. They start as
 * a copy of the side menu's pinned apps ([startFrom]) and have nothing to do with them after that. Settings Sync
 * carries them to other TVs.
 */
internal object GearPanelPins {
    private const val PREFS = "launcher_gear_pins"
    private const val KEY = "packages"
    /** The copy was made on this TV. */
    private const val KEY_STARTED = "started"

    private val _pins = MutableStateFlow<List<String>>(emptyList())
    private var loadedFor = -1

    @Synchronized
    fun pins(context: Context): StateFlow<List<String>> {
        val profile = ActiveProfile.id
        if (loadedFor != profile) {
            loadedFor = profile
            _pins.value = AppOrder.decode(prefs(context).getString(KEY, null))
        }
        return _pins.asStateFlow()
    }

    fun set(context: Context, pins: List<String>) {
        pins(context)
        prefs(context).edit().putString(KEY, AppOrder.encode(pins)).apply()
        _pins.value = pins
    }

    /** Pins [id] at the end, or takes it off. */
    fun toggle(context: Context, id: String) {
        val now = pins(context).value
        set(context, if (id in now) now - id else now + id)
    }

    /** Once for each profile: the pins it had in the side menu, which the panel used to show. */
    fun startFrom(context: Context, profileId: Int, sideMenu: List<String>) {
        val prefs = prefs(context, profileId)
        if (prefs.getBoolean(KEY_STARTED, false)) return
        prefs.edit().apply {
            putBoolean(KEY_STARTED, true)
            if (!prefs.contains(KEY) && sideMenu.isNotEmpty()) putString(KEY, AppOrder.encode(sideMenu))
        }.apply()
        if (profileId == ActiveProfile.id) reload(context)
    }

    /** Settings Sync wrote this from another TV: read it again. */
    fun reload(context: Context) { loadedFor = -1; pins(context) }

    /** A deleted profile's pins: its id is given to the next new profile. */
    fun forget(context: Context, profileId: Int) {
        prefs(context, profileId).edit().clear().apply()
        if (loadedFor == profileId) loadedFor = -1
    }

    private fun prefs(context: Context, profileId: Int = ActiveProfile.id) =
        context.applicationContext.getSharedPreferences(ActiveProfile.prefsName(PREFS, profileId), Context.MODE_PRIVATE)
}
