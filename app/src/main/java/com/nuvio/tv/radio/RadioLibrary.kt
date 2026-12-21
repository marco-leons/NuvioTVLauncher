package com.nuvio.tv.radio

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.util.Locale

/**
 * Your saved radio stations and the ones played last, kept on this device.
 * Whole stations are stored, so Favourites and Recently Played show (and play) without asking the API.
 */
object RadioLibrary {
    private const val PREFS_NAME = "nuvio_radio"
    private const val KEY_FAVORITES = "favorites"
    private const val KEY_RECENTS = "recents"
    private const val KEY_COUNTRY = "country"
    private const val KEY_PICKED_COUNTRIES = "picked_countries"
    private const val MAX_PICKED_COUNTRIES = 12
    private const val MAX_RECENTS = 30

    private var prefs: SharedPreferences? = null

    private val _favorites = MutableStateFlow<List<RadioStation>>(emptyList())
    val favorites: StateFlow<List<RadioStation>> = _favorites.asStateFlow()

    private val _recents = MutableStateFlow<List<RadioStation>>(emptyList())
    val recents: StateFlow<List<RadioStation>> = _recents.asStateFlow()

    /** The country (ISO 3166-1 code) whose popular stations Radio and Home show. Starts as the device's. */
    private val _country = MutableStateFlow(Locale.getDefault().country)
    val country: StateFlow<String> = _country.asStateFlow()

    /** Countries picked before, the latest first; the country picker lists them at the top. */
    private val _pickedCountries = MutableStateFlow<List<String>>(emptyList())
    val pickedCountries: StateFlow<List<String>> = _pickedCountries.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = store
        _favorites.value = RadioStation.listFromJson(store.getString(KEY_FAVORITES, null) ?: "[]")
        _recents.value = RadioStation.listFromJson(store.getString(KEY_RECENTS, null) ?: "[]")
        store.getString(KEY_COUNTRY, null)?.let { _country.value = it }
        _pickedCountries.value = store.getString(KEY_PICKED_COUNTRIES, null)
            ?.split(',')?.filter { it.isNotBlank() }.orEmpty()
    }

    fun setCountry(code: String) {
        _country.value = code
        val picked = (listOf(code) + _pickedCountries.value.filter { it != code }).take(MAX_PICKED_COUNTRIES)
        _pickedCountries.value = picked
        prefs?.edit()
            ?.putString(KEY_COUNTRY, code)
            ?.putString(KEY_PICKED_COUNTRIES, picked.joinToString(","))
            ?.apply()
    }

    /** [code]'s name in the device's language, such as "Netherlands" for NL. */
    fun countryName(code: String): String = Locale("", code).displayCountry.ifBlank { code }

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
