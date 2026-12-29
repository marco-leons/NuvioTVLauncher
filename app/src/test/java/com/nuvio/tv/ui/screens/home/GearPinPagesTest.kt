package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.LiveUserState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GearPinPagesTest {
    private fun channel(key: String, group: String = "News") = LiveChannel(
        key = key, sourceId = "list", sourceName = "List", name = key, tvgId = null, tvgName = null, logo = null,
        groupId = group, group = group, number = 1, url = "http://example.com/$key"
    )

    @Test
    fun `every page can be pinned until it is switched off`() {
        assertEquals(GearPage.entries, GearPage.available(LiveTvSettings(), sportsOn = true, DiscoverLocation.IN_SEARCH))

        val off = GearPage.available(
            LiveTvSettings(showInSidebar = false, sideMenuHidden = SideMenuPages.withHidden("", SideMenuPages.MUSIC, off = true)),
            sportsOn = false,
            DiscoverLocation.OFF
        )
        val gone = setOf(GearPage.MUSIC, GearPage.RADIO, GearPage.LIVE_TV, GearPage.RECORDINGS, GearPage.SPORTS, GearPage.DISCOVER)
        assertEquals(GearPage.entries - gone, off)
    }

    @Test
    fun `only favorite channels that need no PIN are offered, in the favorites' order`() {
        val channels = listOf(channel("a"), channel("b"), channel("hidden"), channel("locked", "Kids"), channel("other"))
        val user = LiveUserState(favorites = listOf("b", "locked", "hidden", "a", "gone"), hiddenChannels = setOf("hidden"), lockedGroups = setOf("Kids"))
        assertEquals(listOf("b", "a"), favoriteChannels(channels, user, LiveTvSettings(parentalPin = "1234")).map { it.key })
        assertEquals(emptyList<LiveChannel>(), favoriteChannels(channels, user, LiveTvSettings(showInSidebar = false)))
    }

    @Test
    fun `an app's pin is told apart from the others`() {
        assertTrue(GearPinIds.isApp("com.netflix.ninja"))
        listOf("nuvio:music", "radio:1", "channel:x").forEach { assertFalse(GearPinIds.isApp(it)) }
    }
}
