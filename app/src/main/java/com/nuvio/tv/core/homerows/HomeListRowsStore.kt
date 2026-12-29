package com.nuvio.tv.core.homerows

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

internal const val HOME_LIST_ROWS_FEATURE = "home_list_rows"
internal const val HOME_LIST_ROW_PREFIX = "row:"
internal const val HOME_LIST_ROWS_MAX = 60

/** Each profile's rows from public lists, film series and own filters. They travel with Setup Sync and backups (DiscoverSync). */
@Singleton
class HomeListRowsStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val rows: Flow<List<HomeListRow>> = profileManager.activeProfileId.flatMapLatest { id ->
        factory.get(id, HOME_LIST_ROWS_FEATURE).data.map(::readHomeListRows)
    }.distinctUntilChanged()

    private fun store() = factory.get(profileManager.activeProfileId.value, HOME_LIST_ROWS_FEATURE)

    suspend fun row(id: String): HomeListRow? = rows.first().firstOrNull { it.id == id }

    /** Keeps [row] and returns it with its id: the one already there when it shows the same, null when it can't be kept. */
    suspend fun add(row: HomeListRow, now: Long = System.currentTimeMillis()): HomeListRow? {
        val wanted = row.copy(id = UUID.randomUUID().toString(), name = row.name.trim().take(HOME_ROW_NAME_LIMIT), addedAt = now)
        if (!wanted.usable()) return null
        var kept: HomeListRow? = null
        store().edit { prefs ->
            val here = readHomeListRows(prefs)
            kept = here.firstOrNull { it.sourceKey == wanted.sourceKey }
            if (kept == null && here.size < HOME_LIST_ROWS_MAX) {
                prefs[stringPreferencesKey(HOME_LIST_ROW_PREFIX + wanted.id)] = encodeHomeListRow(wanted)
                kept = wanted
            }
        }
        return kept
    }

    /** Puts a row that was just taken off back as it was. */
    suspend fun putBack(row: HomeListRow) {
        store().edit { it[stringPreferencesKey(HOME_LIST_ROW_PREFIX + row.id)] = encodeHomeListRow(row) }
    }

    suspend fun rename(id: String, name: String) {
        val cleaned = name.trim().take(HOME_ROW_NAME_LIMIT)
        if (cleaned.isEmpty()) return
        store().edit { prefs ->
            val key = stringPreferencesKey(HOME_LIST_ROW_PREFIX + id)
            prefs[key]?.let(::decodeHomeListRow)?.let { prefs[key] = encodeHomeListRow(it.copy(name = cleaned)) }
        }
    }

    suspend fun shuffle(id: String, shuffle: HomeRowShuffle?) = store().edit { prefs ->
        val key = stringPreferencesKey(HOME_LIST_ROW_PREFIX + id)
        prefs[key]?.let(::decodeHomeListRow)?.let { prefs[key] = encodeHomeListRow(it.copy(shuffle = shuffle)) }
    }

    /** Puts the lists of [other] in the row [id], which keeps its name and place, and drops [other]. False when they don't fit in one row. */
    suspend fun combine(id: String, other: String): Boolean {
        var done = false
        store().edit { prefs ->
            val rows = readHomeListRows(prefs)
            val one = rows.firstOrNull { it.id == id } ?: return@edit
            val combined = rows.firstOrNull { it.id == other }?.let(one::combinedWith) ?: return@edit
            prefs[stringPreferencesKey(HOME_LIST_ROW_PREFIX + id)] = encodeHomeListRow(combined)
            prefs.remove(stringPreferencesKey(HOME_LIST_ROW_PREFIX + other))
            done = true
        }
        return done
    }

    /** Makes a row of each list of the combined row [id] again; the first keeps its id. Returns the ids of the others, or null when Home can't hold them. */
    suspend fun takeApart(id: String): List<String>? {
        var others: List<String>? = null
        store().edit { prefs ->
            val rows = readHomeListRows(prefs)
            val row = rows.firstOrNull { it.id == id && it.kind == HomeListKind.COMBINED } ?: return@edit
            if (rows.size + row.parts.size - 1 > HOME_LIST_ROWS_MAX) return@edit
            val apart = row.parts.mapIndexed { index, part -> part.copy(id = if (index == 0) id else UUID.randomUUID().toString(), addedAt = row.addedAt) }
            apart.forEach { prefs[stringPreferencesKey(HOME_LIST_ROW_PREFIX + it.id)] = encodeHomeListRow(it) }
            others = apart.drop(1).map { it.id }
        }
        return others
    }

    suspend fun remove(id: String) {
        store().edit { it.remove(stringPreferencesKey(HOME_LIST_ROW_PREFIX + id)) }
    }

    /** One row as text to share. It holds no keys, only the row's name and where its titles come from. */
    suspend fun exportRow(id: String): String? = row(id)?.let { encodeHomeListRow(it.copy(id = "", addedAt = 0L)) }

    /** Adds a row from [exportRow]'s text for the open profile and returns its key on Home, or null when it is no good. */
    suspend fun importRow(raw: String): String? = decodeHomeListRow(raw)?.let { add(it) }?.let { homeListRowKey(it.id) }
}

/** The key of a row in Home's order, and in its list of rows that are off. */
fun homeListRowKey(id: String): String = BuiltInCatalogs.homeKey(HomeListCatalogProvider.ADDON_ID, HomeListCatalogProvider.ROW_TYPE, id)

internal fun readHomeListRows(prefs: Preferences): List<HomeListRow> =
    prefs.asMap().entries.mapNotNull { (key, value) ->
        if (!key.name.startsWith(HOME_LIST_ROW_PREFIX)) null
        else (value as? String)?.let(::decodeHomeListRow)?.takeIf { it.id == key.name.removePrefix(HOME_LIST_ROW_PREFIX) }
    }.sortedWith(compareByDescending<HomeListRow> { it.addedAt }.thenBy { it.id })
