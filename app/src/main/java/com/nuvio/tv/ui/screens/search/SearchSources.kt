package com.nuvio.tv.ui.screens.search

import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.catalogRowStableKey
import com.nuvio.tv.domain.model.supportsExtra

/** An addon with the catalogs of it that a search asks. */
internal data class SearchSource(val addon: Addon, val catalogs: List<CatalogDescriptor>) {
    /** The whole addon. Like a catalog's key it holds no address, which can have someone's own token in it. */
    val key: String get() = catalogRowStableKey(addon.id, addon.baseUrl, "addon", "")

    fun keyOf(catalog: CatalogDescriptor): String =
        catalogRowStableKey(addon.id, addon.baseUrl, catalog.apiType, catalog.id)

    /** The catalogs left after what's [hidden]: none when the whole addon is. */
    fun shown(hidden: Set<String>): List<CatalogDescriptor> =
        if (key in hidden) emptyList() else catalogs.filter { keyOf(it) !in hidden }

    /** [hidden] after switching the whole addon. On with every catalog hidden shows them all again. */
    fun toggled(hidden: Set<String>): Set<String> = when {
        shown(hidden).isNotEmpty() -> hidden + key
        key in hidden && (hidden - key).let { shown(it).isNotEmpty() } -> hidden - key
        else -> hidden - key - catalogs.map(::keyOf).toSet()
    }

    /** [hidden] after switching one [catalog]. */
    fun toggled(hidden: Set<String>, catalog: CatalogDescriptor): Set<String> =
        keyOf(catalog).let { if (it in hidden) hidden - it else hidden + it }
}

/** The addons that can be searched, hidden ones too. */
internal fun searchSources(addons: List<Addon>): List<SearchSource> = addons
    .map { addon -> SearchSource(addon, addon.catalogs.filter { it.isSearchable() }) }
    .filter { it.catalogs.isNotEmpty() }

/** What a search asks: every searchable catalog that isn't [hidden]. */
internal fun visibleSearchTargets(addons: List<Addon>, hidden: Set<String>): List<Pair<Addon, CatalogDescriptor>> =
    searchSources(addons).flatMap { source -> source.shown(hidden).map { source.addon to it } }

/**
 * A catalog is only searchable if a search is all it needs. One that also requires something we
 * cannot supply, a mandatory genre for instance, answers with an error or nothing at all, so
 * querying it just costs a request per keystroke and leaves a row that never fills in.
 */
private fun CatalogDescriptor.isSearchable(): Boolean =
    supportsExtra("search") &&
        extra.none { property ->
            property.isRequired && !property.name.equals("search", ignoreCase = true)
        }
