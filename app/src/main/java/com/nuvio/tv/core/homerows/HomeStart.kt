package com.nuvio.tv.core.homerows

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.core.discover.DiscoverCatalogProvider
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.CollectionSyncService
import com.nuvio.tv.core.sync.HomeCatalogSettingsSyncService
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.DiscoverStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.homeRowsOf
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.home.HomeLiveRows
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/** Whether a new profile is still to be asked how its Home should look. Kept on this device, and read without waiting: it is asked at every start. */
@Singleton
class HomeStartAsk @Inject constructor(@ApplicationContext context: Context) {
    private val prefs by lazy { context.getSharedPreferences("home_start", Context.MODE_PRIVATE) }
    private val _asking = MutableStateFlow<Set<String>?>(null)

    /** The profiles that are still to be asked. */
    val asking: StateFlow<Set<String>?> get() = _asking.also { if (it.value == null) it.value = saved() }.asStateFlow()

    fun set(profileId: Int, ask: Boolean) {
        val next = if (ask) saved() + "$profileId" else saved() - "$profileId"
        prefs.edit().putStringSet(PROFILES, next).apply()
        _asking.value = next
    }

    private fun saved(): Set<String> = _asking.value ?: prefs.getStringSet(PROFILES, null).orEmpty().toSet()

    private companion object {
        const val PROFILES = "profiles"
    }
}

/** Gives the open profile a Home to start with: a ready-made one, or another profile's. */
@Singleton
class HomeStart @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager,
    private val layout: LayoutPreferenceDataStore,
    private val listRows: HomeListRowsStore,
    private val liveRows: HomeLiveRows,
    private val livePrefs: LiveTvPreferences,
    private val discover: DiscoverStore,
    private val syncService: HomeCatalogSettingsSyncService,
    private val collectionSync: CollectionSyncService
) {
    /** Whether the open profile has a Home of its own already, from its account perhaps. */
    suspend fun hasHome(): Boolean = layout.homeCatalogOrderKeys.first().isNotEmpty() || layout.disabledHomeCatalogKeys.first().isNotEmpty()

    /**
     * Makes [rows] the profile's Home, in that order. [others] are the rows it has now, as the key in Home's order and
     * the key that switches it off: those that aren't in [rows] are off, and wait in Add a Row.
     */
    suspend fun use(rows: List<StarterRow>, name: (StarterRow) -> String, others: List<Pair<String, String>>) {
        val live = ArrayList<HomeLiveRow>()
        val slices = ArrayList<String>()
        val keys = rows.mapNotNull { row ->
            when (row) {
                is StarterRow.Fixed -> row.key
                is StarterRow.Slice -> {
                    slices += row.id
                    BuiltInCatalogs.homeKey(DiscoverCatalogProvider.ADDON_ID, HomeListCatalogProvider.ROW_TYPE, DiscoverCatalogProvider.CATALOG_SAVED + row.id)
                }
                is StarterRow.Filter -> listRows.add(HomeListRow(name = name(row), kind = HomeListKind.FILTER, filter = row.filter))?.let { homeListRowKey(it.id) }
                is StarterRow.Live -> generateSequence { row.row() }.first { new -> live.none { it.id == new.id } }.also { live += it }.key
            }
        }
        liveRows.setAll(live)
        discover.update { it.copy(savedSlices = it.savedSlices + (slices - it.savedSlices.toSet())) }
        val rest = others.filter { (key, _) -> key !in keys && !HomeLiveRow.isKey(key) }
        layout.setFollowAddonsOrder(false)
        layout.setHomeCatalogOrderKeys(keys + rest.map { it.first })
        layout.setDisabledHomeCatalogKeys(rest.map { it.second })
        syncService.triggerPush()
    }

    /** Makes the profile's Home the same as the one of profile [from]: its rows, their order and their names. */
    suspend fun copy(from: Int) {
        val to = profileManager.activeProfileId.value
        copyKeys(LayoutPreferenceDataStore.FEATURE, from, to) { it in LayoutPreferenceDataStore.HOME_ROW_KEYS }
        copyKeys(HOME_LIST_ROWS_FEATURE, from, to) { it.startsWith(HOME_LIST_ROW_PREFIX) }
        copyKeys(CollectionsDataStore.FEATURE, from, to) { true }
        liveRows.setAll(HomeLiveRow.decode(livePrefs.homeRowsOf(from)))
        val saved = discover.profileOf(from).settings.savedSlices
        discover.update { it.copy(savedSlices = saved) }
        syncService.triggerPush()
        collectionSync.triggerPush()
    }

    private suspend fun copyKeys(feature: String, from: Int, to: Int, wanted: (String) -> Boolean) {
        val there = factory.get(from, feature).data.first()
        factory.get(to, feature).edit { prefs ->
            prefs.asMap().keys.filter { wanted(it.name) }.forEach { prefs.remove(it) }
            @Suppress("UNCHECKED_CAST") // A value goes back under the key it came from.
            there.asMap().forEach { (key, value) -> if (wanted(key.name)) prefs[key as Preferences.Key<Any>] = value }
        }
    }
}
