package com.nuvio.tv.ui.screens.addrow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.core.discover.DiscoverCatalogProvider
import com.nuvio.tv.core.discover.DiscoverFolderSupport
import com.nuvio.tv.core.discover.discoverRegion
import com.nuvio.tv.core.homerows.HOME_LIST_ROWS_MAX
import com.nuvio.tv.core.homerows.HomeListCatalogProvider
import com.nuvio.tv.core.homerows.HomeListKind
import com.nuvio.tv.core.homerows.HomeListRow
import com.nuvio.tv.core.homerows.HomeListRowsStore
import com.nuvio.tv.core.homerows.HomeRowFilter
import com.nuvio.tv.core.homerows.HomeRowPlace
import com.nuvio.tv.core.homerows.PublicListCard
import com.nuvio.tv.core.homerows.PublicListSite
import com.nuvio.tv.core.homerows.PublicLists
import com.nuvio.tv.core.homerows.homeListRowKey
import com.nuvio.tv.core.homerows.parsePublicListLink
import com.nuvio.tv.data.local.DiscoverStore
import com.nuvio.tv.domain.model.MetaPreview
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

private const val TYPING_MS = 500L
private const val FILTER_MS = 350L

/** Cards that were asked for: public lists or film series. */
data class AddRowCards(
    val query: String = "",
    val cards: List<PublicListCard> = emptyList(),
    val loading: Boolean = true,
    val failed: Boolean = false,
    /** The query was an address that leads nowhere everyone can go. */
    val badLink: Boolean = false
)

/** The filters of Make Your Own and what they give. */
data class AddRowPreview(
    val filter: HomeRowFilter = HomeRowFilter(),
    val items: List<MetaPreview> = emptyList(),
    val loading: Boolean = true,
    val failed: Boolean = false
)

/** Add a Row: finds what can be a row, and puts it on Home or takes it off again. */
@HiltViewModel
class AddRowViewModel @Inject constructor(
    private val store: HomeListRowsStore,
    private val place: HomeRowPlace,
    private val lists: PublicLists,
    private val catalog: HomeListCatalogProvider,
    private val folderSupport: DiscoverFolderSupport,
    private val discoverRows: DiscoverCatalogProvider,
    discover: DiscoverStore
) : ViewModel() {
    private val _publicLists = MutableStateFlow(AddRowCards())
    val publicLists: StateFlow<AddRowCards> = _publicLists.asStateFlow()
    private val _series = MutableStateFlow(AddRowCards())
    val series: StateFlow<AddRowCards> = _series.asStateFlow()
    private val _site = MutableStateFlow<PublicListSite?>(null)
    val site: StateFlow<PublicListSite?> = _site.asStateFlow()
    private val _preview = MutableStateFlow(AddRowPreview())
    val preview: StateFlow<AddRowPreview> = _preview.asStateFlow()
    private val _full = MutableStateFlow(false)

    /** The most rows are on Home already: the last one could not be added. */
    val full: StateFlow<Boolean> = _full.asStateFlow()

    /** What is on Home already, by where its titles come from ([HomeListRow.sourceKey]). */
    val added: StateFlow<Set<String>> = store.rows.map { rows -> rows.mapTo(HashSet()) { it.sourceKey } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Discover's ready-made rows on Home, by id. */
    val savedSlices: StateFlow<Set<String>> = discover.profile.map { it.settings.savedSlices.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private var listsJob: Job? = null
    private var seriesJob: Job? = null
    private var previewJob: Job? = null
    private val changing = Mutex()

    /** Starts what a page shows the first time it opens; nothing is asked for before. */
    fun openLists() { if (listsJob == null) findLists("", now = true) }
    fun openSeries() { if (seriesJob == null) findSeries("", now = true) }
    fun openFilters() { if (previewJob == null) setFilter(HomeRowFilter()) }

    fun findLists(query: String, now: Boolean = false) {
        listsJob?.cancel()
        _publicLists.update { AddRowCards(query) }
        listsJob = viewModelScope.launch {
            if (!now) delay(TYPING_MS)
            val link = parsePublicListLink(query)
            _publicLists.fill(query, link = link != null) {
                if (link != null) listOfNotNull(lists.fromLink(query)) else lists.find(query, _site.value)
            }
        }
    }

    fun pickSite(site: PublicListSite?) {
        _site.value = site
        findLists(_publicLists.value.query, now = true)
    }

    fun findSeries(query: String, now: Boolean = false) {
        seriesJob?.cancel()
        _series.update { AddRowCards(query) }
        seriesJob = viewModelScope.launch {
            if (!now) delay(TYPING_MS)
            _series.fill(query, link = false) { lists.filmSeries(query) }
        }
    }

    private suspend fun MutableStateFlow<AddRowCards>.fill(query: String, link: Boolean, find: suspend () -> List<PublicListCard>) {
        value = try {
            val cards = find()
            AddRowCards(query, cards, loading = false, badLink = link && cards.isEmpty())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            AddRowCards(query, loading = false, failed = true)
        }
    }

    fun setFilter(filter: HomeRowFilter) {
        previewJob?.cancel()
        // The service's titles differ from country to country, so the row remembers which one it was made for.
        val wanted = filter.copy(region = if (filter.service == null) null else filter.region ?: discoverRegion().takeIf { it.length == 2 })
        _preview.update { it.copy(filter = wanted, loading = true, failed = false) }
        previewJob = viewModelScope.launch {
            delay(FILTER_MS)
            _preview.value = try {
                AddRowPreview(wanted, catalog.load(filterRow(wanted, "-")).items, loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                AddRowPreview(wanted, loading = false, failed = true)
            }
        }
    }

    fun toggle(row: HomeListRow) = change {
        val here = store.rows.first().firstOrNull { it.sourceKey == row.sourceKey }
        if (here != null) {
            store.remove(here.id)
            place.forget(homeListRowKey(here.id))
        } else {
            val kept = store.add(row)
            _full.value = kept == null && store.rows.first().size >= HOME_LIST_ROWS_MAX
            if (kept != null) place.putNew(listOf(homeListRowKey(kept.id)))
        }
    }

    fun toggleSlice(id: String) = change {
        val key = BuiltInCatalogs.homeKey(DiscoverCatalogProvider.ADDON_ID, HomeListCatalogProvider.ROW_TYPE, DiscoverCatalogProvider.CATALOG_SAVED + id)
        val here = folderSupport.isSaved(id).first()
        folderSupport.toggleSaved(id)
        if (here) place.forget(key) else place.putNew(listOf(key))
    }

    /** The posters of a list that isn't on Home yet, for its preview there. */
    suspend fun posters(row: HomeListRow): List<String> = catalog.load(row).items.mapNotNull { it.poster }

    /** The posters of one of Discover's ready-made rows, for its preview. */
    suspend fun slicePosters(id: String): List<String> = discoverRows.savedPosters(id)

    fun toggleFilter(name: String) = toggle(filterRow(_preview.value.filter, name))

    /** One change at a time, so pressing twice adds a row and takes it off again, not two. */
    private fun change(work: suspend () -> Unit) {
        viewModelScope.launch { changing.withLock { work() } }
    }

    companion object {
        fun filterRow(filter: HomeRowFilter, name: String) = HomeListRow(name = name, kind = HomeListKind.FILTER, filter = filter)
    }
}
