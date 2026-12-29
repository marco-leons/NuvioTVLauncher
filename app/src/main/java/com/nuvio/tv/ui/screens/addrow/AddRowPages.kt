@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.addrow

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.R
import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.core.discover.DiscoverSliceGroup
import com.nuvio.tv.core.homerows.CollectionPack
import com.nuvio.tv.core.homerows.PublicListCard
import com.nuvio.tv.core.homerows.PublicListSite
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.home.HomeRowList
import com.nuvio.tv.livetv.home.HomeRowPickDialog
import com.nuvio.tv.livetv.home.HomeRowSection
import com.nuvio.tv.livetv.home.HomeRowsSetupViewModel
import com.nuvio.tv.livetv.home.homeRowChoices
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioGroupHeading
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.components.NuvioTabRow
import com.nuvio.tv.ui.components.TabLine
import com.nuvio.tv.ui.screens.addon.CatalogOrderItem
import com.nuvio.tv.ui.screens.addon.CatalogOrderViewModel
import com.nuvio.tv.ui.screens.addon.EditHomeViewModel
import com.nuvio.tv.ui.screens.collection.NuvioTextField
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.discover.DiscoverPickerViewModel
import com.nuvio.tv.ui.theme.NuvioTheme

private const val SUGGESTED = 8

/** A line of small tabs over a page's cards, scrolling when they don't fit. */
@Composable
private fun <T> AddRowTabs(choices: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) = TabLine {
    NuvioTabRow(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = NuvioTheme.spacing.xs), compact = true) {
        choices.forEach { (value, label) -> NuvioSubTab(label, value == selected, onClick = { onPick(value) }) }
    }
}

@Composable
private fun AddRowPageColumn(content: @Composable () -> Unit) =
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) { content() }

/** Discover's ready-made rows, a group at a time. */
@Composable
internal fun AddDiscoverRows(viewModel: AddRowViewModel, slices: DiscoverPickerViewModel) = AddRowPageColumn {
    val state by slices.state.collectAsStateWithLifecycle()
    val saved by viewModel.savedSlices.collectAsState()
    LaunchedEffect(Unit) { slices.followAppLanguage() }
    AddRowTabs(DiscoverSliceGroup.entries.map { it to stringResource(it.titleRes) }, state.group, slices::select)
    val line = stringResource(R.string.nav_discover)
    AddRowGrid {
        items(state.tiles, key = { it.id }) { tile ->
            AddRowCard(tile.title, line, listOfNotNull(tile.cover ?: tile.fallback), tile.id in saved, load = { viewModel.slicePosters(tile.id) }, onClick = { viewModel.toggleSlice(tile.id) })
        }
    }
}

@Composable
internal fun AddPublicLists(viewModel: AddRowViewModel, toPageName: () -> Unit) = AddRowPageColumn {
    LaunchedEffect(Unit) { viewModel.openLists() }
    val state by viewModel.publicLists.collectAsState()
    val site by viewModel.site.collectAsState()
    val added by viewModel.added.collectAsState()
    val search: @Composable (Modifier) -> Unit = { AddRowSearch(state.query, stringResource(R.string.add_row_search_lists), it) { text -> viewModel.findLists(text) } }
    val sites: @Composable () -> Unit = {
        AddRowTabs(
            listOf<Pair<PublicListSite?, String>>(null to stringResource(R.string.add_row_all_sites)) + PublicListSite.entries.map { it to it.label },
            site, viewModel::pickSite
        )
    }
    if (LocalRowPreview.current != null) Row(verticalAlignment = Alignment.CenterVertically) { search(Modifier.weight(1f)); sites() }
    else { search(Modifier.fillMaxWidth()); sites() }
    AddRowResults(state, onRetry = { toPageName(); viewModel.findLists(state.query, now = true) }) {
        listCards(state.cards, added, viewModel)
    }
}

/** The collections the viewer made, the packs others share, and film series. */
@Composable
internal fun AddCollections(
    viewModel: AddRowViewModel, order: CatalogOrderViewModel, edit: EditHomeViewModel, packs: CollectionPacksViewModel, toPageName: () -> Unit
) = AddRowPageColumn {
    val pictures by edit.pictures.collectAsState()
    LaunchedEffect(Unit) { viewModel.openSeries(); packs.open() }
    var openPack by rememberSaveable { mutableStateOf<CollectionPack?>(null) }
    var closed by remember { mutableStateOf<CollectionPack?>(null) }
    val card = remember { FocusRequester() }
    val grid = rememberLazyGridState()
    LaunchedEffect(openPack) { if (openPack == null && closed != null) card.requestFocusAfterFrames() }
    openPack?.let { pack ->
        AddPackCollections(pack, packs, onBack = { toPageName(); closed = pack; openPack = null })
        return@AddRowPageColumn
    }
    val packStates by packs.states.collectAsState()
    val state by viewModel.series.collectAsState()
    val added by viewModel.added.collectAsState()
    val home by order.uiState.collectAsState()
    val own = remember(home.items) { home.items.filter { it.isOwnCollection } }
    val yours = stringResource(R.string.add_row_your_collections)
    val shared = stringResource(R.string.add_row_packs)
    val series = stringResource(R.string.add_row_film_series)
    AddRowSearch(state.query, stringResource(R.string.add_row_search_series), Modifier.fillMaxWidth()) { viewModel.findSeries(it) }
    val searching = state.query.isNotBlank()
    if (searching && state.cards.isEmpty()) AddRowResults(state, onRetry = { toPageName(); viewModel.findSeries(state.query, now = true) }) {}
    else AddRowGrid(state = grid) {
        if (!searching) {
            if (own.isNotEmpty()) {
                heading(yours)
                homeItems(own, order, pictures, edit)
            }
            heading(shared)
            packCards(packStates, closed, card, onOpen = { toPageName(); openPack = it }, onRetry = packs::open)
            if (state.cards.isNotEmpty()) heading(series)
        }
        listCards(state.cards, added, viewModel)
    }
}

