package com.nuvio.tv.ui.screens.homestart

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.apps.InstalledAppsRepository
import com.nuvio.tv.core.discover.DiscoverCatalogProvider
import com.nuvio.tv.core.discover.DiscoverSlices
import com.nuvio.tv.core.discover.discoverRegion
import com.nuvio.tv.core.homerows.HomeListCatalogProvider
import com.nuvio.tv.core.homerows.HomeListKind
import com.nuvio.tv.core.homerows.HomeListRow
import com.nuvio.tv.core.homerows.HomeStart
import com.nuvio.tv.core.homerows.HomeStartAsk
import com.nuvio.tv.core.homerows.StarterHome
import com.nuvio.tv.core.homerows.StarterLike
import com.nuvio.tv.core.homerows.StarterRow
import com.nuvio.tv.core.homerows.starterRows
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.screens.addon.EditHomeStart
import com.nuvio.tv.ui.screens.addon.ROW_PICTURES
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class HomeStartPage { PICK, LIKES, TASTE, READY }

/** What was picked so far. */
internal data class HomeStartState(
    val page: HomeStartPage = HomeStartPage.PICK,
    /** The ready-made Home shown; null for Choose What You Like. */
    val home: StarterHome? = null,
    val likes: Set<StarterLike> = setOf(StarterLike.FILMS_SERIES),
    val genres: Set<String> = emptySet(),
    val services: List<Pair<Int, String>> = emptyList(),
    /** It is being put on the profile. */
    val busy: Boolean = false
) {
    fun rows(region: String?): List<StarterRow> = home?.rows ?: starterRows(likes, genres, services, region)
}

/** The page a new profile picks its Home on. */
@HiltViewModel
internal class HomeStartViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ask: HomeStartAsk,
    private val start: HomeStart,
    private val profileManager: ProfileManager,
    private val discoverRows: DiscoverCatalogProvider,
    private val listRows: HomeListCatalogProvider,
    apps: InstalledAppsRepository
) : ViewModel() {
    private val _state = MutableStateFlow(HomeStartState())
    val state: StateFlow<HomeStartState> = _state.asStateFlow()

    /** False until it is known that the profile has no Home yet: one from its account may have come in meanwhile. */
    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open.asStateFlow()

    val region: String? = discoverRegion().takeIf { it.length == 2 }

    /** The profiles whose Home can be copied. */
    val others: StateFlow<List<UserProfile>> = profileManager.profiles.map { all -> all.filter { it.id != profileManager.activeProfileId.value } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val appNames: StateFlow<List<String>> = apps.homeApps.map { all -> all.map { it.label } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _pictures = MutableStateFlow<Map<StarterRow, List<String>>>(emptyMap())
    val pictures: StateFlow<Map<StarterRow, List<String>>> = _pictures.asStateFlow()
    private val asked = HashSet<StarterRow>()

    init {
        viewModelScope.launch { if (start.hasHome()) done() else _open.value = true }
    }

    fun change(transform: (HomeStartState) -> HomeStartState) = _state.update(transform)

    fun name(row: StarterRow): String {
        val texts = context.withAppLocale()
        return when (row) {
            is StarterRow.Fixed -> texts.getString(row.name)
            is StarterRow.Live -> texts.getString(row.name)
            is StarterRow.Filter -> if (row.arg == null) texts.getString(row.name) else texts.getString(row.name, row.arg)
            is StarterRow.Slice -> DiscoverSlices.byId(row.id)?.title { res, args -> texts.getString(res, *args) }.orEmpty()
        }
    }

    /** Loads a row's posters once, when it is first shown. */
    fun want(row: StarterRow) {
        if (row is StarterRow.Fixed || row is StarterRow.Live || !asked.add(row)) return
        viewModelScope.launch {
            val found = try {
                if (row is StarterRow.Filter) listRows.load(HomeListRow(name = "-", kind = HomeListKind.FILTER, filter = row.filter)).items.mapNotNull { it.poster }
                else discoverRows.savedPosters((row as StarterRow.Slice).id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                asked -= row
                return@launch
            }
            _pictures.update { it + (row to found.take(ROW_PICTURES)) }
        }
    }

    /** Puts the picked Home on the profile; [now] are the rows it has, by their key and the key that switches them off. */
    fun use(now: List<Pair<String, String>>, editFirst: Boolean) = finish(editFirst) {
        val rows = _state.value.rows(region)
        if (rows.isNotEmpty()) start.use(rows, ::name, now)
    }

    fun copy(from: UserProfile) = finish(editFirst = false) { start.copy(from.id) }

    private fun finish(editFirst: Boolean, work: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            withContext(NonCancellable) { work() }
            if (editFirst) EditHomeStart.openFirst = true
            done()
        }
    }

    private fun done() = ask.set(profileManager.activeProfileId.value, ask = false)
}
