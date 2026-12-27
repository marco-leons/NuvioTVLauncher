package com.nuvio.tv.core.homerows

import com.nuvio.tv.domain.model.TmdbCollectionMediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HomeListRowTest {
    private val list = HomeListRow(id = "a1", name = "Horror", kind = HomeListKind.MDBLIST, owner = "someone", slug = "horror-movies")
    private fun own(filter: HomeRowFilter) = HomeListRow(id = "f1", name = "Mine", kind = HomeListKind.FILTER, filter = filter)

    @Test
    fun `a row survives being saved`() {
        val row = own(HomeRowFilter(HomeRowShow.SHOWS, "genre_35", 8, "NL", 1990, 1999, 7, "nl", HomeRowSort.RATING)).copy(addedAt = 5)
        assertEquals(row, decodeHomeListRow(encodeHomeListRow(row)))
        assertEquals(list, decodeHomeListRow(encodeHomeListRow(list)))
    }

    @Test
    fun `what can't be shown is refused`() {
        assertNull(decodeHomeListRow("no json"))
        assertNull(decodeHomeListRow("""{"name":"x","kind":"SOMETHING_NEW"}"""))
        assertNull(decodeHomeListRow(encodeHomeListRow(list.copy(owner = "../account"))))
        assertNull(decodeHomeListRow(encodeHomeListRow(list.copy(slug = ".."))))
        assertNull(decodeHomeListRow(encodeHomeListRow(list.copy(name = "x".repeat(81)))))
        assertNull(decodeHomeListRow(encodeHomeListRow(HomeListRow(name = "x", kind = HomeListKind.TRAKT))))
        assertNull(decodeHomeListRow(encodeHomeListRow(own(HomeRowFilter(genre = "genre_nope")))))
        assertNull(decodeHomeListRow(encodeHomeListRow(own(HomeRowFilter(region = "nl&x=1")))))
    }

    @Test
    fun `filters ask for films and series each in their own way`() {
        val today = LocalDate.of(2026, 12, 25)
        val (films, series) = HomeRowFilter(genre = "genre_878", service = 8, region = "NL", yearFrom = 2020, yearTo = 2029, sort = HomeRowSort.NEWEST).sources("x", today)
        assertEquals(TmdbCollectionMediaType.MOVIE, films.mediaType)
        assertEquals("878", films.filters.withGenres)
        assertEquals("10765", series.filters.withGenres)
        assertEquals("primary_release_date.desc", films.sortBy)
        assertEquals("first_air_date.desc", series.sortBy)
        assertEquals("2020-01-01", films.filters.releaseDateGte)
        assertEquals("2026-12-25", films.filters.releaseDateLte)
        assertEquals("NL", films.filters.watchRegion)
        assertEquals("8", series.filters.withWatchProviders)
    }

    @Test
    fun `a genre without series asks only for films`() {
        assertEquals(listOf(TmdbCollectionMediaType.MOVIE), HomeRowFilter(genre = "genre_27").sources("x").map { it.mediaType })
        assertTrue(HomeRowFilter(show = HomeRowShow.SHOWS, genre = "genre_27").sources("x").isEmpty())
    }

    @Test
    fun `several genres and services, a country and votes`() {
        val filter = HomeRowFilter(region = "NL", country = "KR", minVotes = 500).withGenres(listOf("genre_35", "genre_878")).withServices(listOf(8, 9))
        val row = own(filter)
        assertEquals(row, decodeHomeListRow(encodeHomeListRow(row)))
        val (films, series) = filter.sources("x")
        assertEquals("35|878", films.filters.withGenres)
        assertEquals("35|10765", series.filters.withGenres)
        assertEquals("35,878", filter.copy(allGenres = true).sources("x").first().filters.withGenres)
        assertEquals("8|9", films.filters.withWatchProviders)
        assertEquals("KR", films.filters.withOriginCountry)
        assertEquals(500, series.filters.voteCountGte)
        assertEquals(filter.copy(allGenres = true).withGenres(listOf("genre_35")).allGenres, false)
        assertNull(decodeHomeListRow(encodeHomeListRow(own(filter.copy(country = "nope")))))
        assertNull(decodeHomeListRow(encodeHomeListRow(own(filter.copy(minVotes = 0)))))
    }

    @Test
    fun `with several genres series are left out only when none has any`() {
        val any = HomeRowFilter().withGenres(listOf("genre_27", "genre_35"))
        assertEquals(2, any.sources("x").size)
        assertEquals(listOf(TmdbCollectionMediaType.MOVIE), any.copy(allGenres = true).sources("x").map { it.mediaType })
    }

    @Test
    fun `rows of anime, a diary and films`() {
        fun kept(row: HomeListRow) = decodeHomeListRow(encodeHomeListRow(row))
        val anime = HomeListRow(name = "x", kind = HomeListKind.ANIME, owner = "TRENDING")
        val diary = HomeListRow(name = "x", kind = HomeListKind.LETTERBOXD, owner = "Some_One")
        val films = HomeListRow(name = "x", kind = HomeListKind.FILMS, films = listOf(1, 2))
        listOf(anime, diary, films).forEach { assertEquals(it, kept(it)) }
        assertEquals(diary.sourceKey, diary.copy(owner = "some_one").sourceKey)
        assertTrue(films.sourceKey != films.copy(films = listOf(2, 1)).sourceKey)
        assertNull(kept(anime.copy(owner = "GONE")))
        assertNull(kept(diary.copy(owner = "../x")))
        assertNull(kept(films.copy(films = emptyList())))
    }

    @Test
    fun `pasted addresses`() {
        val mdb = parsePublicListLink("https://mdblist.com/lists/garycrawfordgc/horror?sort=x")!!
        assertEquals("garycrawfordgc" to "horror", mdb.owner to mdb.slug)
        assertEquals(1241L, parsePublicListLink("https://www.themoviedb.org/collection/1241-harry-potter")!!.listId)
        assertEquals(HomeListKind.TMDB_LIST, parsePublicListLink("themoviedb.org/list/10")!!.kind)
        assertEquals(HomeListKind.TRAKT, parsePublicListLink("https://trakt.tv/users/x/lists/best-of")!!.kind)
        assertNull(parsePublicListLink("horror"))
        assertNull(parsePublicListLink("https://example.com/lists/a/b"))
    }

    @Test
    fun `MDBList's cards`() {
        val card = { slug: String, name: String, items: String ->
            """<article class="related-list-card cos-hover-scope"><a href="/lists/gary/$slug" class="related-list-posters">
              <img src="https://image.tmdb.org/t/p/w200/a.jpg" alt=""><img src="https://image.tmdb.org/t/p/w200/b.jpg" alt=""></a>
              <div class="related-list-meta__title">
                <a href="/lists/gary/$slug">$name</a></div>
              <a class="related-list-meta__user" href="/@gary">Gary</a><span class="related-list-meta__items">$items items</span></article>"""
        }
        val cards = parseMdbListCards("<a href=\"/lists/official\">x</a>" + card("horror", "Horror &amp; Gore&#39;s", "1,400") + card("sci-fi", "Sci-Fi", "12"))
        assertEquals(listOf("horror", "sci-fi"), cards.map { it.slug })
        assertEquals("Horror & Gore's", cards[0].name)
        assertEquals(1400, cards[0].count)
        assertEquals("Gary", cards[0].ownerName)
        assertEquals(2, cards[0].posters.size)
        assertTrue(parseMdbListCards("<html>something else</html>").isEmpty())
    }

    @Test
    fun `MDBList's titles`() = assertEquals(
        listOf(MdbListTitle(1381071, series = false), MdbListTitle(1400, series = true)),
        parseMdbListTitles("""[{"id":1381071,"mediatype":"movie"},{"id":1400,"mediatype":"show"},{"id":null,"mediatype":"movie"}]""")
    )

    @Test
    fun `the same source is the same row whatever its name`() {
        assertEquals(list.sourceKey, list.copy(id = "b", name = "Other", owner = "SomeOne").sourceKey)
        assertNotNull(decodeHomeListRow(encodeHomeListRow(list.copy(id = "", addedAt = 0))))
    }
}
