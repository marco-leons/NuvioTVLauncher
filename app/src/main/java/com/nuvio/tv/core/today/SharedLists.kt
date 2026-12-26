package com.nuvio.tv.core.today

import android.content.Context
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkFeature
import com.nuvio.tv.core.phonelink.PhoneLinkHost
import com.nuvio.tv.core.phonelink.PhoneLinkPeer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

@Serializable
data class ListItem(val id: Long, val text: String, val done: Boolean = false)

/** The family's two lists. */
@Serializable
data class HouseLists(val shopping: List<ListItem> = emptyList(), val chores: List<ListItem> = emptyList()) {
    operator fun get(list: HouseList) = if (list == HouseList.SHOPPING) shopping else chores
    private fun with(list: HouseList, items: List<ListItem>) = if (list == HouseList.SHOPPING) copy(shopping = items) else copy(chores = items)

    /** These lists after [change]. One that asks for something impossible changes nothing. */
    fun after(change: ListChange): HouseLists {
        val list = HouseList.entries.firstOrNull { it.name == change.list } ?: return this
        val items = this[list]
        return when {
            change.add != null -> {
                val text = change.add.replace(Regex("\\s+"), " ").trim().take(MAX_TEXT)
                // The same thing again: back on the list if it was ticked off.
                val old = items.firstOrNull { it.text.equals(text, ignoreCase = true) }
                if (text.isEmpty() || old == null && items.size >= MAX_ITEMS) this
                else with(list, items.filter { it != old } + ListItem(((shopping + chores).maxOfOrNull { it.id } ?: 0) + 1, text))
            }
            change.tick != null -> with(list, items.map { if (it.id == change.tick) it.copy(done = change.done) else it })
            change.clear -> with(list, items.filterNot { it.done })
            else -> this
        }
    }
}

private const val MAX_TEXT = 120
private const val MAX_ITEMS = 200

/** Their names are saved and sent. */
enum class HouseList { SHOPPING, CHORES }

/** One change to [list]: [add] something, [tick] an item off or on again ([done]), or [clear] the ones that are ticked off. */
@Serializable
data class ListChange(val list: String, val add: String? = null, val tick: Long? = null, val done: Boolean = false, val clear: Boolean = false)

private val listsJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

internal fun HouseLists.toBody(): JsonObject = listsJson.encodeToJsonElement(this).jsonObject
internal fun ListChange.toBody(): JsonObject = listsJson.encodeToJsonElement(this).jsonObject
internal fun houseLists(body: JsonObject): HouseLists = listsJson.decodeFromJsonElement(body)

/** The lists kept on this device, for everyone who uses it. */
@Singleton
class SharedLists @Inject constructor(@ApplicationContext context: Context, private val host: Provider<PhoneLinkHost>) {
    private val prefs = context.getSharedPreferences("today_lists", Context.MODE_PRIVATE)
    private val kept by lazy {
        MutableStateFlow(prefs.getString(KEY, null)?.let { runCatching { listsJson.decodeFromString<HouseLists>(it) }.getOrNull() } ?: HouseLists())
    }
    val lists: StateFlow<HouseLists> get() = kept.asStateFlow()

    /** Makes [change] and tells the phones that are connected. */
    @Synchronized
    fun change(change: ListChange): HouseLists {
        val new = kept.value.after(change)
        if (new != kept.value) {
            kept.value = new
            prefs.edit().putString(KEY, listsJson.encodeToString(HouseLists.serializer(), new)).apply()
            host.get().send(STATE, new.toBody())
        }
        return new
    }

    companion object {
        private const val KEY = "lists"
        const val PREFIX = "lists"
        const val GET = "lists.get"
        const val CHANGE = "lists.change"
        const val STATE = "lists.state"
    }
}

/** The TV's side of its lists: `lists.get` and `lists.change` ([ListChange]) answer with them, and `lists.state` tells phones they changed. */
@Singleton
internal class ListsFeature @Inject constructor(private val lists: Provider<SharedLists>) : PhoneLinkFeature {
    override val prefix = SharedLists.PREFIX

    override suspend fun onMessage(type: String, body: JsonObject, from: PhoneLinkPeer): JsonObject? = when (type) {
        SharedLists.GET -> lists.get().lists.value.toBody()
        SharedLists.CHANGE -> {
            val change = runCatching { listsJson.decodeFromJsonElement<ListChange>(body) }.getOrNull() ?: throw PhoneLinkException(PhoneLinkException.FAILED)
            lists.get().change(change).toBody()
        }
        SharedLists.STATE -> null // On the phone, which reads it from the connection
        else -> throw PhoneLinkException(PhoneLinkException.UNKNOWN_TYPE)
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface ListsModule {
    @Binds
    @IntoSet
    fun lists(feature: ListsFeature): PhoneLinkFeature
}