/** The catalogs of the viewer's add-ons: on Home, or left off it. */
@Composable
internal fun AddAddonRows(order: CatalogOrderViewModel, edit: EditHomeViewModel) {
    val pictures by edit.pictures.collectAsState()
    val home by order.uiState.collectAsState()
    val byAddon = remember(home.items) { home.items.filter { it.isAddonCatalog }.groupBy { it.addonName } }
    when {
        home.isLoading -> AddRowLoading()
        byAddon.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { NuvioMessage(null, stringResource(R.string.add_row_no_addons)) }
        else -> AddRowGrid {
            byAddon.forEach { (addon, items) ->
                heading(addon)
                homeItems(items, order, pictures, edit)
            }
        }
    }
}

/** What isn't on Home now of the rows it came with, and a few to start with. */
@Composable
internal fun AddForYou(viewModel: AddRowViewModel, slices: DiscoverPickerViewModel, order: CatalogOrderViewModel, edit: EditHomeViewModel) {
    LaunchedEffect(Unit) { viewModel.openLists(); slices.followAppLanguage() }
    val pictures by edit.pictures.collectAsState()
    val home by order.uiState.collectAsState()
    val off = remember(home.items) { home.items.filter { it.isDisabled && !it.isAddonCatalog && !it.isOwnCollection } }
    val tiles by slices.state.collectAsStateWithLifecycle()
    val saved by viewModel.savedSlices.collectAsState()
    val lists by viewModel.publicLists.collectAsState()
    val added by viewModel.added.collectAsState()
    val notHere = stringResource(R.string.edit_home_not_on_home)
    val suggestions = stringResource(R.string.edit_home_suggestions)
    val discover = stringResource(R.string.nav_discover)
    AddRowGrid {
        if (off.isNotEmpty()) {
            heading(notHere)
            homeItems(off, order, pictures, edit)
            heading(suggestions)
        }
        items(tiles.tiles.take(SUGGESTED), key = { it.id }) { tile ->
            AddRowCard(
                tile.title, discover, listOfNotNull(tile.cover ?: tile.fallback), tile.id in saved,
                load = { viewModel.slicePosters(tile.id) }, onClick = { viewModel.toggleSlice(tile.id) }
            )
        }
        if (lists.query.isBlank()) listCards(lists.cards.take(SUGGESTED), added, viewModel)
    }
}

/** The app's own rows, whose last steps open over the page. */
@Composable
internal fun AddOwnRows(section: HomeRowSection, viewModel: HomeRowsSetupViewModel) {
    val favorites by viewModel.favoritesCount.collectAsStateWithLifecycle()
    var list by remember { mutableStateOf<HomeRowList?>(null) }
    var row by remember { mutableStateOf<HomeLiveRow?>(null) }
    if (list != null || row != null) HomeRowPickDialog(list, row, viewModel, onDismiss = { list = null; row = null })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(NuvioTheme.spacing.sm)) {
        homeRowChoices(section, favorites, onAdd = { row = it }, onOpen = { list = it })
    }
}

@Composable
private fun AddRowSearch(query: String, hint: String, modifier: Modifier, onQuery: (String) -> Unit) =
    NuvioTextField(query, onQuery, modifier.padding(horizontal = NuvioTheme.spacing.xs), placeholder = hint)

@Composable
private fun AddRowResults(state: AddRowCards, onRetry: () -> Unit, cards: LazyGridScope.() -> Unit) = when {
    state.loading -> AddRowLoading()
    state.cards.isEmpty() -> AddRowNothing(state, onRetry)
    else -> AddRowGrid(content = cards)
}

private fun LazyGridScope.listCards(cards: List<PublicListCard>, added: Set<String>, viewModel: AddRowViewModel) =
    items(cards, key = { it.row.sourceKey }) { card ->
        AddRowCard(card.row.name, card.line, card.pictures, card.row.sourceKey in added, load = { viewModel.posters(card.row) }, onClick = { viewModel.toggle(card.row) })
    }

private fun LazyGridScope.homeItems(items: List<CatalogOrderItem>, order: CatalogOrderViewModel, pictures: Map<String, List<String>>, edit: EditHomeViewModel) =
    items(items, key = { "home:" + it.key }) { item ->
        LaunchedEffect(item.key) { edit.wantPictures(item) }
        AddRowCard(item.catalogName, item.addonName, pictures[item.key].orEmpty(), !item.isDisabled, onClick = { order.toggleCatalogEnabled(item.disableKey) })
    }

/** Over the cards of a page. In the picker under Home they are one line, and each card says itself what it is. */
private fun LazyGridScope.heading(text: String) = item(key = "h:$text", span = { GridItemSpan(maxLineSpan) }) {
    if (LocalRowPreview.current == null) NuvioGroupHeading(text)
}

/** An add-on's catalog, not one of the rows the app makes itself. */
private val CatalogOrderItem.isAddonCatalog: Boolean get() = addonId.isNotEmpty() && !BuiltInCatalogs.isBuiltInKey(key)

private val CatalogOrderItem.isOwnCollection: Boolean
    get() = key.startsWith("collection_") && key != com.nuvio.tv.core.apps.INSTALLED_APPS_CATALOG_KEY && !BuiltInCatalogs.isBuiltInKey(key)
