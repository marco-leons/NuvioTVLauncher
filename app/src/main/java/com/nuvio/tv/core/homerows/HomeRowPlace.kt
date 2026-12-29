package com.nuvio.tv.core.homerows

import com.nuvio.tv.core.sync.HomeCatalogSettingsSyncService
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Where new rows go while someone picks them: under the row [after], or at the top without one. [order] is all of Home as it is now. */
data class HomeRowSpot(val after: String?, val order: List<String>)

/** A row's place in Home's order, for rows that are added and removed there. */
@Singleton
class HomeRowPlace @Inject constructor(
    private val layout: LayoutPreferenceDataStore,
    private val syncService: HomeCatalogSettingsSyncService
) {
    private val lock = Mutex()

    /** The spot now, and the rows that were put there already. */
    private class Aim(val spot: HomeRowSpot, val placed: Set<String> = emptySet())
    @Volatile private var aim: Aim? = null

    /** Sends the rows added from now on to [spot], one under the other; null sends them to the top again. */
    fun aim(spot: HomeRowSpot?) { aim = spot?.let { Aim(it) } }

    /** Puts rows that were just added where they were asked for, in the order given, and switches them on. */
    suspend fun putNew(keys: List<String>) = lock.withLock {
        val aimed = aim
        val new = keys.filterNot { aimed != null && it in aimed.placed }
        if (new.isNotEmpty()) {
            val order = (aimed?.spot?.order ?: layout.homeCatalogOrderKeys.first()).filterNot { it in new }
            val at = aimed?.spot?.after?.let { order.indexOf(it) + 1 } ?: 0
            val next = order.take(at) + new + order.drop(at)
            if (aimed != null) {
                if (aim === aimed) aim = Aim(HomeRowSpot(new.last(), next), aimed.placed + new)
                // The add-ons' own order would put the row back where its add-on stands.
                if (layout.followAddonsOrder.first()) layout.setFollowAddonsOrder(false)
            }
            layout.setHomeCatalogOrderKeys(next)
        }
        switchOn(keys)
        syncService.triggerPush()
    }

    /** Right under the row [above], in the order given, and switched on. */
    suspend fun putUnder(above: String, keys: List<String>) = lock.withLock {
        val order = layout.homeCatalogOrderKeys.first().filterNot { it in keys }
        val at = order.indexOf(above) + 1
        layout.setHomeCatalogOrderKeys(order.take(at) + keys + order.drop(at))
        switchOn(keys)
        syncService.triggerPush()
    }

    /** Puts [key] back where it was in [order], and switches it on. */
    suspend fun putBack(key: String, order: List<String>) = lock.withLock {
        layout.setHomeCatalogOrderKeys(order)
        switchOn(listOf(key))
        syncService.triggerPush()
    }

    /** Leaves nothing behind of a row that is gone. */
    suspend fun forget(key: String) = lock.withLock {
        aim = aim?.let { old ->
            // Taken off again right after it was added: the next one still goes to the same place.
            val above = old.spot.order.getOrNull(old.spot.order.indexOf(key) - 1)
            Aim(HomeRowSpot(if (old.spot.after == key) above else old.spot.after, old.spot.order - key), old.placed - key)
        }
        val order = layout.homeCatalogOrderKeys.first()
        if (key in order) layout.setHomeCatalogOrderKeys(order.filterNot { it == key })
        switchOn(listOf(key))
        syncService.triggerPush()
    }

    private suspend fun switchOn(keys: List<String>) {
        val off = layout.disabledHomeCatalogKeys.first()
        if (off.any { it in keys }) layout.setDisabledHomeCatalogKeys(off.filterNot { it in keys })
    }
}
