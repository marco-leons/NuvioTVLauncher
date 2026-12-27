package com.nuvio.tv.ui.screens.search

import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogExtra
import com.nuvio.tv.domain.model.ContentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which addons and catalogs a search asks, after hiding some. */
class SearchSourcesTest {
    private val movies = catalog("movies")
    private val shows = catalog("shows")
    private val one = addon("one", movies, shows, catalog("browse", search = false))
    private val two = addon("two", movies)
    private val source = searchSources(listOf(one)).single()

    private fun targets(hidden: Set<String>) =
        visibleSearchTargets(listOf(one, two), hidden).map { (addon, catalog) -> "${addon.id}/${catalog.id}" }

    @Test
    fun `nothing hidden searches every searchable catalog`() {
        assertEquals(listOf("one/movies", "one/shows", "two/movies"), targets(emptySet()))
    }

    @Test
    fun `hiding an addon leaves the others`() {
        assertEquals(listOf("two/movies"), targets(source.toggled(emptySet())))
    }

    @Test
    fun `hiding one catalog keeps the rest of its addon, and the other addons' catalog of that name`() {
        assertEquals(listOf("one/shows", "two/movies"), targets(source.toggled(emptySet(), movies)))
    }

    @Test
    fun `an addon switched off and on again keeps its hidden catalog`() {
        val hidden = source.toggled(emptySet(), movies)
        val off = source.toggled(hidden)
        assertTrue(source.shown(off).isEmpty())
        assertEquals(hidden, source.toggled(off))
    }

    @Test
    fun `switching on an addon with every catalog hidden shows them all`() {
        val allHidden = source.toggled(source.toggled(emptySet(), movies), shows)
        assertEquals(emptySet<String>(), source.toggled(allHidden))
    }

    @Test
    fun `the same addon installed twice is hidden one at a time`() {
        val copy = one.copy(baseUrl = "https://one.example/other")
        val shown = visibleSearchTargets(listOf(one, copy), source.toggled(emptySet()))
        assertEquals(listOf(copy.baseUrl, copy.baseUrl), shown.map { it.first.baseUrl })
    }

    @Test
    fun `what is stored holds no address`() {
        assertFalse((source.toggled(emptySet()) + source.toggled(emptySet(), movies)).any { "example" in it })
    }

    private fun catalog(id: String, search: Boolean = true) = CatalogDescriptor(
        type = ContentType.MOVIE, id = id, name = id,
        extra = if (search) listOf(CatalogExtra(name = "search")) else emptyList()
    )

    private fun addon(id: String, vararg catalogs: CatalogDescriptor) = Addon(
        id = id, name = id, version = "1", description = null, logo = null, baseUrl = "https://$id.example/my-token",
        catalogs = catalogs.toList(), types = listOf(ContentType.MOVIE), resources = emptyList()
    )
}
