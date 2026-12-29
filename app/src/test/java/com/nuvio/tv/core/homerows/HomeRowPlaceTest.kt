package com.nuvio.tv.core.homerows

import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HomeRowPlaceTest {
    private val order = MutableStateFlow(listOf("a", "b", "c"))
    private val off = MutableStateFlow(emptyList<String>())
    private val follow = MutableStateFlow(true)
    private val layout = mockk<LayoutPreferenceDataStore> {
        every { homeCatalogOrderKeys } returns order
        every { disabledHomeCatalogKeys } returns off
        every { followAddonsOrder } returns follow
        coEvery { setHomeCatalogOrderKeys(any()) } answers { order.value = firstArg() }
        coEvery { setDisabledHomeCatalogKeys(any()) } answers { off.value = firstArg() }
        coEvery { setFollowAddonsOrder(any()) } answers { follow.value = firstArg() }
    }
    private val place = HomeRowPlace(layout, mockk(relaxed = true))

    @Test
    fun `a new row goes to the top when no place was asked for`() = runTest {
        place.putNew(listOf("x"))
        assertEquals(listOf("x", "a", "b", "c"), order.value)
        assertEquals("the add-ons' order stays", true, follow.value)
    }

    @Test
    fun `rows picked for a place go there one under the other, once each`() = runTest {
        off.value = listOf("x", "z")
        place.aim(HomeRowSpot("a", listOf("a", "b", "c")))
        place.putNew(listOf("x"))
        place.putNew(listOf("x"))
        place.putNew(listOf("y"))
        assertEquals(listOf("a", "x", "y", "b", "c"), order.value)
        assertEquals(listOf("z"), off.value)
        assertFalse(follow.value)
    }

    @Test
    fun `above the first row`() = runTest {
        place.aim(HomeRowSpot(null, listOf("a", "b", "c")))
        place.putNew(listOf("x"))
        place.putNew(listOf("y"))
        assertEquals(listOf("x", "y", "a", "b", "c"), order.value)
    }

    @Test
    fun `one taken off again leaves its place to the next`() = runTest {
        place.aim(HomeRowSpot("a", listOf("a", "b", "c")))
        place.putNew(listOf("x"))
        place.forget("x")
        place.putNew(listOf("y"))
        assertEquals(listOf("a", "y", "b", "c"), order.value)
        place.putNew(listOf("x"))
        assertEquals(listOf("a", "y", "x", "b", "c"), order.value)
    }

    @Test
    fun `undo puts it back where it was`() = runTest {
        place.forget("b")
        assertEquals(listOf("a", "c"), order.value)
        place.putBack("b", listOf("a", "b", "c"))
        assertEquals(listOf("a", "b", "c"), order.value)
    }
}
