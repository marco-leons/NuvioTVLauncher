package com.nuvio.tv.core.homerows

import android.util.Log
import com.nuvio.tv.core.sync.CollectionSyncService
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.ServerConfiguration
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import io.github.jan.supabase.auth.Auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "CollectionPacks"
private const val PACK_LIMIT_BYTES = 8L * 1024 * 1024
private const val NUVIO_SERVER = "https://api.nuvio.tv"
private const val NUVIO_PACKS = "https://nuvio.tv/api/community-collections/"

/** Reads the shared packs of collections, and puts their collections on Home or takes them off again. */
@Singleton
class CollectionPacks @Inject constructor(
    private val http: OkHttpClient,
    private val collections: CollectionsDataStore,
    private val syncService: CollectionSyncService,
    private val addons: AddonRepository,
    private val auth: Auth,
    private val server: ServerConfiguration,
    private val place: HomeRowPlace
) {
    /** The ids of the collections there are, of a pack or the viewer's own. */
    val added: Flow<Set<String>> = collections.collections.map { all -> all.mapTo(HashSet()) { it.id } }

    /** The newest version from nuvio.tv for someone signed in to Nuvio, else the maker's own public copy. */
    suspend fun load(pack: CollectionPack): List<Collection> {
        val installed = addons.getInstalledAddons().first().enabledAddons().mapTo(HashSet()) { it.id }
        return withContext(Dispatchers.IO) {
            val shared = auth.currentAccessTokenOrNull()?.takeIf { it.isNotBlank() && server.isNuviosOwn }?.let { token ->
                runCatching { fromNuvio(pack, token, installed) }
                    .onFailure { Log.w(TAG, "${pack.name} not read from nuvio.tv: ${it.message}") }.getOrNull()
            }
            shared?.ifEmpty { null } ?: fromMaker(pack, installed)
        }
    }

    private fun fromNuvio(pack: CollectionPack, token: String, installed: Set<String>): List<Collection> {
        val answer = parseSharedPack(text(NUVIO_PACKS + pack.sharedAs, token)) ?: throw IOException("no collections in the answer")
        val settings = answer.settings + listOfNotNull(runCatching { makersSettings(pack) }.getOrNull())
        return pack.readyForHome(collections.importFromJson(answer.collections), PackCatalogs(settings), installed)
    }

    private fun fromMaker(pack: CollectionPack, installed: Set<String>): List<Collection> {
        val shared = collections.importFromJson(text(pack.file))
        if (shared.isEmpty()) throw IOException("${pack.name} holds no collections")
        return pack.readyForHome(shared, PackCatalogs(listOfNotNull(makersSettings(pack))), installed)
    }

    private fun makersSettings(pack: CollectionPack): JSONObject? = pack.catalogs?.let { JSONObject(text(it)) }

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

    /** A sign-in for another server is not Nuvio's to see. */
    private val ServerConfiguration.isNuviosOwn: Boolean get() = !isCustom && backendUrl.trimEnd('/') == NUVIO_SERVER

    private fun text(address: String, token: String? = null): String = http.newCall(
        Request.Builder().url(address).apply { if (token != null) header("Authorization", "Bearer $token") }.build()
    ).execute().use { response ->
        if (!response.isSuccessful) throw IOException("The pack's address answered ${response.code}")
        val source = response.body?.source() ?: throw IOException("The pack's address sent nothing")
        if (source.request(PACK_LIMIT_BYTES + 1)) throw IOException("The pack is too long")
        source.buffer.readUtf8()
    }
}
