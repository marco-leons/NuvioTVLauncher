package com.nuvio.tv.core.homerows

import com.nuvio.tv.core.sync.HomeCatalogSettingsSyncService
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** A row's place in Home's order, for rows that are added and removed there. */
@Singleton
class HomeRowPlace @Inject constructor(
    private val layout: LayoutPreferenceDataStore,
    private val syncService: HomeCatalogSettingsSyncService
) {
    /** At the top, where a new row is seen, and switched on. */
    suspend fun putFirst(key: String) {
        val order = layout.homeCatalogOrderKeys.first()
        layout.setHomeCatalogOrderKeys(listOf(key) + order.filterNot { it == key })
        switchOn(key)
        syncService.triggerPush()
    }

    /** Right under the row [above], in the order given, and switched on. */
    suspend fun putUnder(above: String, keys: List<String>) {
        val order = layout.homeCatalogOrderKeys.first().filterNot { it in keys }
        val at = order.indexOf(above) + 1
        layout.setHomeCatalogOrderKeys(order.take(at) + keys + order.drop(at))
        keys.forEach { switchOn(it) }
        syncService.triggerPush()
    }

    /** Leaves nothing behind of a row that is gone. */
    suspend fun forget(key: String) {
        val order = layout.homeCatalogOrderKeys.first()
        if (key in order) layout.setHomeCatalogOrderKeys(order.filterNot { it == key })
        switchOn(key)
        syncService.triggerPush()
    }

    private suspend fun switchOn(key: String) {
        val off = layout.disabledHomeCatalogKeys.first()
        if (key in off) layout.setDisabledHomeCatalogKeys(off.filterNot { it == key })
    }
}
