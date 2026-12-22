package com.nuvio.tv.ui.screens.home

import android.content.Context
import com.nuvio.tv.core.apps.AppOrder
import com.nuvio.tv.core.profile.ActiveProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The gear panel's own pins ([GearPin.id]), in the order they were picked, for each profile on its own. Null until some are
 * picked: the panel then shows the side menu's. Settings Sync carries them to other TVs.
 */
internal object GearPanelPins {
    private const val PREFS = "launcher_gear_pins"
    private const val KEY = "packages"

    private val _pins = MutableStateFlow<List<String>?>(null)
    private var loadedFor = -1

    @Synchronized
    fun pins(context: Context): StateFlow<List<String>?> {
        val profile = ActiveProfile.id
        if (loadedFor != profile) {
            loadedFor = profile
            _pins.value = prefs(context).getString(KEY, null)?.let(AppOrder::decode)
        }
        return _pins.asStateFlow()
    }

    fun set(context: Context, packages: List<String>) {
        pins(context)
        prefs(context).edit().putString(KEY, AppOrder.encode(packages)).apply()
        _pins.value = packages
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
