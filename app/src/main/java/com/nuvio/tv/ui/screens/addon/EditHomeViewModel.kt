package com.nuvio.tv.ui.screens.addon

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.apps.InstalledApp
import com.nuvio.tv.core.apps.InstalledAppsRepository
import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.core.discover.DiscoverCatalogProvider
import com.nuvio.tv.core.discover.DiscoverFolderSupport
import com.nuvio.tv.core.homerows.HomeListCatalogProvider
import com.nuvio.tv.core.homerows.HomeListRow
import com.nuvio.tv.core.homerows.HomeListRowsStore
import com.nuvio.tv.core.homerows.HomeRowPlace
import com.nuvio.tv.core.homerows.HomeRowShuffle
import com.nuvio.tv.core.homerows.HomeRowSpot
import com.nuvio.tv.core.homerows.homeListRowKey
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.sync.HomeCatalogSettingsSyncService
import com.nuvio.tv.core.sync.homeCatalogKey
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.livetv.home.HomeLiveRows
import com.nuvio.tv.ui.screens.home.MODERN_CONTINUE_WATCHING_ROW_KEY
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** As many posters as the widest screen shows of a row in Edit Home. */
internal const val ROW_PICTURES = 14
private const val OFFER_MS = 250L

/** A row that can be added, as Edit Home shows it in its place before it is: [load] gets its posters when [pictures] aren't them. */
internal class RowOffer(val title: String, val line: String, val pictures: List<String> = emptyList(), val load: (suspend () -> List<String>)? = null, val add: () -> Unit)

