package com.nuvio.tv.core.server.computer

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.sharingRead
import com.nuvio.tv.livetv.data.sharingWrite
import com.nuvio.tv.settings.sharing.SharingCatalog
import com.nuvio.tv.settings.sharing.SharingField
import com.nuvio.tv.settings.sharing.SharingNative
import com.nuvio.tv.settings.sharing.SharingPolicy
import com.nuvio.tv.settings.sharing.SharingScope
import com.nuvio.tv.settings.sharing.SharingStrings
import com.nuvio.tv.settings.sharing.SharingTransactions
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** One switch on the page. */
@Serializable
data class ComputerSwitch(val id: String, val label: String, val on: Boolean, val about: String? = null)

/** Switches under one heading. */
@Serializable
data class ComputerSection(val title: String, val switches: List<ComputerSwitch>)

/** One part of the settings, in the list at the side. */
@Serializable
data class ComputerGroup(val title: String, val sections: List<ComputerSection>)

/**
 * The on/off settings, for Settings on Your Computer: the ones SharingCatalog knows, for the profile in use, and the
 * switches of Experimental. Choices, numbers and texts aren't among them, so no key or password ever is.
 */
internal class ComputerSettings @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val native: SharingNative,
    private val live: LiveTvPreferences,
    private val profiles: ProfileManager
) {
    // Two switches pressed at once: settings are written one after the other.
    private val writing = Mutex()

    /** [experiments]: the Experimental page's sections, by title. */
    suspend fun groups(experiments: List<Pair<Int, List<ExperimentalSwitch>>>): List<ComputerGroup> {
        val words = context.withAppLocale()
        val profile = profiles.activeProfileId.value
        val values = native.read(profile, FIELDS.filter { it.owner != LIVE }) + live.sharingRead(profile, FIELDS.filter { it.owner == LIVE })
        val settings = FIELDS.groupBy { it.category }.toSortedMap().map { (category, fields) ->
            ComputerGroup(words.getString(SharingStrings.category(category)), fields.groupBy { it.section }.map { (section, here) ->
                ComputerSection(words.getString(SharingStrings.section(section)), here.mapNotNull { field ->
                    // Never changed, and nothing says what it is then: better left out than shown wrong.
                    val on = values[field.id].on() ?: SettingDefaults.isOn(field.id) ?: return@mapNotNull null
                    ComputerSwitch(field.id, words.getString(SharingStrings.label(field)), on)
                })
            }.filter { it.switches.isNotEmpty() })
        }
        val new = ComputerGroup(words.getString(R.string.experimental_nav_label), experiments.map { (title, switches) ->
            ComputerSection(words.getString(title), switches.map {
                ComputerSwitch(EXPERIMENT + it.key, words.getString(it.title), it.on(context).value, words.getString(it.about))
            })
        }.filter { it.switches.isNotEmpty() })
        return (settings + new).filter { it.sections.isNotEmpty() }
    }

    /** False when there is no such switch. */
    suspend fun set(id: String, on: Boolean, experiments: List<Pair<Int, List<ExperimentalSwitch>>>): Boolean {
        if (id.startsWith(EXPERIMENT)) {
            val switch = experiments.flatMap { it.second }.firstOrNull { EXPERIMENT + it.key == id } ?: return false
            switch.set(context, on)
            return true
        }
        val field = FIELDS.firstOrNull { it.id == id } ?: return false
        val profile = profiles.activeProfileId.value
        val values = mapOf(id to JsonObject(mapOf("t" to JsonPrimitive("b"), "v" to JsonPrimitive(on))))
        // A setting that is the same for all profiles is kept in one shared place.
        val shared = SharingPolicy.current.scope(field, profile) == SharingScope.ALL_PROFILES
        writing.withLock {
            val transaction = SharingTransactions.begin()
            try {
                if (field.owner == LIVE) live.sharingWrite(profile, listOf(field), values, shared = shared)
                else native.write(profile, listOf(field), values, shared = shared)
            } finally {
                SharingTransactions.finish(transaction)
                SharingPolicy.changed()
            }
        }
        return true
    }

    private fun JsonElement?.on(): Boolean? = ((this as? JsonObject)?.get("v") as? JsonPrimitive)?.booleanOrNull

    companion object {
        private const val LIVE = "live"
        private const val EXPERIMENT = "experimental/"
        val FIELDS: List<SharingField> by lazy { SharingCatalog.fields.filter { it.valueType == "b" && it.path.isEmpty() && !it.ownerManaged } }
    }
}
