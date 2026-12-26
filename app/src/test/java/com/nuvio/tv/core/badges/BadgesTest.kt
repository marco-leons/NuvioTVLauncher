package com.nuvio.tv.core.badges

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbCollectionPart
import com.nuvio.tv.data.remote.api.TmdbCollectionResponse
import com.nuvio.tv.data.remote.api.TmdbCollectionSummary
import com.nuvio.tv.data.remote.api.TmdbDetailsResponse
import com.nuvio.tv.data.remote.api.TmdbSeasonSummary
import com.nuvio.tv.domain.model.WatchedItem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BadgesTest {
    private fun episode(show: String, season: Int, episode: Int) = WatchedItem(show, "series", "", season, episode, 1L)
    private fun film(id: String) = WatchedItem(id, "movie", "", watchedAt = 1L)

    @Test
    fun `specials and an episode seen twice don't count`() {
        assertEquals(mapOf("s" to 2), watchedEpisodes(listOf(episode("s", 0, 1), episode("s", 1, 1), episode("s", 1, 1), episode("s", 1, 2), film("f"))))
    }

    @Test
    fun `a show needs to have ended, with every episode seen`() {
        assertEquals("tv:5", showBadge(5, ShowFacts("Show", ended = true, episodes = 10), 10)?.id)
        assertNull(showBadge(5, ShowFacts("Show", ended = false, episodes = 10), 10))
        assertNull(showBadge(5, ShowFacts("Show", ended = true, episodes = 10), 9))
        assertNull(showBadge(5, ShowFacts("Show", ended = true, episodes = 0), 0))
    }

    @Test
    fun `a film series needs every film that is out, and more than one`() {
        val series = FilmSeries(7, "Films", setOf(1, 2), moreComing = true)
        assertEquals(2, filmBadge(series, setOf(1, 2, 3))?.films)
        assertNull(filmBadge(series, setOf(1)))
        assertNull(filmBadge(series.copy(films = setOf(1)), setOf(1)))
    }

    @Test
    fun `finds both kinds, keeps what TMDB said, and one failure leaves the rest`() = runBlocking {
        val ids = mockk<TmdbService>()
        coEvery { ids.ensureTmdbId(any(), any()) } answers { firstArg<String>().removePrefix("tmdb:") }
        val api = mockk<TmdbApi>()
        coEvery { api.getTvDetails(5, any(), any()) } returns Response.success(
            TmdbDetailsResponse(id = 1, name = "Show", status = "Ended", seasons = listOf(TmdbSeasonSummary(0, 9), TmdbSeasonSummary(1, 2)))
        )
        coEvery { api.getTvDetails(6, any(), any()) } throws IOException()
        coEvery { api.getMovieDetails(any(), any(), any()) } returns Response.success(TmdbDetailsResponse(id = 1, belongsToCollection = TmdbCollectionSummary(id = 7, name = "Films")))
        coEvery { api.getCollectionDetails(7, any(), any()) } returns Response.success(
            TmdbCollectionResponse(7, "Films", parts = listOf(TmdbCollectionPart(1, releaseDate = "2001-01-01"), TmdbCollectionPart(2, releaseDate = "2002-01-01"), TmdbCollectionPart(3, releaseDate = "2999-01-01"), TmdbCollectionPart(4)))
        )
        val finder = BadgeFinder(ApplicationProvider.getApplicationContext<Context>(), api, ids, mockk())
        val watched = listOf(episode("tmdb:5", 1, 1), episode("tmdb:5", 1, 2), episode("tmdb:6", 1, 1), film("tmdb:1"), film("tmdb:2"))
        val expected = listOf(Badge("films:7", "Films", 2), Badge("tv:5", "Show"))
        assertEquals(expected, finder.find(watched))
        assertEquals(expected, finder.find(watched))
        coVerify(exactly = 1) { api.getTvDetails(5, any(), any()) }
        coVerify(exactly = 1) { api.getCollectionDetails(7, any(), any()) }
    }
}
