package com.nuvio.tv.core.homerows

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.apps.InstalledAppsRepository
import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkFeature
import com.nuvio.tv.core.phonelink.PhoneLinkPeer
import com.nuvio.tv.core.sync.HomeCatalogSettingsSyncService
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.livetv.home.HomeLiveRows
import com.nuvio.tv.ui.screens.addon.CatalogOrderViewModel
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** One of the TV's Home rows, as the phone lists it. */
@Serializable
data class TvHomeRow(val key: String, val name: String, val from: String = "", val on: Boolean = true, val canMove: Boolean = true)

@Serializable
data class TvHomeApp(val id: String, val name: String)

/** The TV's Home for the phone: its rows from top to bottom, and the Apps row's apps. */
@Serializable
data class TvHomeState(val version: Int = TV_HOME_VERSION, val rows: List<TvHomeRow> = emptyList(), val apps: List<TvHomeApp> = emptyList())

/** One change from the phone: a [row] or an [app] goes to place [to], or a row is turned [on] or off. */
@Serializable
data class TvHomeChange(val row: String? = null, val app: String? = null, val to: Int? = null, val on: Boolean? = null)

const val TV_HOME_VERSION = 1
private val tvHomeJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

internal fun TvHomeState.toBody(): JsonObject = tvHomeJson.encodeToJsonElement(this).jsonObject
internal fun TvHomeChange.toBody(): JsonObject = tvHomeJson.encodeToJsonElement(this).jsonObject
internal fun tvHomeState(body: JsonObject): TvHomeState = tvHomeJson.decodeFromJsonElement(body)

/**
 * The TV's side of arranging its Home from a phone: `home.get` answers with a [TvHomeState], `home.set` makes one
 * [TvHomeChange] and answers with how Home is after it. The order is changed by Arrange Home's own view model, so its
 * rules (pinned rows, following the add-ons' order) hold here too.
 */
@Singleton
class TvHomeFeature @Inject constructor(
    @ApplicationContext private val context: Context,
    private val addons: Provider<AddonRepository>,
    private val collections: Provider<CollectionsDataStore>,
    private val layout: Provider<LayoutPreferenceDataStore>,
    private val syncService: Provider<HomeCatalogSettingsSyncService>,
    private val serverCatalog: Provider<ServerCatalog>,
    private val liveRows: Provider<HomeLiveRows>,
    private val builtInCatalogs: Provider<BuiltInCatalogs>,
    private val installedApps: Provider<InstalledAppsRepository>
) : PhoneLinkFeature {
    override val prefix = PREFIX

    override suspend fun onMessage(type: String, body: JsonObject, from: PhoneLinkPeer): JsonObject = withContext(Dispatchers.Main) {
        val change = when (type) {
            "home.get" -> null
            "home.set" -> runCatching { tvHomeJson.decodeFromJsonElement<TvHomeChange>(body) }.getOrNull() ?: throw PhoneLinkException(PhoneLinkException.FAILED)
            else -> throw PhoneLinkException(PhoneLinkException.UNKNOWN_TYPE)
        }
        val order = CatalogOrderViewModel(
            addons.get(), collections.get(), layout.get(), syncService.get(), serverCatalog.get(), liveRows.get(), context, builtInCatalogs.get()
        )
        try {
            withTimeoutOrNull(READ_MS) { order.uiState.first { !it.isLoading } } ?: throw PhoneLinkException(PhoneLinkException.FAILED)
            if (change != null) apply(order, change)
            TvHomeState(
                rows = order.uiState.value.items.map { TvHomeRow(it.key, it.catalogName, it.addonName, !it.isDisabled, it.canMove) },
                apps = installedApps.get().homeApps.first().map { TvHomeApp(it.packageName, it.label) }
            ).toBody()
        } finally {
            order.viewModelScope.cancel()
        }
    }

    private suspend fun apply(order: CatalogOrderViewModel, change: TvHomeChange) {
        val row = change.row?.let { key -> order.uiState.value.items.firstOrNull { it.key == key } }
        val to = change.to
        if (row != null && change.on != null && change.on == row.isDisabled) {
            order.toggleCatalogEnabled(row.disableKey)
            withTimeoutOrNull(READ_MS) { order.uiState.first { state -> state.items.any { it.key == row.key && it.isDisabled != row.isDisabled } } }
        }
        if (row != null && to != null) {
            fun at() = order.uiState.value.items.indexOfFirst { it.key == row.key }
            val step = if (to > at()) 1 else -1
            order.enterMoveMode(row.key)
            while (if (step > 0) at() < to else at() > to) if (order.moveDuringDrag(row.key, step) == null) break
            val wanted = order.uiState.value.items.map { it.key }
            order.confirmMove()
            // Kept before the answer goes out, as this view model ends with it.
            withTimeoutOrNull(READ_MS) { layout.get().homeCatalogOrderKeys.first { it == wanted } }
        }
        if (change.app != null && to != null) {
            val repository = installedApps.get()
            val shown = repository.homeApps.first()
            val from = shown.indexOfFirst { it.packageName == change.app }
            if (from >= 0 && to in shown.indices) repository.move(repository.apps.first(), shown[from], to - from, skipHidden = true)
        }
    }

    companion object {
        const val PREFIX = "home"
        private const val READ_MS = 6_000L
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface TvHomeModule {
    @Binds
    @IntoSet
    fun home(feature: TvHomeFeature): PhoneLinkFeature
}
