package com.nuvio.tv.core.homerows

import com.nuvio.tv.domain.model.AddonCatalogCollectionSource
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.domain.model.TmdbCollectionMediaType
import com.nuvio.tv.domain.model.TmdbCollectionSource
import com.nuvio.tv.domain.model.TraktCollectionSource
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CollectionPackTest {
    private val catalogs = PackCatalogs(listOf(JSONObject(
        """{"catalogs":[
        {"id":"mdblist.7","type":"movie","name":"Trending Now","metadata":{"url":"https://mdblist.com/lists/snoak/trending-movies"}},
        {"id":"tmdb.discover.tv.short","type":"series","name":"Short","metadata":{"discover":{"params":{"sort_by":"popularity.desc","vote_count.gte":50,"with_runtime.lte":30,"first_air_date.gte":"1990-01-01"}}}}]}"""
    )))

    private fun ready(vararg sources: AddonCatalogCollectionSource, installed: Set<String> = emptySet()) = CollectionPack.KOLLECTION.readyForHome(
        listOf(Collection("c", "C", pinToTop = true, folders = sources.map { CollectionFolder(it.catalogId, "Folder", sources = listOf(it)) })), catalogs, installed
    )

    private fun aio(id: String, type: String = "movie", genre: String? = "None") = AddonCatalogCollectionSource("aio-metadata", type, id, genre)

    private fun source(id: String, type: String = "movie", genre: String? = "None") = ready(aio(id, type, genre)).single().folders.single().sources.single()

    @Test
    fun `an MDBList catalog becomes the list itself`() {
        val list = source("mdblist.7", "Movies") as AddonCatalogCollectionSource
        assertEquals(HomeListCatalogProvider.ADDON_ID to "movie", list.addonId to list.type)
        val row = folderList(list.catalogId)!!
        assertEquals(listOf("snoak", "trending-movies", "Trending Now"), listOf(row.owner, row.slug, row.name))
    }

    @Test
    fun `TMDB, Trakt and streaming catalogs need no add-on`() {
        val short = source("tmdb.discover.tv.short", "series") as TmdbCollectionSource
        assertEquals(TmdbCollectionMediaType.TV, short.mediaType)
        assertEquals(listOf<Any?>(50, 30, "1990-01-01"), listOf(short.filters.voteCountGte, short.filters.withRuntimeLte, short.filters.releaseDateGte))
        assertEquals(24380285L, (source("trakt.list.24380285", "Movies") as TraktCollectionSource).traktListId)
        assertEquals("283", (source("streaming.cru_series", "series") as TmdbCollectionSource).filters.withWatchProviders)
        assertEquals("35", (source("tmdb.top", genre = "Comedy") as TmdbCollectionSource).filters.withGenres)
        assertEquals("1980-01-01", (source("mal.80sDecade", "anime") as TmdbCollectionSource).filters.releaseDateGte)
        assertEquals("2010-01-01", (source("mal.10sDecade", "anime") as TmdbCollectionSource).filters.releaseDateGte)
    }

    @Test
    fun `what only the add-on has is kept for those who have it`() {
        assertTrue(ready(aio("letterboxd.x")).isEmpty())
        assertEquals(1, ready(aio("letterboxd.x"), installed = setOf("aio-metadata")).single().folders.size)
    }

    @Test
    fun `nuvio's answer`() {
        val pack = parseSharedPack("""{"public_id":"x","envelope":{"type":"collection_pack","collections":[{"id":"a"},{"id":"b"}],"resources":[{"json":{"config":{"catalogs":[{"id":"mdblist.9","type":"movie"}]}}}]}}""")!!
        assertEquals("""[{"id":"a"},{"id":"b"}]""", pack.collections)
        assertEquals("mdblist.9", PackCatalogs(pack.settings)["mdblist.9", false]!!.getString("id"))
        assertNull(parseSharedPack("""{"error":"Authentication required"}"""))
    }

    @Test
    fun `a pack's collection has an id of its own and is not pinned`() {
        val one = ready(aio("tmdb.top")).single()
        assertEquals("pack_kollection_c" to false, one.id to one.pinToTop)
    }
}
