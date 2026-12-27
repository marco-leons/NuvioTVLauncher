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
import com.nuvio.tv.livetv.home.HomeLiveRows
import dagger.hilt.android.lifecycle.HiltViewModel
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
import javax.inject.Inject

internal const val ROW_PICTURES = 5

/** What Arrange Home shows and does besides the order itself: a row's pictures, its name, taking it off, and the Apps row's apps. */
@HiltViewModel
class ArrangeHomeViewModel @Inject constructor(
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
    private val installedApps: InstalledAppsRepository
) : ViewModel() {
    private val _pictures = MutableStateFlow<Map<String, List<String>>>(emptyMap())

    /** The first posters of the rows seen so far, by the row's key. */
    val pictures: StateFlow<Map<String, List<String>>> = _pictures.asStateFlow()
    private val asked = HashSet<String>()
    private val addons = combine(addonRepository.getInstalledAddons(), serverCatalog.addons, builtInCatalogs.addons) { own, servers, builtIn ->
        own.enabledAddons() + servers + builtIn
    }.shareIn(viewModelScope, SharingStarted.Lazily, replay = 1)

    /**
     * Loads a row's pictures once. The page asks from its top row down, and that is the order they go out in; no row
     * waits for another. A row that can't be read simply has none.
     */
    fun wantPictures(item: CatalogOrderItem) {
        if (item.liveRow != null || !asked.add(item.key)) return
        viewModelScope.launch {
            val found = if (item.addonId.isEmpty()) folderPictures(item.key) else catalogPictures(item)
            if (found.isNotEmpty()) _pictures.update { it + (item.key to found.take(ROW_PICTURES)) }
        }
    }

    private suspend fun folderPictures(key: String): List<String> {
        val all = collections.collections.first() + builtInCatalogs.collections.first()
        return all.firstOrNull { "collection_${it.id}" == key }?.folders.orEmpty().mapNotNull { it.coverImageUrl }
    }

    private suspend fun catalogPictures(item: CatalogOrderItem): List<String> {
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

    /** Takes a row that was added in Add Row off Home. */
    fun remove(item: CatalogOrderItem) {
        viewModelScope.launch {
            val live = item.liveRow
            val list = listRowId(item)
            val slice = sliceId(item)
            when {
                live != null -> liveRows.remove(live.id)
                list != null -> listRows.remove(list)
                slice != null -> if (folderSupport.isSaved(slice).first()) folderSupport.toggleSaved(slice)
                else -> return@launch
            }
            place.forget(item.key)
        }
    }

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
        viewModelScope.launch {
            if (!listRows.combine(row.id, other.id)) return@launch
            place.forget(homeListRowKey(other.id))
            newPictures(row)
        }
    }

    /** Makes a combined row's lists rows of their own again, under each other. */
    fun takeApart(row: HomeListRow) {
        viewModelScope.launch {
            val others = listRows.takeApart(row.id) ?: return@launch
            place.putUnder(homeListRowKey(row.id), others.map(::homeListRowKey))
            newPictures(row)
        }
    }

    /** A row that shows something else gets its pictures anew. */
    private fun newPictures(row: HomeListRow) {
        val key = homeListRowKey(row.id)
        asked -= key
        _again.update { it + 1 }
    }

    private val _again = MutableStateFlow(0)

    /** Goes up when a row's pictures have to be asked for again. */
    val again: StateFlow<Int> = _again.asStateFlow()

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

private fun listRowId(item: CatalogOrderItem): String? =
    item.key.takeIf { item.addonId == HomeListCatalogProvider.ADDON_ID }?.removePrefix(homeListRowKey(""))

private val SAVED_SLICE = BuiltInCatalogs.homeKey(DiscoverCatalogProvider.ADDON_ID, HomeListCatalogProvider.ROW_TYPE, DiscoverCatalogProvider.CATALOG_SAVED)

private fun sliceId(item: CatalogOrderItem): String? = item.key.takeIf { it.startsWith(SAVED_SLICE) }?.removePrefix(SAVED_SLICE)

/** A row someone added in Add Row, which can be taken off for good; the rest can only be turned off. */
internal val CatalogOrderItem.canRemove: Boolean get() = liveRow != null || listRowId(this) != null || sliceId(this) != null

/** The app's own rows and collections have their names set elsewhere. */
internal val CatalogOrderItem.canRename: Boolean get() = liveRow == null && addonId.isNotEmpty()
