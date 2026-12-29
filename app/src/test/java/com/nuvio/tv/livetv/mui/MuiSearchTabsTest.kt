package com.nuvio.tv.livetv.mui

import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge
import com.nuvio.tv.livetv.ui.SearchScope
import com.nuvio.tv.livetv.ui.onMenu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MuiSearchTabsTest {
    private val everything = SearchScope(live = true, catalog = true, onDemand = true, nuTube = true, music = true)

    @Test
    fun `Music is left out when its page is off`() {
        val settings = LiveTvSettings(sideMenuHidden = SideMenuPages.MUSIC)
        assertFalse(MuiSearchTab.MUSIC in tabsFor(settings))
        assertEquals(everything.copy(music = false), everything.onMenu(settings))
        assertTrue(MuiSearchTab.MUSIC in tabsFor(LiveTvSettings()))
    }

    @Test
    fun `nuTube is left out when it is off the side menu`() {
        val settings = LiveTvSettings(sideMenuHidden = SideMenuPages.YOUTUBE)
        assertFalse(MuiSearchTab.NUTUBE in tabsFor(settings))
        assertEquals(everything.copy(nuTube = false), everything.onMenu(settings))
    }

    private val all = LiveTvSettings(showInSidebar = true, onDemandEnabled = true)

    @Test
    fun `a source turned off has no tab and is not in Everything, and comes back`() {
        val off = toggleSearchPlace(toggleSearchPlace(all, MuiSearchTab.LIVE), MuiSearchTab.MUSIC)
        assertEquals(listOf(MuiSearchTab.EVERYTHING, MuiSearchTab.ON_DEMAND, MuiSearchTab.CATALOG, MuiSearchTab.NUTUBE), tabsFor(off))
        assertEquals(everything.copy(live = false, music = false), everythingScope(off))
        assertEquals(everything, everythingScope(toggleSearchPlace(toggleSearchPlace(off, MuiSearchTab.MUSIC), MuiSearchTab.LIVE)))
    }

    @Test
    fun `a search from the guide opens on Everything when Live TV is turned off`() {
        assertEquals(MuiSearchTab.LIVE, muiSearchStartTab(LiveTvSearchBridge.GUIDE, all.copy(searchStartGuide = MuiSearchTab.LIVE)))
        val off = toggleSearchPlace(all.copy(searchStartGuide = MuiSearchTab.LIVE), MuiSearchTab.LIVE)
        assertEquals(MuiSearchTab.EVERYTHING, muiSearchStartTab(LiveTvSearchBridge.GUIDE, off))
    }

    @Test
    fun `search never ends up with nothing to look through`() {
        val onlyNuTube = (searchPlaces(all) - MuiSearchTab.NUTUBE).fold(all, ::toggleSearchPlace)
        assertEquals(listOf(MuiSearchTab.NUTUBE), searchedPlaces(onlyNuTube))
        val hidden = onlyNuTube.copy(sideMenuHidden = SideMenuPages.YOUTUBE)
        assertEquals(searchPlaces(hidden), searchedPlaces(hidden))
    }

    @Test
    fun `Live TV and On Demand are left out when their pages are off`() {
        val off = LiveTvSettings(showInSidebar = false, onDemandEnabled = false)
        assertEquals(listOf(MuiSearchTab.EVERYTHING, MuiSearchTab.CATALOG, MuiSearchTab.NUTUBE, MuiSearchTab.MUSIC), tabsFor(off))
        assertEquals(everything.copy(live = false, onDemand = false), everythingScope(off))
    }

    @Test
    fun `OK on a settings row goes to the next choice and round to the first`() {
        val looks = listOf("posters", "cards", "list")
        assertEquals("cards", looks.after("posters"))
        assertEquals("posters", looks.after("list"))
        assertEquals("posters", looks.after("gone"))
    }
}
