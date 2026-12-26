package com.nuvio.tv.core.homerows

import com.nuvio.tv.core.sync.CollectionSyncService
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val PACK_LIMIT_BYTES = 8L * 1024 * 1024

/** Reads the shared packs of collections, and puts their collections on Home or takes them off again. */
@Singleton
class CollectionPacks @Inject constructor(
    private val http: OkHttpClient,
    private val collections: CollectionsDataStore,
    private val syncService: CollectionSyncService,
    private val addons: AddonRepository,
    private val place: HomeRowPlace
) {
    /** The ids of the collections there are, of a pack or the viewer's own. */
    val added: Flow<Set<String>> = collections.collections.map { all -> all.mapTo(HashSet()) { it.id } }

    suspend fun load(pack: CollectionPack): List<Collection> {
        val installed = addons.getInstalledAddons().first().enabledAddons().mapTo(HashSet()) { it.id }
        return withContext(Dispatchers.IO) {
            val shared = collections.importFromJson(text(pack.file))
            if (shared.isEmpty()) throw IOException("${pack.name} holds no collections")
            pack.readyForHome(shared, PackCatalogs(pack.catalogs?.let(::text)), installed)
        }
    }

    suspend fun toggle(collection: Collection) {
        if (collection.id in added.first()) {
            collections.removeCollection(collection.id)
            place.forget(homeKey(collection))
            syncService.triggerPush()
        } else add(listOf(collection))
    }

    /** Adds those not on Home yet, in the order they are given. */
    suspend fun add(wanted: List<Collection>) {
        val here = added.first()
        val new = wanted.filterNot { it.id in here }
        if (new.isEmpty()) return
        collections.setCollections(collections.getCurrentCollections() + new)
        new.asReversed().forEach { place.putFirst(homeKey(it)) }
        syncService.triggerPush()
    }

    private fun homeKey(collection: Collection) = "collection_${collection.id}"

    private fun text(address: String): String = http.newCall(Request.Builder().url(address).build()).execute().use { response ->
        if (!response.isSuccessful) throw IOException("The pack's address answered ${response.code}")
        val source = response.body?.source() ?: throw IOException("The pack's address sent nothing")
        if (source.request(PACK_LIMIT_BYTES + 1)) throw IOException("The pack is too long")
        source.buffer.readUtf8()
    }
}
