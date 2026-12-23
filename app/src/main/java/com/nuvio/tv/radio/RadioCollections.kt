package com.nuvio.tv.radio

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.TextInputDialog
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A list of stations you named yourself, next to Favorites ("Morning", "Dutch pop"). */
data class RadioCollection(val id: String, val name: String, val stations: List<RadioStation>)

/**
 * Your own radio collections, kept on this device. Each shows as a row in the Radio tab and can be a
 * row on Home. Stations go in and out from the station's hold OK menu.
 */
object RadioCollections {
    private const val PREFS_NAME = "nuvio_radio_collections"
    private const val KEY_ALL = "all"

    private var prefs: SharedPreferences? = null
    private val _all = MutableStateFlow<List<RadioCollection>>(emptyList())
    val all: StateFlow<List<RadioCollection>> = _all.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = store
        _all.value = runCatching {
            val array = JSONArray(store.getString(KEY_ALL, null) ?: "[]")
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                RadioCollection(
                    id = o.optString("id").ifBlank { return@mapNotNull null },
                    name = o.optString("name"),
                    stations = RadioStation.listFromJson(o.optJSONArray("stations")?.toString() ?: "[]")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun find(id: String): RadioCollection? = _all.value.firstOrNull { it.id == id }

    /** A new collection named [name], with [first] in it. */
    fun create(name: String, first: RadioStation?): RadioCollection {
        val made = RadioCollection(UUID.randomUUID().toString(), name.trim(), listOfNotNull(first))
        save(_all.value + made)
        return made
    }

    fun rename(id: String, name: String) = save(_all.value.map { if (it.id == id) it.copy(name = name.trim()) else it })

    fun delete(id: String) = save(_all.value.filterNot { it.id == id })

    /** Puts [station] in collection [id], or takes it out when it's there. */
    fun toggle(id: String, station: RadioStation) = save(_all.value.map { c ->
        if (c.id != id) c
        else if (c.stations.any { it.id == station.id }) c.copy(stations = c.stations.filterNot { it.id == station.id })
        else c.copy(stations = c.stations + station)
    })

    private fun save(list: List<RadioCollection>) {
        _all.value = list
        val array = JSONArray()
        list.forEach { c ->
            array.put(JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("stations", JSONArray().apply { c.stations.forEach { put(it.toJson()) } })
            })
        }
        prefs?.edit()?.putString(KEY_ALL, array.toString())?.apply()
    }
}

/**
 * The collections menu for [station]: OK puts it in a collection or takes it out, hold OK renames or
 * deletes the collection, and New Collection makes one with the station in it.
 */
@Composable
internal fun RadioCollectionsMenu(station: RadioStation, onClose: () -> Unit) {
    val context = LocalContext.current
    remember(context) { RadioCollections.init(context) }
    val collections by RadioCollections.all.collectAsState()
    var naming by remember { mutableStateOf<RadioCollection?>(null) }
    var creating by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf<RadioCollection?>(null) }

    if (creating || naming != null) {
        RadioCollectionNameDialog(naming, station, onDone = { creating = false; naming = null })
        return
    }
    val manage = managing
    if (manage != null) {
        NuvioMenuDialog(title = manage.name, onDismiss = { managing = null }) {
            NuvioMenuRow(stringResource(R.string.radio_collection_rename), onClick = { managing = null; naming = manage })
            NuvioMenuRow(stringResource(R.string.radio_collection_delete), onClick = { managing = null; RadioCollections.delete(manage.id) })
        }
        return
    }
    NuvioMenuDialog(
        title = stringResource(R.string.radio_collection_menu_title),
        subtitle = stringResource(R.string.radio_collection_menu_hint, station.name),
        onDismiss = onClose,
        // Opened with a click, not a held OK: there's no key-up to swallow.
        suppressFirstKeyUp = false
    ) {
        collections.forEach { c ->
            val inIt = c.stations.any { it.id == station.id }
            NuvioMenuRow(
                label = c.name,
                value = if (inIt) stringResource(R.string.radio_collection_added) else null,
                onClick = { RadioCollections.toggle(c.id, station) },
                onLongClick = { managing = c }
            )
        }
        NuvioMenuRow(stringResource(R.string.radio_collection_new), onClick = { creating = true })
    }
}

/** Names a new collection (with [station] in it), or renames [editing]. */
@Composable
internal fun RadioCollectionNameDialog(editing: RadioCollection?, station: RadioStation?, onDone: () -> Unit) {
    val count = RadioCollections.all.collectAsState().value.size
    TextInputDialog(
        title = stringResource(if (editing == null) R.string.radio_collection_new else R.string.radio_collection_rename),
        initial = editing?.name ?: stringResource(R.string.radio_collection_default_name, count + 1),
        hint = stringResource(R.string.radio_collection_name_hint),
        confirmLabel = stringResource(R.string.radio_collection_save),
        onDismiss = onDone,
        onConfirm = { name ->
            if (name.isNotBlank()) {
                if (editing == null) RadioCollections.create(name, station) else RadioCollections.rename(editing.id, name)
            }
            onDone()
        }
    )
}
