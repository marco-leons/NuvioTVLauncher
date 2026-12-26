package com.nuvio.tv.core.phonelink

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A device this one was paired with: a TV on a phone (with where it was last found), a phone on a TV. */
@Serializable
data class PairedDevice(val id: String, val name: String, val host: String? = null, val port: Int = PhoneLinkServer.PORT)

/** The paired devices, kept on this device only: they stay out of Setup Sync and backups, as a pairing is between two devices. */
class PairedDevices(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("phone_link", Context.MODE_PRIVATE))

    private val state = MutableStateFlow(read())
    val all: StateFlow<List<PairedDevice>> = state

    operator fun get(id: String): PairedDevice? = state.value.firstOrNull { it.id == id }

    /** Adds [device], or replaces what was known about it. */
    fun put(device: PairedDevice) = change { list -> list.filter { it.id != device.id } + device }

    fun remove(id: String) = change { list -> list.filter { it.id != id } }

    @Synchronized
    private fun change(to: (List<PairedDevice>) -> List<PairedDevice>) {
        state.update(to)
        prefs.edit().putString(KEY, Json.encodeToString(LIST, state.value)).apply()
    }

    private fun read(): List<PairedDevice> =
        prefs.getString(KEY, null)?.let { runCatching { Json { ignoreUnknownKeys = true }.decodeFromString(LIST, it) }.getOrNull() }.orEmpty()

    private companion object {
        const val KEY = "paired"
        val LIST = ListSerializer(PairedDevice.serializer())
    }
}
