package com.nuvio.tv.core.ratinglimit

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.apps.AppPin
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AgeLimitTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val profile = MutableStateFlow(1)
    private val ids = mockk<TmdbService> { coEvery { ensureTmdbId(any(), any()) } returns null }
    private val profiles = mockk<ProfileManager> { every { activeProfileId } returns profile }
    private val gate = RatingLimitGate(context, mockk<TmdbApi>(), ids, profiles)
    private val strictest = RatingLimit.entries.minBy { it.highest }
    private val loosest = RatingLimit.entries.maxBy { it.highest }

    @Before
    fun setUp() {
        mockkStatic(::ratingLimitGateOrNull)
        every { ratingLimitGateOrNull(any()) } returns gate
        gate.forgetAll()
    }

    @After
    fun tearDown() = unmockkAll()

    /** "G" fits every limit, "R" none, and null is a title without a rating. */
    private fun item(id: String, age: String?) = mockk<MetaPreview> {
        every { this@mockk.id } returns id
        every { apiType } returns "movie"
        every { imdbId } returns null
        every { ageRating } returns age
    }

    private fun page(items: List<MetaPreview>, more: Boolean, number: Int = 0) = CatalogRow(
        addonId = "a", addonName = "A", addonBaseUrl = "", catalogId = "c", catalogName = "C", type = ContentType.MOVIE,
        items = items, hasMore = more, currentPage = number
    )

    @Test
    fun `without a limit a list is untouched and nothing is looked up`() = runBlocking {
        val items = listOf(item("a", "R"), item("b", null))
        assertSame(items, items.withinAgeLimit(context))
        coVerify(exactly = 0) { ids.ensureTmdbId(any(), any()) }
    }

    @Test
    fun `a limited profile gets what fits, not what has no rating`() = runBlocking {
        gate.setLimit(1, strictest)
        assertEquals(listOf("a"), listOf(item("a", "G"), item("b", "R"), item("c", null)).withinAgeLimit(context).map { it.id })
        profile.value = 2
        assertEquals(2, listOf(item("b", "R"), item("c", null)).withinAgeLimit(context).size)
    }

    @Test
    fun `a rating found once is known by the title's id alone`() = runBlocking {
        gate.rating(RatedTitle("srv", "movie", ageRating = "G"))
        assertTrue(gate.fitsForSure(strictest, RatedTitle("srv", "movie")))
        assertFalse(gate.fitsForSure(strictest, RatedTitle("other", "movie")))
    }

    @Test
    fun `a page where little fits is read on`() = runBlocking {
        gate.setLimit(1, strictest)
        val asked = mutableListOf<Int>()
        val found = flowOf<NetworkResult<CatalogRow>>(NetworkResult.Success(page(listOf(item("x", "R")), more = true)))
            .withinAgeLimit(context) { row ->
                asked += row.currentPage
                flowOf(NetworkResult.Success(page(listOf(item("p${asked.size}", "G")), more = asked.size < 3, number = asked.size)))
            }.first() as NetworkResult.Success
        assertEquals(listOf(0, 1, 2), asked)
        assertEquals(listOf("p1", "p2", "p3"), found.data.items.map { it.id })
        assertEquals(3, found.data.currentPage)
        assertFalse(found.data.hasMore)
    }

    @Test
    fun `only going to a looser profile needs the PIN`() = runBlocking {
        mockkObject(AppPin)
        coEvery { AppPin.awaitSet(any()) } returns true
        gate.setLimit(1, loosest)
        gate.setLimit(2, strictest)
        assertFalse(ageLimitNeedsPin(context, 2))
        assertTrue(ageLimitNeedsPin(context, 3))
        profile.value = 3
        assertFalse(ageLimitNeedsPin(context, 2))
        profile.value = 2
        assertTrue(ageLimitNeedsPin(context, 1))
    }
}
