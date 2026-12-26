package com.nuvio.tv.core.discover

import com.nuvio.tv.domain.model.DiscoverPick
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.TmdbCollectionFilters
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverListPicksTest {
    private fun entry(id: String, name: String = id, imdb: String? = null, tmdb: Int? = null, lists: Set<String> = emptySet()) = LibraryEntry(
        id = id, type = "movie", name = name, poster = null, background = null, logo = null, description = null,
        releaseInfo = null, imdbRating = null, genres = emptyList(), addonBaseUrl = null, listKeys = lists, imdbId = imdb, tmdbId = tmdb
    )

    private fun found(id: Int, close: Boolean = true, score: Double = 0.0) = DiscoverListPick(DiscoverPick(id, false, "Film $id"), 90, close, score)

    @Test
    fun `a title fits when it ends in the time there is, give or take five minutes`() {
        assertTrue(discoverFitsTime(95, DiscoverSpareTime.HOUR_AND_HALF))
        assertFalse(discoverFitsTime(96, DiscoverSpareTime.HOUR_AND_HALF))
        assertFalse(discoverFitsTime(null, DiscoverSpareTime.TWO_HOURS))
        assertFalse(discoverFitsTime(0, DiscoverSpareTime.HALF_HOUR))
        assertTrue(discoverFitsTime(240, DiscoverSpareTime.EVENING))
        assertTrue(discoverFitsTime(null, DiscoverSpareTime.EVENING))
    }

    @Test
    fun `a mood wants its genres, and its subjects make the fit a close one`() {
        val mood = TmdbCollectionFilters(withGenres = "53|80", withKeywords = "1|2", withoutGenres = "35,16")
        assertEquals(DiscoverMoodFit.CLOSE, discoverMoodFit(mood, listOf(53, 18), setOf(2)))
        assertEquals(DiscoverMoodFit.LOOSE, discoverMoodFit(mood, listOf(80), setOf(9)))
        assertEquals(DiscoverMoodFit.NONE, discoverMoodFit(mood, listOf(18), setOf(1)))
        assertEquals(DiscoverMoodFit.NONE, discoverMoodFit(mood, listOf(53, 35), setOf(1)))
    }

    @Test
    fun `a mood known by its subjects alone has no loose fit`() {
        val mood = TmdbCollectionFilters(withKeywords = "1|2", withoutKeywords = "7")
        assertEquals(DiscoverMoodFit.CLOSE, discoverMoodFit(mood, listOf(18), setOf(1)))
        assertEquals(DiscoverMoodFit.NONE, discoverMoodFit(mood, listOf(18), setOf(3)))
        assertEquals(DiscoverMoodFit.NONE, discoverMoodFit(mood, listOf(18), setOf(1, 7)))
    }

    @Test
    fun `series genres count under the one name facts keep them by`() {
        val action = DiscoverAnswers(mood = DiscoverMood.ACTION).slice()
        assertEquals(DiscoverMoodFit.CLOSE, discoverMoodFit(action.tv, listOf(28), emptySet()))
        assertEquals(DiscoverMoodFit.NONE, discoverMoodFit(action.tv, listOf(18), emptySet()))
    }

    @Test
    fun `finished, dropped and Not for me titles are left out under any of their ids`() {
        val kept = discoverListCandidates(
            entries = listOf(
                entry("tt1"), entry("tt2", imdb = "tt2", tmdb = 22), entry("tt3", lists = setOf("done")), entry("tt4", name = "Bad One"),
                entry("tmdb:5"), entry("tt6", imdb = "tt6"), entry("other:6", imdb = "tt6")
            ),
            doneLists = setOf("done"), watchedIds = setOf("tmdb:22"), notForMeIds = setOf("tmdb:5"),
            notForMeNames = setOf(com.nuvio.tv.domain.model.discoverNormalizedName("bad one"))
        )
        assertEquals(listOf("tt1", "tt6"), kept.map { it.id })
    }

    @Test
    fun `it stops looking at three close fits and goes on from there for three more`() = runTest {
        var looked = 0
        val search = DiscoverListSearch((1..60).toList()) { some ->
            looked += some.size
            DiscoverListLook(some.size, some.filter { it % 6 == 0 }.map { found(it, score = it.toDouble()) })
        }
        assertEquals(listOf(24, 18, 12), search.next().map { it.pick.tmdbId })
        assertEquals(24, looked)
        assertEquals(listOf(48, 42, 36), search.next().map { it.pick.tmdbId })
        assertEquals(48, looked)
        assertEquals(listOf(60, 54, 30), search.next().map { it.pick.tmdbId })
        assertEquals(listOf(6), search.next().map { it.pick.tmdbId })
        assertFalse(search.hasMore)
        assertEquals(emptyList<DiscoverListPick>(), search.next())
    }

    @Test
    fun `close fits go before loose ones, and loose ones only after a longer look`() = runTest {
        var looked = 0
        val search = DiscoverListSearch((1..100).toList()) { some ->
            looked += some.size
            DiscoverListLook(some.size, some.filter { it % 5 == 0 }.map { found(it, close = it == 50, score = it.toDouble()) })
        }
        assertEquals(listOf(50, 70, 65), search.next().map { it.pick.tmdbId })
        assertEquals(72, looked)
    }

    @Test
    fun `without a connection it gives up at once and says so`() = runTest {
        var asked = 0
        val search = DiscoverListSearch((1..100).toList()) { asked++; DiscoverListLook(0, emptyList()) }
        assertEquals(emptyList<DiscoverListPick>(), search.next())
        assertTrue(search.failed)
        assertEquals(1, asked)
    }
}
