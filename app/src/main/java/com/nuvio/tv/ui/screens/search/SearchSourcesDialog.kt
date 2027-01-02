package com.nuvio.tv.ui.screens.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.data.local.SearchHiddenDataStore
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.util.formatAddonTypeLabel
import com.nuvio.tv.ui.util.tryRequestFocus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The searchable addons, and which of them (or of their catalogs) are hidden from search. */
internal data class SearchSourcesState(val sources: List<SearchSource>, val hidden: Set<String>)

@HiltViewModel
internal class SearchSourcesViewModel @Inject constructor(
    addonRepository: AddonRepository,
    serverCatalog: ServerCatalog,
    private val store: SearchHiddenDataStore
) : ViewModel() {
    /** Null until the addons are read. */
    val state: StateFlow<SearchSourcesState?> = combine(
        addonRepository.getInstalledAddons(), serverCatalog.searchAddons, store.hidden
    ) { addons, servers, hidden ->
        SearchSourcesState(searchSources(addons.enabledAddons() + servers), hidden)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The kinds of titles search leaves out. */
    val hiddenTypes: StateFlow<Set<SearchType>> = store.hidden.map { hidden -> SearchType.entries.filter { it.key in hidden }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun toggle(type: SearchType) = change { if (type.key in it) it - type.key else it + type.key }

    fun toggle(source: SearchSource) = change { source.toggled(it) }

    fun toggle(source: SearchSource, catalog: CatalogDescriptor) = change { source.toggled(it, catalog) }

    private fun change(change: (Set<String>) -> Set<String>) {
        viewModelScope.launch { store.update(change) }
    }
}

/** Addons in Search: OK on an addon switches it, or opens its catalogs when search shows more than one. */
@Composable
internal fun SearchSourcesDialog(onDismiss: () -> Unit, viewModel: SearchSourcesViewModel = hiltViewModel()) {
    var openKey by remember { mutableStateOf<String?>(null) }
    val loaded by viewModel.state.collectAsStateWithLifecycle()
    val state = loaded ?: return
    SearchSourcesMenu(state, onDismiss) { source -> if (source.catalogs.size == 1) viewModel.toggle(source) else openKey = source.key }
    state.sources.firstOrNull { it.key == openKey }?.let { source ->
        SearchSourceMenu(
            source, state.hidden,
            onDismiss = { openKey = null },
            onToggle = { viewModel.toggle(source) },
            onToggleCatalog = { viewModel.toggle(source, it) }
        )
    }
}

@Composable
internal fun SearchSourcesMenu(state: SearchSourcesState, onDismiss: () -> Unit, onPick: (SearchSource) -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(state.sources.isEmpty()) { first.tryRequestFocus() }
    NuvioMenuDialog(
        title = stringResource(R.string.search_sources_title),
        subtitle = stringResource(if (state.sources.isEmpty()) R.string.search_error_no_catalogs else R.string.search_sources_desc),
        onDismiss = onDismiss,
        suppressFirstKeyUp = false
    ) {
        state.sources.forEachIndexed { i, source ->
            val shown = source.shown(state.hidden).size
            NuvioMenuRow(
                label = source.addon.displayName,
                value = if (shown == 0 || shown == source.catalogs.size) onOff(shown > 0)
                else stringResource(R.string.search_sources_some, shown, source.catalogs.size),
                onClick = { onPick(source) },
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier
            )
        }
    }
}

@Composable
internal fun SearchSourceMenu(
    source: SearchSource,
    hidden: Set<String>,
    onDismiss: () -> Unit,
    onToggle: () -> Unit,
    onToggleCatalog: (CatalogDescriptor) -> Unit
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.tryRequestFocus() }
    val shown = source.shown(hidden)
    NuvioMenuDialog(title = source.addon.displayName, onDismiss = onDismiss, suppressFirstKeyUp = false) {
        NuvioMenuRow(
            stringResource(R.string.search_sources_show_addon), value = onOff(shown.isNotEmpty()),
            onClick = onToggle, modifier = Modifier.focusRequester(first)
        )
        source.catalogs.forEach { catalog ->
            NuvioMenuRow(
                label = "${catalog.name} · ${formatAddonTypeLabel(catalog.apiType)}",
                value = onOff(catalog in shown),
                // With the whole addon off there is nothing to pick from.
                enabled = source.key !in hidden,
                onClick = { onToggleCatalog(catalog) }
            )
        }
    }
}

@Composable
private fun onOff(on: Boolean): String = stringResource(if (on) R.string.launcher_settings_on else R.string.launcher_settings_off)