/** What Edit Home shows and does besides the order itself: a row's pictures, its name, where a new one goes, and taking one off. */
@HiltViewModel
class EditHomeViewModel @Inject constructor(
    private val addonRepository: AddonRepository,
    private val serverCatalog: ServerCatalog,
    private val builtInCatalogs: BuiltInCatalogs,
    private val collections: CollectionsDataStore,
    private val catalogs: CatalogRepository,
    private val layout: LayoutPreferenceDataStore,
    private val syncService: HomeCatalogSettingsSyncService,
    private val listRows: HomeListRowsStore,
    private val liveRows: HomeLiveRows,
    private val folderSupport: DiscoverFolderSupport,
    private val place: HomeRowPlace,
    private val installedApps: InstalledAppsRepository,
    private val progress: WatchProgressRepository
) : ViewModel() {
    private val _pictures = MutableStateFlow<Map<String, List<String>>>(emptyMap())

    /** The first posters of the rows seen so far, by the row's key. */
    val pictures: StateFlow<Map<String, List<String>>> = _pictures.asStateFlow()
    private val asked = HashMap<String, CatalogOrderItem>()
    private val addons = combine(addonRepository.getInstalledAddons(), serverCatalog.addons, builtInCatalogs.addons) { own, servers, builtIn ->
        own.enabledAddons() + servers + builtIn
    }.shareIn(viewModelScope, SharingStarted.Lazily, replay = 1)

    /**
     * Loads a row's pictures once. The page asks from its top row down, and that is the order they go out in; no row
     * waits for another. A row that can't be read simply has none.
     */
    fun wantPictures(item: CatalogOrderItem) {
        if (item.liveRow != null || asked.put(item.key, item) != null) return
        viewModelScope.launch {
            val found = when {
                item.key == MODERN_CONTINUE_WATCHING_ROW_KEY -> progress.continueWatching.first().mapNotNull { it.poster }
                item.addonId.isEmpty() -> folderPictures(item.key)
                else -> catalogPictures(item)
            }
            if (found.isNotEmpty()) _pictures.update { it + (item.key to found.take(ROW_PICTURES)) }
        }
    }

    private suspend fun folderPictures(key: String): List<String> {
        val all = collections.collections.first() + builtInCatalogs.collections.first()
        return all.firstOrNull { "collection_${it.id}" == key }?.folders.orEmpty().mapNotNull { it.coverImageUrl }
    }

    suspend fun catalogPictures(item: CatalogOrderItem): List<String> {
        val (addon, catalog) = addons.mapNotNull { all ->
            val addon = all.firstOrNull { it.id == item.addonId }
            addon?.catalogs?.firstOrNull { homeCatalogKey(addon.id, it.apiType, it.id) == item.key }?.let { addon to it }
        }.first()
        val answer = catalogs.getCatalog(addon.baseUrl, addon.id, addon.displayName, catalog.id, catalog.name, catalog.apiType)
            .first { it !is NetworkResult.Loading }
        return (answer as? NetworkResult.Success)?.data?.items.orEmpty().mapNotNull { it.poster }
    }

    /** Null gives the row its own name back. */
    fun rename(item: CatalogOrderItem, name: String?) {
        viewModelScope.launch {
            val row = listRowId(item)
            if (row != null && !name.isNullOrBlank()) {
                listRows.rename(row, name)
                return@launch
            }
            val titles = layout.customCatalogTitles.first()
            layout.setCustomCatalogTitles(if (name.isNullOrBlank()) titles - item.key else titles + (item.key to name.trim()))
            syncService.triggerPush()
        }
    }

    // ---- Adding ----

    /** The rows there were before this pick: on Home (true) or off it. */
    private var here: Map<String, Boolean>? = null
    private val _landed = MutableStateFlow<String?>(null)

    /** The first of the rows that were just added. */
    val landed: StateFlow<String?> = _landed.asStateFlow()

    /** From now on new rows go under the row [after], or to the top; [items] are all rows, those that are off too. */
    fun aim(after: String?, items: List<CatalogOrderItem>) {
        _undo.value = null
        here = items.associate { it.key to !it.isDisabled }
        place.aim(HomeRowSpot(after, items.map { it.key }))
    }

    fun aimNowhere() {
        here = null
        offer(null)
        place.aim(null)
    }

    /** Catches every row that came on Home while someone was picking, however it got there, and puts it in the place asked for. */
    fun follow(items: List<CatalogOrderItem>) {
        val before = here ?: return
        here = items.associate { it.key to !it.isDisabled }
        // An add-on's catalog that was not even there yet has only just been read: nobody picked it.
        val new = items.filter { !it.isDisabled && (before[it.key] ?: (it.addonId.isNotEmpty() && !it.canRemove)) == false }.map { it.key }
        if (new.isEmpty()) return
        viewModelScope.launch {
            withContext(NonCancellable) { place.putNew(new) }
            _landed.value = new.first()
        }
    }

    override fun onCleared() = place.aim(null)

    fun landedSeen() { _landed.value = null }

    private val _offered = MutableStateFlow<RowOffer?>(null)
    private val _offeredPictures = MutableStateFlow<Map<String, List<String>>>(emptyMap())

    /** The row shown in its place before it is added. */
    internal val offered: StateFlow<RowOffer?> = _offered.asStateFlow()

    /** The posters of the rows offered so far, by name and source. */
    val offeredPictures: StateFlow<Map<String, List<String>>> = _offeredPictures.asStateFlow()
    private var offerJob: Job? = null

    internal fun offer(offer: RowOffer?) {
        _offered.value = offer
        offerJob?.cancel()
        val load = offer?.load ?: return
        if (offer.name in _offeredPictures.value) return
        offerJob = viewModelScope.launch {
            delay(OFFER_MS)
            val found = try {
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch // It keeps the pictures of its card.
            }
            if (found.isNotEmpty()) _offeredPictures.update { it + (offer.name to found.take(ROW_PICTURES)) }
        }
    }

    // ---- Taking off ----

    /** A row that was just taken off, and how it comes back. */
    class Removed(val name: String, internal val putBack: suspend () -> Unit)

    private val _undo = MutableStateFlow<Removed?>(null)
    val undo: StateFlow<Removed?> = _undo.asStateFlow()

    /**
     * Takes [item] off Home. A row someone added is gone; any other is only switched off by [switch], and waits in Add a
     * Row. [order] is how the rows stand now, for putting it back.
     */
    fun remove(item: CatalogOrderItem, order: List<String>, switch: () -> Unit) {
        val live = item.liveRow
        val list = lists.value[item.key]
        val slice = sliceId(item)
        val putBack: suspend () -> Unit = when {
            live != null -> ({ liveRows.add(live) })
            list != null -> ({ listRows.putBack(list) })
            slice != null -> ({ if (!folderSupport.isSaved(slice).first()) folderSupport.toggleSaved(slice) })
            else -> {
                switch()
                _undo.value = Removed(item.catalogName) { switch() }
                return
            }
        }
        _undo.value = Removed(item.catalogName) {
            putBack()
            place.putBack(item.key, order)
        }
        viewModelScope.launch {
            withContext(NonCancellable) {
                when {
                    live != null -> liveRows.remove(live.id)
                    list != null -> listRows.remove(list.id)
                    slice != null -> if (folderSupport.isSaved(slice).first()) folderSupport.toggleSaved(slice)
                }
                place.forget(item.key)
            }
        }
    }

    fun undo() {
        val removed = _undo.value ?: return
        _undo.value = null
        viewModelScope.launch { withContext(NonCancellable) { removed.putBack() } }
    }

    /** After another change the order it was taken from isn't there any more. */
    fun forgetUndo() { _undo.value = null }

    // ---- More for one row ----

    /** The rows from lists and filters, by their key on Home. */
    val lists: StateFlow<Map<String, HomeListRow>> = listRows.rows.map { rows -> rows.associateBy { homeListRowKey(it.id) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun shuffle(row: HomeListRow, shuffle: HomeRowShuffle?) {
        viewModelScope.launch {
            listRows.shuffle(row.id, shuffle)
            newPictures(row)
        }
    }

    /** Puts the lists of [other] in [row]. */
    fun combine(row: HomeListRow, other: HomeListRow) {
        forgetUndo()
        viewModelScope.launch {
            if (!listRows.combine(row.id, other.id)) return@launch
            place.forget(homeListRowKey(other.id))
            newPictures(row)
        }
    }

    /** Makes a combined row's lists rows of their own again, under each other. */
    fun takeApart(row: HomeListRow) {
        forgetUndo()
        viewModelScope.launch {
            val others = listRows.takeApart(row.id) ?: return@launch
            place.putUnder(homeListRowKey(row.id), others.map(::homeListRowKey))
            newPictures(row)
        }
    }

    /** A row that shows something else gets its pictures anew. */
    private fun newPictures(row: HomeListRow) {
        asked.remove(homeListRowKey(row.id))?.let(::wantPictures)
    }

    /** The ids of the collections someone made or added, which can be changed. */
    val ownCollections: StateFlow<Set<String>> = collections.collections.map { own -> own.mapTo(HashSet()) { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** The Apps row's apps as Home shows them. */
    val apps: StateFlow<List<InstalledApp>> = installedApps.homeApps.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun moveApp(packageName: String, by: Int): Int? {
        val before = apps.value
        val at = before.indexOfFirst { it.packageName == packageName }
        val to = at + by
        if (at < 0 || to !in before.indices) return null
        viewModelScope.launch { installedApps.move(installedApps.apps.first(), before[at], by, skipHidden = true) }
        return to
    }
}

/** Tells one offered row from another. */
internal val RowOffer.name: String get() = "$title|$line"

private fun listRowId(item: CatalogOrderItem): String? =
    item.key.takeIf { item.addonId == HomeListCatalogProvider.ADDON_ID }?.removePrefix(homeListRowKey(""))

private val SAVED_SLICE = BuiltInCatalogs.homeKey(DiscoverCatalogProvider.ADDON_ID, HomeListCatalogProvider.ROW_TYPE, DiscoverCatalogProvider.CATALOG_SAVED)

private fun sliceId(item: CatalogOrderItem): String? = item.key.takeIf { it.startsWith(SAVED_SLICE) }?.removePrefix(SAVED_SLICE)

/** A row someone added, which is gone once taken off; the others keep a place in Add a Row. */
internal val CatalogOrderItem.canRemove: Boolean get() = liveRow != null || listRowId(this) != null || sliceId(this) != null

/** The app's own rows and collections have their names set elsewhere. */
internal val CatalogOrderItem.canRename: Boolean get() = liveRow == null && addonId.isNotEmpty()
