package com.nuvio.tv.core.homerows

import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class HomeRowMixingTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private fun title(id: Int) = MetaPreview(
        id = "tmdb:$id", type = ContentType.MOVIE, name = "$id", poster = null, posterShape = PosterShape.POSTER, background = null, logo = null,
        description = null, releaseInfo = null, imdbRating = null, genres = emptyList()
    )
    private fun list(id: Long) = HomeListRow(id = "r$id", name = "List $id", kind = HomeListKind.TRAKT, listId = id)
    private fun HomeListPage.ids() = items.map { it.id.removePrefix("tmdb:").toInt() }

    /** A list of [count] titles in their own order, and which pages of it were asked for. */
    private inner class Asked(val count: Int) {
        val pages = mutableListOf<Int>()
        fun page(page: Int): HomeListPage {
            pages += page
            return HomeListPage((1..count).drop((page - 1) * HOME_LIST_PAGE).take(HOME_LIST_PAGE).map(::title), hasMore = page * HOME_LIST_PAGE < count)
        }
    }

    @Test
    fun `an order lasts a day or a week`() {
        assertEquals(HomeRowShuffle.WEEKLY.seed("a", monday), HomeRowShuffle.WEEKLY.seed("a", monday.plusDays(6)))
        assertNotEquals(HomeRowShuffle.WEEKLY.seed("a", monday), HomeRowShuffle.WEEKLY.seed("a", monday.plusDays(7)))
        assertNotEquals(HomeRowShuffle.DAILY.seed("a", monday), HomeRowShuffle.DAILY.seed("a", monday.plusDays(1)))
        assertNotEquals(HomeRowShuffle.DAILY.seed("a", monday), HomeRowShuffle.DAILY.seed("b", monday))
    }

    @Test
    fun `every title of a shuffled list comes once, in the same order all day`() = runTest {
        val list = Asked(130)
        suspend fun all(rows: ShuffledRows, seed: Long) = (1..7).flatMap { rows.page("x", seed, it, { list.page(it) }).ids() }
        val first = all(ShuffledRows(), 1)
        assertEquals((1..130).toSet(), first.toSet())
        assertEquals(130, first.size)
        assertEquals(first, all(ShuffledRows(), 1))
        assertNotEquals(first, all(ShuffledRows(), 2))
        assertNotEquals((1..100).toList(), first.take(100))
    }

    @Test
    fun `scrolling on in a shuffled list doesn't read it again`() = runTest {
        val list = Asked(100)
        val rows = ShuffledRows()
        assertTrue(rows.page("x", 1, 1, { list.page(it) }).hasMore)
        assertFalse(rows.page("x", 1, 5, { list.page(it) }).hasMore)
        assertEquals(listOf(1, 2, 3, 4, 5), list.pages.sorted())
    }

    @Test
    fun `lists in one row take turns and share no doubles`() = runTest {
        val row = list(1).combinedWith(list(2))!!
        val pages = mapOf(1L to listOf(listOf(1, 2, 3), listOf(9, 4)), 2L to listOf(listOf(2, 4, 5), listOf(1, 6)))
        val rows = CombinedRows()
        suspend fun page(at: Int) = rows.page(row, at) { part -> HomeListPage(pages.getValue(part.listId)[at - 1].map(::title), hasMore = at < 2) }
        val first = page(1)
        assertEquals(listOf(1, 2, 4, 3, 5).toSet(), first.ids().toSet())
        assertEquals(5, first.ids().size)
        assertTrue(first.hasMore)
        assertEquals(setOf(9, 6), page(2).ids().toSet())
    }

    @Test
    fun `a list that fails leaves the others`() = runTest {
        val row = list(1).combinedWith(list(2))!!
        val page = CombinedRows().page(row, 1) { if (it.listId == 1L) throw IOException("gone") else HomeListPage(listOf(title(7)), hasMore = false) }
        assertEquals(listOf(7), page.ids())
        assertNotNull(runCatching { CombinedRows().page(row, 1) { throw IOException("gone") } }.exceptionOrNull())
    }

    @Test
    fun `lists go together once each, up to what fits`() {
        val two = list(1).combinedWith(list(2))!!
        assertEquals("r1" to "List 1", two.id to two.name)
        assertEquals(two, decodeHomeListRow(encodeHomeListRow(two)))
        assertNull(list(1).combinedWith(list(1)))
        assertEquals(2, two.combinedWith(list(2))!!.parts.size)
        val full = (2..HOME_ROW_PARTS_MAX).fold(list(1)) { row, id -> row.combinedWith(list(id.toLong()))!! }
        assertEquals(HOME_ROW_PARTS_MAX, full.parts.size)
        assertNull(full.combinedWith(list(99)))
        fun films(from: Int) = HomeListRow(id = "f$from", name = "Films", kind = HomeListKind.FILMS, films = List(HOME_ROW_FILMS_MAX) { 1_000_000 + from + it })
        assertNotNull(decodeHomeListRow(encodeHomeListRow(films(0))))
        assertNull(films(0).combinedWith(films(5_000)))
    }
}
