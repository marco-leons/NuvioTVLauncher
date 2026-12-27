package com.nuvio.tv.core.anime

import com.nuvio.tv.core.homerows.MdbListTitle
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AnimeTest {
    private val file = """[
        {"type":"TV","anidb_id":1,"anilist_id":16498,"imdb_id":["tt2560140"],"kitsu_id":7442,"mal_id":16498,"themoviedb_id":{"tv":1429},"season":{"tvdb":1,"tmdb":1}},
        {"type":"TV","anilist_id":20958,"imdb_id":["tt2560140"],"kitsu_id":8671,"mal_id":25777,"themoviedb_id":{"tv":1429},"season":{"tvdb":2,"tmdb":2},"episode_offset":{"tvdb":0}},
        {"type":"SPECIAL","anilist_id":18397,"imdb_id":["tt2560140"],"themoviedb_id":{"tv":1429},"season":{"tmdb":0}},
        {"type":"MOVIE","anilist_id":164,"imdb_id":["tt0119698"],"kitsu_id":142,"mal_id":164,"themoviedb_id":{"movie":[128,129]}},
        {"type":"TV","anilist_id":5,"mal_id":5},
        {"type":"TV","anidb_id":9,"themoviedb_id":{"tv":7},"anilist_id":null}
    ]"""
    private val ids = readAnimeIds(file.byteInputStream())

    @Test
    fun `only anime both sites have are kept`() {
        assertEquals(listOf(16498, 20958, 18397, 164), ids.map { it.anilist })
        assertEquals(AnimeId(164, 128, series = false, season = null, imdb = "tt0119698", kitsu = 142, mal = 164), ids.last())
        assertEquals(ids, ids.map(::line).mapNotNull(::animeId))
        assertNull(animeId("1\t2"))
    }

    @Test
    fun `a title's anime is that of the season on screen`() {
        fun found(id: String, series: Boolean = true, season: Int? = null, imdb: String? = null) = animeParts(ids, id, imdb, series, season).map { it.anilist }
        assertEquals(listOf(16498), found("tt2560140", season = 1))
        assertEquals(listOf(20958), found("tt2560140", season = 2))
        assertEquals(listOf(16498), found("tmdb:1429", season = 9))
        assertEquals(listOf(20958), found("kitsu:8671"))
        assertEquals(listOf(164), found("tmdb:128", series = false))
        assertEquals(listOf(164), found("x", series = false, imdb = "tt0119698"))
        assertEquals(emptyList<Int>(), found("tmdb:128"))
        assertEquals(emptyList<Int>(), found("tt0000001"))
        assertEquals(emptyList<Int>(), found("mal:0"))
    }

    @Test
    fun `a show whose seasons are anime of their own comes once`() = runTest {
        val aniList = mockk<AniList>()
        coEvery { aniList.page(AnimeRow.TRENDING, 1, any()) } returns AnimePage(listOf(16498, 164, 5, 20958), hasMore = true)
        coEvery { aniList.page(AnimeRow.TRENDING, 2, any()) } returns AnimePage(listOf(18397, 164), hasMore = false)
        val titles = AnimeTitles(aniList, mockk { coEvery { all(any()) } returns ids })
        assertEquals(listOf(MdbListTitle(1429, true), MdbListTitle(128, false)) to true, titles.page(AnimeRow.TRENDING, 1))
        assertEquals(emptyList<MdbListTitle>() to false, titles.page(AnimeRow.TRENDING, 2))
    }

    @Test
    fun `seasons follow the calendar`() {
        assertEquals("sort:POPULARITY_DESC,season:FALL,seasonYear:2026", AnimeRow.THIS_SEASON.asked(LocalDate.of(2026, 12, 27)))
        assertEquals("sort:POPULARITY_DESC,season:WINTER,seasonYear:2027", AnimeRow.NEXT_SEASON.asked(LocalDate.of(2026, 12, 27)))
    }

    @Test
    fun `what AniList says about an anime`() {
        val data = JSONObject(
            """{"Page":{"media":[
                {"id":2,"title":{"native":"二"},"season":null,"seasonYear":null,"source":null,"averageScore":null,"studios":{"nodes":[]},"nextAiringEpisode":{"airingAt":1800000000}},
                {"id":1,"title":{"native":"一"},"season":"FALL","seasonYear":2023,"source":"MANGA","averageScore":91,"studios":{"nodes":[{"name":"MADHOUSE"}]},"nextAiringEpisode":null}
            ]}}"""
        )
        assertEquals(AnimeFacts("一", "FALL", 2023, "MADHOUSE", "MANGA", 91, 1_800_000_000), readAnimeFacts(1, data))
        assertNull(readAnimeFacts(1, JSONObject("""{"Page":{"media":[]}}""")))
        assertEquals(AnimePage(listOf(2, 1), hasMore = true), readAnimePage(data.apply { getJSONObject("Page").put("pageInfo", JSONObject("""{"hasNextPage":true}""")) }))
    }
}
