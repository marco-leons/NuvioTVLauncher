package com.nuvio.tv.core.today

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkHost
import com.nuvio.tv.profileManagerMock
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TodaySettingsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val profile = MutableStateFlow(1)
    private val profiles = profileManagerMock(profile)
    private fun settings() = TodaySettings(context, { profiles })

    @Test
    fun `each profile has its own parts and sites, and they stay`() = runBlocking {
        settings().update { it.copy(hidden = setOf("NEWS"), sites = listOf(NewsSite("NOS", "https://nos"))) }
        profile.value = 2
        assertTrue(settings().choices.first().shows(TodayPart.NEWS))
        profile.value = 1
        assertFalse(settings().choices.first().shows(TodayPart.NEWS))
        assertEquals("NOS", settings().choices.first().sites.single().name)
        settings().removeProfile(1)
        assertEquals(TodayChoices(), settings().choices.first())
    }

    @Test
    fun `a drive goes with its place and its home`() = runBlocking {
        val home = Spot("Home", 52.0, 5.0)
        val work = Spot("Work", 52.3, 4.9)
        val settings = settings()
        settings.updateTravel { TravelChoices(home, listOf(work)).let { it.copy(drives = mapOf(it.driveKey(work) to Drive(30, 40, 0))) } }
        assertNotNull(settings.travel.first().drive(work))
        settings.updateTravel { it.copy(home = home.copy(lat = 51.0)) }
        assertNull(settings.travel.first().drive(work))
        assertTrue(settings.travel.first().drives.isEmpty())
    }

    @Test
    fun `a phone's change is on the TV, and the phones hear of it`() = runBlocking {
        val host = mockk<PhoneLinkHost>(relaxed = true)
        val lists = SharedLists(context, { host })
        val feature = ListsFeature { lists }
        val answer = feature.onMessage(SharedLists.CHANGE, ListChange("SHOPPING", add = "Milk").toBody(), mockk())!!
        assertEquals("Milk", houseLists(answer).shopping.single().text)
        assertEquals(lists.lists.value, houseLists(feature.onMessage(SharedLists.GET, JsonObject(emptyMap()), mockk())!!))
        verify(exactly = 1) { host.send(SharedLists.STATE, any()) }
        // Kept for the next start.
        assertEquals("Milk", SharedLists(context, { host }).lists.value.shopping.single().text)
        assertThrows(PhoneLinkException::class.java) { runBlocking { feature.onMessage(SharedLists.CHANGE, JsonObject(mapOf("add" to JsonPrimitive(1))), mockk()) } }
        Unit
    }
}
