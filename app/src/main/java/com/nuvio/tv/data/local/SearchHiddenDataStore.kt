package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** The addons and catalogs this profile leaves out of search on this device, by the keys of SearchSource. */
@Singleton
class SearchHiddenDataStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    private val hiddenKey = stringSetPreferencesKey("hidden_keys")

    val hidden: Flow<Set<String>> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { it[hiddenKey].orEmpty() }
    }.distinctUntilChanged()

    suspend fun update(change: (Set<String>) -> Set<String>) {
        factory.get(profileManager.activeProfileId.value, FEATURE).edit { prefs ->
            prefs[hiddenKey] = change(prefs[hiddenKey].orEmpty())
        }
    }

    private companion object {
        const val FEATURE = "search_hidden"
    }
}
