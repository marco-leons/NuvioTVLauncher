package com.nuvio.tv.core.letterboxd

import com.nuvio.tv.core.homerows.MdbListTitle
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbRecommendationResult
import com.nuvio.tv.data.remote.api.TmdbRecommendationsResponse
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LetterboxdTest {
    private val watchlist = "Date,Name,Year,Letterboxd URI\n2024-01-02,Old One,1950,https://boxd.it/a\n2025-03-04,\"Me, You\nand \"\"Them\"\"\",2001,https://boxd.it/b\n"
    private val list = "Letterboxd list export v7\nDate,Name,Tags,URL,Description\n2024-05-05,My Best,,https://boxd.it/c,\n\nPosition,Name,Year,URL,Description\n1,Alien,1979,https://boxd.it/d,\n2,Aliens,1986,https://boxd.it/e,\n"

    @Test
    fun `names and profile addresses`() {
        assertEquals("Some_One", letterboxdName(" @Some_One "))
        assertEquals("someone", letterboxdName("https://letterboxd.com/someone/films/diary/"))
        assertNull(letterboxdName("two words"))
        assertNull(letterboxdName(""))
    }

    @Test
    fun `a feed gives its films once and skips lists`() {
        val feed = """<?xml version="1.0"?><rss xmlns:letterboxd="https://letterboxd.com" xmlns:tmdb="https://themoviedb.org"><channel><title>x</title>
            <item><guid>letterboxd-watch-1</guid><letterboxd:filmTitle>A</letterboxd:filmTitle><tmdb:movieId>603</tmdb:movieId></item>
            <item><guid>letterboxd-list-2</guid><title>A list</title></item>
            <item><guid>letterboxd-review-3</guid><tmdb:movieId>11</tmdb:movieId></item>
            <item><guid>letterboxd-watch-4</guid><tmdb:tvId>1429</tmdb:tvId></item>
            <item><guid>letterboxd-watch-5</guid><tmdb:movieId>603</tmdb:movieId></item></channel></rss>"""
        assertEquals(listOf(MdbListTitle(603, false), MdbListTitle(11, false), MdbListTitle(1429, true)), readLetterboxdFeed(feed))
    }

    @Test
    fun `one file of the export`() {
        val read = readLetterboxdExport("watchlist.csv", watchlist.toByteArray()).single()
        assertEquals(LetterboxdList.Kind.WATCHLIST to null, read.kind to read.name)
        // What was added last comes first.
        assertEquals(listOf(LetterboxdFilm("Me, You\nand \"Them\"", 2001), LetterboxdFilm("Old One", 1950)), read.films)
        val mine = readLetterboxdExport("my-best.csv", list.toByteArray()).single()
        assertEquals(LetterboxdList(LetterboxdList.Kind.LIST, "My Best", listOf(LetterboxdFilm("Alien", 1979), LetterboxdFilm("Aliens", 1986))), mine)
        assertTrue(readLetterboxdExport("photo.jpg", ByteArray(100)).isEmpty())
        assertTrue(readLetterboxdExport("profile.csv", watchlist.toByteArray()).isEmpty())
    }

    @Test
    fun `the whole export`() {
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                mapOf(
                    "lists/my-best.csv" to list, "profile.csv" to "Date Joined,Username,Name,Year\n1,secret,x,1\n", "watchlist.csv" to watchlist,
                    "deleted/lists/gone.csv" to list, "deleted/diary.csv" to watchlist, "likes/films.csv" to watchlist, "likes/lists.csv" to watchlist, "comments.csv" to "Date,Content\n1,x\n"
                ).forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) }
            }
        }.toByteArray()
        assertEquals(listOf("WATCHLIST", "LIKES", "LIST"), readLetterboxdExport("letterboxd-x.zip", zip).map { it.kind.name })
    }

    private fun film(id: Int, title: String, year: Int) = TmdbRecommendationResult(id = id, title = title, originalTitle = title, releaseDate = "$year-05-05")

    @Test
    fun `the same name and year is the film`() {
        val found = listOf(film(1, "Alien Nation", 1988), film(2, "Alien", 1978), film(3, "ALIEN!", 1979), film(4, "Alien", 2020))
        assertEquals(3, bestFilm(LetterboxdFilm("Alien", 1979), found))
        assertEquals(4, bestFilm(LetterboxdFilm("Alien", 2021), found))
        assertNull(bestFilm(LetterboxdFilm("Alien", 1950), found))
        assertEquals(9, bestFilm(LetterboxdFilm("Amelie", 2001), listOf(film(9, "Amélie", 2001))))
    }

    @Test
    fun `films are found in their order, and nothing is made when TMDB is gone`() = runTest {
        val api = mockk<TmdbApi>()
        coEvery { api.searchMovies(any(), any(), any(), any()) } answers {
            val name = secondArg<String>()
            Response.success(TmdbRecommendationsResponse(if (name == "None") emptyList() else listOf(film(name.toInt(), name, 2000))))
        }
        var done = 0
        val wanted = (1..12).map { LetterboxdFilm("$it", 2000) } + LetterboxdFilm("None", 2000)
        assertEquals((1..12).toList(), LetterboxdFilms(api).find(wanted) { done = it })
        assertEquals(13, done)
        coEvery { api.searchMovies(any(), any(), any(), any()) } throws IOException("gone")
        assertTrue(runCatching { LetterboxdFilms(api).find(wanted) }.exceptionOrNull() is IOException)
    }
}
