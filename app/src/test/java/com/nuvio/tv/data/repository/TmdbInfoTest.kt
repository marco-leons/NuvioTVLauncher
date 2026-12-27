package com.nuvio.tv.data.repository

import com.nuvio.tv.core.tmdb.TmdbEnrichment
import com.nuvio.tv.core.tmdb.TmdbEpisodeEnrichment
import com.nuvio.tv.data.mapper.toDomain
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.api.TmdbDetailsResponse
import com.nuvio.tv.data.remote.dto.MetaDto
import com.nuvio.tv.data.remote.dto.MetaResponseDto
import com.nuvio.tv.domain.model.MetaCastMember
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class TmdbInfoTest {
    private val cinemeta = "https://v3-cinemeta.strem.io/meta/series/tt1.json"
    private val other = "https://some.addon/meta/series/tt1.json"
    private val on = MutableStateFlow(true)
    private val info = mockk<TmdbInfo> { every { this@mockk.on } returns this@TmdbInfoTest.on }
    private val addons = mockk<AddonApi> { coEvery { getMeta(any()) } returns Response.success(MetaResponseDto(MetaDto("tt1", "series", "From The Add-on"))) }
    private val api = TmdbFirstApi(addons, info)

    private suspend fun name(url: String) = api.getMeta(url).body()?.meta?.name

    @Test
    fun `TMDB comes before Cinemeta and before nothing else`() = runTest {
        coEvery { info.title("series", "tt1", elseCinemeta = true) } returns MetaDto("tt1", "series", "From TMDB")
        assertEquals("From TMDB", name(cinemeta))
        assertEquals("From The Add-on", name(other))
        on.value = false
        assertEquals("From The Add-on", name(cinemeta))
        coVerify(exactly = 1) { info.title(any(), any(), any()) }
    }

    @Test
    fun `Cinemeta answers what TMDB can't`() = runTest {
        coEvery { info.title(any(), any(), any()) } returns null
        assertEquals("From The Add-on", name(cinemeta))
        coEvery { info.title(any(), any(), any()) } throws IOException("gone")
        assertEquals("From The Add-on", name(cinemeta))
    }

    @Test
    fun `without an add-on it says so when TMDB doesn't have the title`() = runTest {
        val own = "https://tmdb-info.nuvio.invalid/meta/movie/tmdb%3A5.json"
        coEvery { info.title("movie", "tmdb:5", elseCinemeta = false) } returns null
        assertEquals(404, api.getMeta(own).code())
        coEvery { info.title("movie", "tmdb:5", elseCinemeta = false) } throws IllegalStateException("x")
        assertTrue(runCatching { api.getMeta(own) }.exceptionOrNull() is IOException)
        coVerify(exactly = 0) { addons.getMeta(any()) }
    }

    private fun about(title: String?) = TmdbEnrichment(
        localizedTitle = title, description = "About", genres = listOf("Drama"), backdrop = "b", logo = "l", poster = "p",
        directorMembers = listOf(MetaCastMember("D", "Director", null, 3)), writerMembers = emptyList(), castMembers = listOf(MetaCastMember("A", "Role", "photo", 4)),
        releaseInfo = "2020-2022", rating = 8.24, runtimeMinutes = 45, director = listOf("D"), writer = emptyList(), productionCompanies = emptyList(), networks = emptyList(),
        ageRating = "16", status = "Ended", countries = listOf("NL"), language = "nl", collectionId = null, collectionName = null
    )

    @Test
    fun `a series has its episodes in order, under the id add-ons with streams know`() {
        fun episode(title: String) = TmdbEpisodeEnrichment(title, "o", "t", "2020-01-02", 44, "sp")
        val meta = tmdbMeta(
            "series", "tmdb:7", "tt7", TmdbDetailsResponse(id = 7, name = "Show", firstAirDate = "2020-01-01"), about(null),
            mapOf((2 to 1) to episode("c"), (1 to 2) to episode("b"), (1 to 1) to episode("a"))
        )!!.toDomain()
        assertEquals("tmdb:7" to "tt7", meta.id to meta.imdbId)
        assertEquals("Show", meta.name)
        assertEquals(listOf("tt7:1:1", "tt7:1:2", "tt7:2:1"), meta.videos.map { it.id })
        assertEquals("a" to 44, meta.videos.first().title to meta.videos.first().runtime)
        assertEquals(8.2f, meta.imdbRating)
        assertEquals("16", meta.ageRating)
        assertEquals(listOf("D", "A"), meta.castMembers.map { it.name })
        assertNull(meta.behaviorHints?.defaultVideoId)
    }

    @Test
    fun `a film plays by its own id`() {
        val meta = tmdbMeta("movie", "tmdb:5", null, TmdbDetailsResponse(id = 5, title = "Film", releaseDate = "1999-01-01"), about("Film NL"), emptyMap())!!.toDomain()
        assertEquals("Film NL", meta.name)
        assertEquals("tmdb:5", meta.behaviorHints?.defaultVideoId)
        assertFalse(meta.videos.isNotEmpty())
        assertNull(tmdbMeta("movie", "tmdb:5", null, TmdbDetailsResponse(id = 5), about(null), emptyMap()))
    }
}
