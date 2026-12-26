package com.nuvio.tv.ui.screens.appstore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.apps.InstalledAppsRepository
import com.nuvio.tv.core.appstore.AppStore
import com.nuvio.tv.core.appstore.InstalledPackage
import com.nuvio.tv.core.appstore.StoreApp
import com.nuvio.tv.core.appstore.StoreFile
import com.nuvio.tv.core.appstore.StoreKind
import com.nuvio.tv.core.appstore.StoreUpdate
import com.nuvio.tv.core.appstore.StoreWork
import com.nuvio.tv.core.appstore.search
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The filters over the apps. Every one but [PHONE] shows TV apps only. */
internal enum class StoreFilter(val kind: StoreKind? = null) {
    ALL, OPEN, VIDEO(StoreKind.VIDEO), MUSIC(StoreKind.MUSIC), SPORT(StoreKind.SPORT), NEWS(StoreKind.NEWS),
    GAME(StoreKind.GAME), VPN(StoreKind.VPN), TOOL(StoreKind.TOOL), OTHER(StoreKind.OTHER), PHONE;

    fun has(app: StoreApp): Boolean = when (this) {
        ALL -> app.tv
        OPEN -> app.tv && app.open
        PHONE -> !app.tv
        else -> app.tv && app.kind == kind
    }
}

/** The app whose pop-up is open. [file] is what its button installs; null while [looking], or when there is none. */
internal data class StoreDetails(val app: StoreApp, val description: String? = null, val file: StoreFile? = null, val looking: Boolean = true)

/** What the App Store's page shows. */
internal data class AppStoreState(
    val query: String = "",
    val filter: StoreFilter = StoreFilter.ALL,
    /** What the search or the filter finds; null until the list was read. */
    val apps: List<StoreApp>? = null,
    /** The apps on this TV, by [StoreApp.id]. */
    val installed: Map<String, InstalledPackage> = emptyMap(),
    val updates: List<StoreUpdate> = emptyList(),
    /** On this TV from Google Play, which updates them. */
    val fromPlay: List<StoreApp> = emptyList(),
    val work: Map<String, StoreWork> = emptyMap(),
    val refreshing: Boolean = false,
    val unreachable: List<String> = emptyList(),
    val details: StoreDetails? = null
)

@HiltViewModel
class AppStoreViewModel @Inject constructor(private val store: AppStore, private val installedApps: InstalledAppsRepository) : ViewModel() {
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(StoreFilter.ALL)
    private val details = MutableStateFlow<StoreDetails?>(null)
    private var looking: Job? = null

    private val shown = combine(store.apps, query, filter) { apps, wanted, filter ->
        when {
            apps.isEmpty() -> null
            wanted.isNotBlank() -> apps.search(wanted)
            else -> apps.filter(filter::has)
        }
    }
    private val here = combine(store.apps, store.installed, store.updates) { apps, installed, updates ->
        val known = if (installed.isEmpty()) emptyList() else apps.mapNotNull { app -> store.installed(app, installed)?.let { app to it } }
        Triple(known.associate { (app, one) -> app.id to one }, updates.orEmpty(), known.filter { (app, one) -> app.play && one.fromPlay }.map { it.first })
    }
    private val status = combine(store.work, store.refreshing, store.unreachable, details) { work, refreshing, unreachable, details ->
        AppStoreState(work = work, refreshing = refreshing, unreachable = unreachable, details = details)
    }

    internal val state: StateFlow<AppStoreState> = combine(query, filter, shown, here, status) { query, filter, apps, (installed, updates, fromPlay), status ->
        status.copy(query = query, filter = filter, apps = apps, installed = installed, updates = updates, fromPlay = fromPlay)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppStoreState())

    init {
        // Installed, updated or removed while its pop-up is open: its buttons change with it.
        viewModelScope.launch { store.installed.drop(1).collect { details.value?.let { show(it.app) } } }
    }

    fun open() = store.open()
    fun refresh() = store.open(now = true)
    /** Back on the page: an app may have been removed or updated outside it. */
    fun lookAgain() { viewModelScope.launch { store.lookAtInstalled() } }

    internal fun search(text: String) { query.value = text }
    internal fun pick(one: StoreFilter) { filter.value = one }

    internal fun show(app: StoreApp) {
        looking?.cancel()
        details.update { old -> old?.takeIf { it.app.id == app.id }?.copy(looking = true) ?: StoreDetails(app) }
        looking = viewModelScope.launch {
            val text = store.description(app)
            details.update { it?.copy(description = text) }
            val file = store.fileFor(app)
            details.update { it?.copy(file = file, looking = false) }
        }
    }

    internal fun close() {
        looking?.cancel()
        details.value?.let { store.clearProblem(it.app) }
        details.value = null
    }

    internal fun mayInstall(): Boolean = store.mayInstall()
    internal fun askToInstall(): Boolean = store.askToInstall()
    internal fun install(app: StoreApp, file: StoreFile) = store.install(app, file)
    internal fun updateAll() = store.installAll(state.value.updates.map { it.app to it.file })
    internal fun launch(installed: InstalledPackage) { installedApps.launch(installed.packageName) }
    internal fun openInPlay(app: StoreApp): Boolean = store.openInPlay(state.value.installed[app.id]?.packageName ?: app.id)
    internal fun searchInPlay(): Boolean = store.searchInPlay(query.value.trim())
}
