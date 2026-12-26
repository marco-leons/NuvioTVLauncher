package com.nuvio.tv.ui.screens.discover

import com.nuvio.tv.core.discover.DiscoverListLook
import com.nuvio.tv.core.discover.DiscoverListPick
import com.nuvio.tv.core.discover.DiscoverListPicker
import com.nuvio.tv.core.discover.DiscoverListSearch
import com.nuvio.tv.core.discover.DiscoverMood
import com.nuvio.tv.core.discover.DiscoverPicksFinder
import com.nuvio.tv.core.discover.DiscoverSpareTime
import com.nuvio.tv.domain.model.DiscoverPick
import com.nuvio.tv.domain.model.LibraryEntry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverPickForMeViewModelTest {
    private val picker = mockk<DiscoverListPicker>()
    private val model by lazy { DiscoverPickForMeViewModel(picker, mockk<DiscoverPicksFinder>(relaxed = true)) }
    private val state get() = model.state.value

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun lists(titles: Int, answered: Boolean = true, fits: Boolean = true) {
        var next = 0
        coEvery { picker.search(any(), any(), any()) } returns DiscoverListSearch(List(titles) { mockk<LibraryEntry>() }) { some ->
            DiscoverListLook(if (answered) some.size else 0, if (fits && answered) some.map { DiscoverListPick(DiscoverPick(++next, false, "Film $next"), 90, true, -next.toDouble()) } else emptyList())
        }
    }

    private fun answer(mood: DiscoverMood? = null) {
        model.pressTime(DiscoverSpareTime.TWO_HOURS)
        model.pressMood(mood)
    }

    @Test
    fun `it shows three, then the rest, and keeps them on screen when there are no more`() {
        lists(4)
        model.setFamily(family = false, kids = true)
        answer(DiscoverMood.LAUGH)
        coVerify { picker.search(DiscoverSpareTime.TWO_HOURS, DiscoverMood.LAUGH, true) }
        assertEquals(DiscoverPickStep.PICKS, state.step)
        assertEquals(listOf(1, 2, 3), state.picks.map { it.pick.tmdbId })
        assertTrue(state.more)
        model.threeMore()
        assertEquals(listOf(4), state.picks.map { it.pick.tmdbId })
        assertFalse(state.more)
        model.threeMore()
        assertEquals(listOf(4), state.picks.map { it.pick.tmdbId })
    }

    @Test
    fun `nothing fitting, empty lists and no connection each say so on the question`() {
        lists(4, fits = false)
        answer()
        assertEquals(DiscoverPickProblem.NOTHING_FITS, state.problem)
        lists(4, answered = false)
        answer()
        assertEquals(DiscoverPickProblem.NO_ANSWER, state.problem)
        coEvery { picker.search(any(), any(), any()) } returns null
        answer()
        assertEquals(DiscoverPickProblem.EMPTY_LISTS, state.problem)
        assertEquals(DiscoverPickStep.MOOD, state.step)
        assertFalse(state.loading)
    }

    @Test
    fun `Back goes from the titles to the mood to the time, and then leaves`() {
        lists(3)
        answer()
        assertTrue(model.back())
        assertEquals(DiscoverPickStep.MOOD, state.step)
        assertTrue(model.back())
        assertEquals(DiscoverPickStep.TIME, state.step)
        assertFalse(model.back())
    }
}
