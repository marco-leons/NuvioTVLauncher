package com.nuvio.tv.core.setupshare

import android.content.Context
import com.nuvio.tv.core.apps.AppFolder
import com.nuvio.tv.core.apps.AppsArrangement
import com.nuvio.tv.core.apps.INSTALLED_APPS_CATALOG_KEY
import com.nuvio.tv.core.apps.InstalledAppsRepository
import com.nuvio.tv.core.apps.addArrangement
import com.nuvio.tv.core.apps.arrangementToShare
import com.nuvio.tv.core.apps.restore
import com.nuvio.tv.core.apps.snapshot
import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.core.discover.DiscoverCatalogProvider
import com.nuvio.tv.core.discover.DiscoverSlices
import com.nuvio.tv.core.homerows.HomeListCatalogProvider
import com.nuvio.tv.core.homerows.HomeListRowsStore
import com.nuvio.tv.core.homerows.homeListRowKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.CollectionSyncService
import com.nuvio.tv.core.sync.HomeCatalogSettingsSyncService
import com.nuvio.tv.core.sync.homeCatalogKey
import com.nuvio.tv.core.sync.homeCollectionKey
import com.nuvio.tv.core.sync.isHomeCatalogDisabled
import com.nuvio.tv.core.sync.shouldShowOnHomeForSync
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.DiscoverStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.ThemeDataStore
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.home.HomeLiveRows
import com.nuvio.tv.livetv.sync.LauncherSettingsSync
import com.nuvio.tv.settings.sharing.SharingCatalog
import com.nuvio.tv.settings.sharing.SharingField
import com.nuvio.tv.settings.sharing.SharingNative
import com.nuvio.tv.settings.sharing.SharingPolicy
import com.nuvio.tv.settings.sharing.SharingScope
import com.nuvio.tv.settings.sharing.SharingTransactions
import com.nuvio.tv.settings.sharing.SharingValue
import com.nuvio.tv.ui.theme.MyTheme
import com.nuvio.tv.ui.theme.ThemeFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Reads the open profile's setup for a code, loads one into it, and puts the old setup back. */
@Singleton
internal class SetupShareStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profiles: ProfileManager,
    private val native: SharingNative,
    private val themes: ThemeDataStore,
    private val layout: LayoutPreferenceDataStore,
    private val collections: CollectionsDataStore,
    private val addons: AddonRepository,
    private val builtIn: BuiltInCatalogs,
    private val discover: DiscoverStore,
    private val liveRows: HomeLiveRows,
    private val listRows: HomeListRowsStore,
    private val apps: InstalledAppsRepository,
    private val homeSync: HomeCatalogSettingsSyncService,
    private val collectionSync: CollectionSyncService
) {
    /** What loading changed, to undo it. It holds this TV's own order and hidden apps, so it never leaves the device. */
    @Serializable
    private data class Before(
        val settings: Map<String, JsonElement?> = emptyMap(),
        val launcher: Map<String, JsonElement?> = emptyMap(),
        val order: List<String>? = null,
        val disabled: List<String> = emptyList(),
        val titles: Map<String, String> = emptyMap(),
        val collections: List<String> = emptyList(),
        val live: List<String> = emptyList(),
        val lists: List<String> = emptyList(),
        val slices: List<String> = emptyList(),
        val theme: String? = null,
        val apps: SharedApps? = null
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val profileId get() = profiles.activeProfileId.value
    private fun undoFile(profile: Int) = File(context.filesDir, "setup_share_before_p$profile.json")

    fun canUndo(): Boolean = undoFile(profileId).exists()

    /** This profile shows the main profile's Home rows, so rows can't be loaded into it. */
    fun followsMainRows(): Boolean = profiles.profiles.value.find { it.id == profileId }?.let { !it.isPrimary && it.usesPrimaryAddons } == true

    // ------------------------------------------------------------------ making a code

    suspend fun collect(): SharedSetup = withContext(Dispatchers.IO) {
        val saved = readSettings()
        val skins = themes.skins.first()
        val added = listOf(skins.first, skins.second).filterIsInstance<MyTheme>().firstOrNull()
        val settings = (saved.mapNotNull { (key, value) -> plain(value)?.let { key to it } } +
            readLauncher().mapNotNull { (key, value) -> value?.let { key to it } }).toMap()
        val own = json.parseToJsonElement(collections.exportToJson(collections.getCurrentCollections())) as JsonArray
        SetupShareFilter.clean(
            SharedSetup(
                settings = settings,
                addedTheme = added?.let { ThemeFile.toJson(it.theme) },
                rows = collectRows(),
                collections = own,
                apps = apps.arrangementToShare().let { a -> SharedApps(a.order, a.folders.map { SharedFolder(it.id, it.name, it.apps) }) }
            )
        )
    }

    private suspend fun collectRows(): List<SharedRow> {
        val disabled = layout.disabledHomeCatalogKeys.first().toSet()
        val titles = layout.customCatalogTitles.first()
        val found = LinkedHashMap<String, SharedRow>()
        for (addon in addons.getInstalledAddons().first().enabledAddons() + builtIn.addons.first()) {
            for (catalog in addon.catalogs) {
                if (!catalog.shouldShowOnHomeForSync()) continue
                val key = homeCatalogKey(addon.id, catalog.apiType, catalog.id)
                val off = isHomeCatalogDisabled(disabled, addon.id, addon.baseUrl, catalog.apiType, catalog.id, catalog.name)
                val row = when {
                    addon.id == HomeListCatalogProvider.ADDON_ID -> {
                        val list = listRows.row(catalog.id) ?: continue
                        SharedRow(SharedRowKind.LIST, "", listOf(list.name, list.owner).filter(String::isNotBlank).joinToString(" · "), data = listRows.exportRow(catalog.id) ?: continue)
                    }
                    addon.id == DiscoverCatalogProvider.ADDON_ID && catalog.id.startsWith(DiscoverCatalogProvider.CATALOG_SAVED) -> {
                        // Rows made from someone's own answers have an id that isn't in the ready-made list.
                        val slice = catalog.id.removePrefix(DiscoverCatalogProvider.CATALOG_SAVED)
                        if (DiscoverSlices.all.none { it.id == slice }) continue
                        SharedRow(SharedRowKind.DISCOVER, slice, catalog.name)
                    }
                    // Its other rows are named after what was watched: only that they are there is shared.
                    addon.id == DiscoverCatalogProvider.ADDON_ID -> SharedRow(SharedRowKind.KEY, key, addon.name)
                    addon.id.startsWith(BuiltInCatalogs.ADDON_ID_PREFIX) -> continue
                    else -> SharedRow(SharedRowKind.KEY, key, catalog.name, addon = addon.name)
                }
                found.putIfAbsent(key, row.copy(off = off))
            }
        }
        for (c in collections.getCurrentCollections()) found[homeCollectionKey(c.id)] = SharedRow(SharedRowKind.COLLECTION, c.id, c.title)
        for (c in builtIn.collections.first()) homeCollectionKey(c.id).let { found[it] = SharedRow(SharedRowKind.KEY, it, c.title) }
        found[INSTALLED_APPS_CATALOG_KEY] = SharedRow(SharedRowKind.KEY, INSTALLED_APPS_CATALOG_KEY)
        val names = liveRows.names.value
        for (r in liveRows.rows.first()) {
            if (r.kind !in SetupShareFilter.LIVE_KINDS || !SetupShareFilter.isPublicLiveSource(r.kind, r.source)) continue
            found[r.key] = SharedRow(SharedRowKind.LIVE, r.kind, names[r.id].orEmpty(), title = r.title, data = r.source)
        }
        val order = builtIn.withDefaultFirst(layout.homeCatalogOrderKeys.first())
        return (order + found.keys).distinct().mapNotNull { key ->
            found[key]?.let { row -> row.copy(title = titles[key] ?: row.title, off = row.off || key in disabled) }
        }
    }

    // ------------------------------------------------------------------ loading one

    /** The add-ons [setup]'s rows need and this profile doesn't have, by name. */
    suspend fun missingAddons(setup: SharedSetup): List<String> = withContext(Dispatchers.IO) {
        val here = addons.getInstalledAddons().first().enabledAddons()
            .flatMap { addon -> addon.catalogs.map { homeCatalogKey(addon.id, it.apiType, it.id) } }.toSet()
        setup.rows.filter { it.kind == SharedRowKind.KEY && it.addon.isNotBlank() && !it.off && it.id !in here }.map { it.addon }.distinct()
    }

    /** Loads [setup], already cut to the parts that were chosen, into the open profile. What the profile has stays, under the new rows. */
    suspend fun apply(setup: SharedSetup) = withContext(Dispatchers.IO) {
        val profile = profileId
        val withRows = setup.rows.isNotEmpty() && !followsMainRows()
        var before = Before(
            settings = readSettings().filterKeys { it in setup.settings || (setup.addedTheme != null && it in SKINS) },
            launcher = readLauncher().filterKeys { it in setup.settings },
            apps = setup.apps?.let { apps.snapshot().let { a -> SharedApps(a.order, a.folders.map { f -> SharedFolder(f.id, f.name, f.apps) }) } }
        )
        if (withRows) before = before.copy(
            order = layout.homeCatalogOrderKeys.first(),
            disabled = layout.disabledHomeCatalogKeys.first(),
            titles = layout.customCatalogTitles.first()
        )
        fun keep(next: Before) {
            check(profileId == profile) { "The profile changed." }
            before = next
            undoFile(profile).writeText(json.encodeToString(Before.serializer(), next))
        }
        keep(before)
        val transaction = SharingTransactions.begin()
        try {
            val settings = setup.settings.toMutableMap()
            setup.addedTheme?.let { file ->
                val theme = ThemeFile.read(file.toString())?.theme
                val had = themes.myThemes.first().map { it.id }.toSet()
                val added = theme?.let { themes.addTheme(it) }
                if (added != null && added.id !in had) keep(before.copy(theme = added.id))
                for (key in SKINS) if (settings[key]?.content?.startsWith(MyTheme.PREFIX) == true) {
                    if (added != null) settings[key] = JsonPrimitive(added.key) else settings.remove(key)
                }
            }
            // An added theme's id means nothing without the theme.
            if (setup.addedTheme == null) SKINS.forEach { if (settings[it]?.content?.startsWith(MyTheme.PREFIX) == true) settings.remove(it) }
            writeSettings(profile, settings.filterKeys { fieldOf(it) != null }.mapValues { typed(it.value) })
            writeLauncher(settings.filterKeys { launcherFile(it) != null })
            val newIds = addCollections(setup.collections) { keep(before.copy(collections = before.collections + it)) }
            if (withRows) addRows(setup.rows, newIds) { keep(it(before)) }
            setup.apps?.let { a -> apps.addArrangement(AppsArrangement(a.order, a.folders.map { AppFolder(it.id, it.name, it.apps) })) }
        } finally {
            SharingTransactions.finish(transaction)
            SharingPolicy.changed()
        }
        homeSync.triggerPush()
        if (setup.collections.isNotEmpty()) collectionSync.triggerPush()
    }

    /** Adds the collections under new ids and returns those by the ids in the code. */
    private suspend fun addCollections(shared: JsonArray, added: (List<String>) -> Unit): Map<String, String> {
        val ids = LinkedHashMap<String, String>()
        val renamed = JsonArray(shared.map { element ->
            val c = element as JsonObject
            val id = collections.generateId().also { ids[c.getValue("id").jsonPrimitive.content] = it }
            JsonObject(c + ("id" to JsonPrimitive(id)))
        })
        val read = collections.importFromJson(renamed.toString())
        if (read.isEmpty()) return emptyMap()
        added(read.map { it.id })
        collections.setCollections(collections.getCurrentCollections() + read)
        return ids
    }

    private suspend fun addRows(rows: List<SharedRow>, collectionIds: Map<String, String>, keep: ((Before) -> Before) -> Unit) {
        val keys = ArrayList<Pair<String, SharedRow>>()
        for (row in rows) {
            val key: String? = when (row.kind) {
                SharedRowKind.KEY -> row.id
                SharedRowKind.COLLECTION -> collectionIds[row.id]?.let(::homeCollectionKey)
                SharedRowKind.DISCOVER -> row.id.takeIf { id -> DiscoverSlices.all.any { it.id == id } }?.let { id ->
                    if (id !in discover.profile.first().settings.savedSlices) {
                        keep { it.copy(slices = it.slices + id) }
                        discover.update { s -> s.copy(savedSlices = s.savedSlices + id) }
                    }
                    homeCatalogKey(DiscoverCatalogProvider.ADDON_ID, DISCOVER_ROW_TYPE, DiscoverCatalogProvider.CATALOG_SAVED + id)
                }
                SharedRowKind.LIVE -> (liveRows.rows.first().firstOrNull { it.kind == row.id && it.source == row.data } ?: newLiveRow(row)?.also { new ->
                    keep { it.copy(live = it.live + new.id) }
                    liveRows.add(new)
                })?.key
                SharedRowKind.LIST -> {
                    val had = listRows.rows.first().map { homeListRowKey(it.id) }.toSet()
                    listRows.importRow(row.data)?.also { new -> if (new !in had) keep { it.copy(lists = it.lists + new) } }
                }
            }
            if (key != null) keys += key to row
        }
        val new = keys.map { it.first }.toSet()
        layout.setHomeCatalogOrderKeys(new.toList() + layout.homeCatalogOrderKeys.first().filterNot { it in new })
        layout.setDisabledHomeCatalogKeys(layout.disabledHomeCatalogKeys.first().filterNot { it in new } + keys.filter { it.second.off }.map { it.first })
        layout.setCustomCatalogTitles(
            layout.customCatalogTitles.first() + keys.filter { (_, row) -> row.title.isNotBlank() && row.kind != SharedRowKind.LIVE }.associate { it.first to it.second.title }
        )
    }

    private fun newLiveRow(row: SharedRow): HomeLiveRow? = when (row.id) {
        HomeLiveRow.KIND_CHANNELS -> HomeLiveRow.channels(row.data)
        HomeLiveRow.KIND_SPORTS -> HomeLiveRow.sports(row.data)
        HomeLiveRow.KIND_DOWNLOADS -> HomeLiveRow.downloads()
        HomeLiveRow.KIND_RECORDINGS -> HomeLiveRow.recordings()
        else -> null
    }?.copy(title = row.title)

    /** Puts back what the last [apply] changed. */
    suspend fun undo() = withContext(Dispatchers.IO) {
        val profile = profileId
        val file = undoFile(profile)
        val before = json.decodeFromString(Before.serializer(), file.readText())
        val transaction = SharingTransactions.begin()
        try {
            writeSettings(profile, before.settings)
            writeLauncher(before.launcher.mapValues { it.value as? JsonPrimitive })
            before.theme?.let { id -> themes.myThemes.first().firstOrNull { it.id == id }?.let { themes.removeTheme(it) } }
            if (before.order != null) {
                layout.setHomeCatalogOrderKeys(before.order)
                layout.setDisabledHomeCatalogKeys(before.disabled)
                layout.setCustomCatalogTitles(before.titles)
            }
            before.collections.forEach { collections.removeCollection(it) }
            before.live.forEach { liveRows.remove(it) }
            listRows.rows.first().filter { homeListRowKey(it.id) in before.lists }.forEach { listRows.remove(it.id) }
            if (before.slices.isNotEmpty()) discover.update { s -> s.copy(savedSlices = s.savedSlices - before.slices.toSet()) }
            before.apps?.let { a -> apps.restore(AppsArrangement(a.order, a.folders.map { AppFolder(it.id, it.name, it.apps) })) }
        } finally {
            SharingTransactions.finish(transaction)
            SharingPolicy.changed()
        }
        file.delete()
        homeSync.triggerPush()
        if (before.collections.isNotEmpty()) collectionSync.triggerPush()
    }

    // ------------------------------------------------------------------ settings

    private fun fieldOf(key: String): SharingField? = fields[key]

    private val fields: Map<String, SharingField> by lazy {
        SharingCatalog.fields.filter { it.owner.startsWith("profile:") }.associateBy { it.owner.removePrefix("profile:") + "/" + it.key }
            .filterKeys { it in SetupShareFilter.THEME || it in SetupShareFilter.LOOK }
    }

    private fun launcherFile(key: String) = key.substringBefore('/').takeIf { it in SetupShareFilter.LAUNCHER_FILES }

    /** Every setting that can be shared, as stored; null for one still on its default. */
    private suspend fun readSettings(): Map<String, JsonElement?> {
        val values = native.read(profileId, fields.values.toList())
        return fields.mapValues { values[it.value.id] }
    }

    private suspend fun writeSettings(profile: Int, values: Map<String, JsonElement?>) {
        val chosen = values.mapNotNull { (key, value) -> fieldOf(key)?.let { it to value } }
        val ids = chosen.mapNotNull { (field, value) -> value?.let { field.id to it } }.toMap()
        // A setting that is the same for all profiles is kept in one shared place.
        chosen.map { it.first }.groupBy { SharingPolicy.current.scope(it, profile) == SharingScope.ALL_PROFILES }
            .forEach { (shared, group) -> native.write(profile, group, ids, shared = shared) }
    }

    private fun readLauncher(): Map<String, JsonPrimitive?> =
        SetupShareFilter.LOOK.keys.filter { launcherFile(it) != null }.associateWith { key ->
            when (val value = context.getSharedPreferences(key.substringBefore('/'), Context.MODE_PRIVATE).all[key.substringAfter('/')]) {
                is Boolean -> JsonPrimitive(value)
                is String -> JsonPrimitive(value)
                else -> null
            }
        }

    private fun writeLauncher(values: Map<String, JsonPrimitive?>) {
        if (values.isEmpty()) return
        values.entries.groupBy { it.key.substringBefore('/') }.forEach { (file, entries) ->
            val edit = context.getSharedPreferences(file, Context.MODE_PRIVATE).edit()
            for ((key, value) in entries) {
                val name = key.substringAfter('/')
                when {
                    value == null -> edit.remove(name)
                    value.isString -> edit.putString(name, value.content)
                    else -> edit.putBoolean(name, value.boolean)
                }
            }
            edit.commit()
        }
        LauncherSettingsSync.reloadStores(context)
    }

    private fun plain(stored: JsonElement?): JsonPrimitive? = ((stored as? JsonObject)?.get("v") as? JsonPrimitive)?.takeIf { it.contentOrNull != null }

    private fun typed(value: JsonPrimitive): JsonElement = SharingValue.encode(
        when {
            value.isString -> value.content
            value.content == "true" || value.content == "false" -> value.boolean
            else -> value.int
        }
    )

    private companion object {
        val SKINS = setOf(SetupShareFilter.LAUNCHER_SKIN, SetupShareFilter.SETTINGS_SKIN)
        const val DISCOVER_ROW_TYPE = "discover"
    }
}
