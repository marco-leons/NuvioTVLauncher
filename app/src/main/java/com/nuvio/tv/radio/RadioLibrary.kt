package com.nuvio.tv.radio

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/**
 * Your saved radio stations and the ones played last, kept on this device.
 * Whole stations are stored, so Favourites and Recently Played show (and play) without asking the API.
 */
object RadioLibrary {
    private const val PREFS_NAME = "nuvio_radio"
    private const val KEY_FAVORITES = "favorites"
    private const val KEY_RECENTS = "recents"
    private const val MAX_RECENTS = 30

    private var prefs: SharedPreferences? = null

    private val _favorites = MutableStateFlow<List<RadioStation>>(emptyList())
    val favorites: StateFlow<List<RadioStation>> = _favorites.asStateFlow()

    private val _recents = MutableStateFlow<List<RadioStation>>(emptyList())
    val recents: StateFlow<List<RadioStation>> = _recents.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = store
        _favorites.value = RadioStation.listFromJson(store.getString(KEY_FAVORITES, null) ?: "[]")
        _recents.value = RadioStation.listFromJson(store.getString(KEY_RECENTS, null) ?: "[]")
    }

    fun isFavorite(stationId: String): Boolean = _favorites.value.any { it.id == stationId }

    fun toggleFavorite(station: RadioStation) {
        val now = _favorites.value
        _favorites.value = if (now.any { it.id == station.id }) now.filterNot { it.id == station.id } else now + station
        persist(KEY_FAVORITES, _favorites.value)
    }

    fun recordPlayed(station: RadioStation) {
        _recents.value = (listOf(station) + _recents.value.filterNot { it.id == station.id }).take(MAX_RECENTS)
        persist(KEY_RECENTS, _recents.value)
    }

    /** The saved station behind a playing radio song id, if it is a favourite or was played recently. */
    fun find(stationId: String): RadioStation? =
        _favorites.value.firstOrNull { it.id == stationId } ?: _recents.value.firstOrNull { it.id == stationId }

    private fun persist(key: String, stations: List<RadioStation>) {
        val array = JSONArray()
        stations.forEach { array.put(it.toJson()) }
        prefs?.edit()?.putString(key, array.toString())?.apply()
    }
}
