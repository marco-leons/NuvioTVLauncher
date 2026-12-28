package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.livetv.calendar.SideMenuPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCatalogTest {

    @Test
    fun `an advanced debug build sees every category in group order`() {
        val categories = visibleSettingsCategories(
            isEssentialMode = false,
            isDebugBuild = true
        )

        assertEquals(
            listOf(
                SettingsCategory.SEARCH,
                SettingsCategory.SHARING,
                SettingsCategory.APPEARANCE,
                SettingsCategory.LAYOUT,
                SettingsCategory.SIDE_MENU,
                SettingsCategory.DEFAULT_LAUNCHER,
                SettingsCategory.CONTENT_DISCOVERY,
                SettingsCategory.INTEGRATION,
                SettingsCategory.PLAYBACK,
                SettingsCategory.HOME_PAGE,
                SettingsCategory.APPS_PAGE,
                SettingsCategory.RECORDINGS_PAGE,
                SettingsCategory.DOWNLOADS_PAGE,
                SettingsCategory.RADIO_PAGE,
                SettingsCategory.DISCOVER,
                SettingsCategory.LIVE_TV,
                SettingsCategory.SPORTS,
                SettingsCategory.YOUTUBE,
                SettingsCategory.MUSIC,
                SettingsCategory.ON_DEMAND,
                SettingsCategory.CALENDAR,
                SettingsCategory.LAUNCHER_BUTTONS,
                SettingsCategory.VPN,
                SettingsCategory.ADVANCED,
                SettingsCategory.ABOUT,
                SettingsCategory.DEBUG
            ),
            categories
        )
    }

    @Test
    fun `debug is hidden in release builds and in essential mode`() {
        assertFalse(SettingsCategory.DEBUG in visibleSettingsCategories(isEssentialMode = false, isDebugBuild = false))
        assertFalse(SettingsCategory.DEBUG in visibleSettingsCategories(isEssentialMode = true, isDebugBuild = true))
    }

    @Test
    fun `experience never appears in the rail`() {
        allCombinations().forEach { categories ->
            assertFalse(SettingsCategory.EXPERIENCE in categories)
        }
    }

    @Test
    fun `about is the last regular category`() {
        allCombinations().forEach { categories ->
            val withoutDebug = categories - SettingsCategory.DEBUG
            assertEquals(SettingsCategory.ABOUT, withoutDebug.last())
        }
    }

    @Test
    fun `each group is contiguous in every configuration`() {
        allCombinations().forEach { categories ->
            val groupRuns = categories.map { it.group }.fold(mutableListOf<SettingsRailGroup>()) { runs, group ->
                if (runs.lastOrNull() != group) runs.add(group)
                runs
            }
            assertEquals(groupRuns.distinct(), groupRuns)
        }
    }

    @Test
    fun `dividers are placed only where the group changes`() {
        val categories = visibleSettingsCategories(
            isEssentialMode = false,
            isDebugBuild = true
        )
        val dividerBefore = categories.indices.filter { categories.startsNewGroup(it) }.map { categories[it] }

        assertEquals(
            listOf(
                SettingsCategory.CONTENT_DISCOVERY,
                SettingsCategory.HOME_PAGE,
                SettingsCategory.LAUNCHER_BUTTONS
            ),
            dividerBefore
        )
        assertFalse(categories.startsNewGroup(0))
    }

    @Test
    fun `the rail starts without a divider`() {
        val categories = visibleSettingsCategories(
            isEssentialMode = true,
            isDebugBuild = false
        )
        assertFalse(categories.startsNewGroup(0))
        assertTrue(categories.startsNewGroup(categories.indexOf(SettingsCategory.CONTENT_DISCOVERY)))
    }

    @Test
    fun `watch party shows only while available`() {
        assertEquals(
            listOf(SettingsCategory.SEARCH, SettingsCategory.SHARING, SettingsCategory.WATCH_PARTY),
            visibleSettingsCategories(isEssentialMode = false, isDebugBuild = false, isWatchPartyAvailable = true).take(3)
        )
        assertFalse(SettingsCategory.WATCH_PARTY in visibleSettingsCategories(isEssentialMode = false, isDebugBuild = false))
    }

    @Test
    fun `notifications are for phones and tablets only`() {
        assertFalse(SettingsCategory.NOTIFICATIONS in visibleSettingsCategories(isEssentialMode = false, isDebugBuild = false))
        listOf(true, false).forEach { essential ->
            assertTrue(SettingsCategory.NOTIFICATIONS in visibleSettingsCategories(essential, isDebugBuild = false, isPhone = true))
        }
    }

    private fun allCombinations(): List<List<SettingsCategory>> =
        listOf(true, false).flatMap { essential ->
            listOf(true, false).flatMap { debug ->
                listOf(true, false).flatMap { watchParty ->
                    listOf(true, false).map { phone -> visibleSettingsCategories(essential, debug, watchParty, phone) }
                }
            }
        }

    @Test
    fun `the pages follow the side menu, then the ones off it, then the rest`() {
        val order = visibleSettingsCategories(isEssentialMode = false, isDebugBuild = false)
            .inMenuOrder(listOf(SideMenuPages.MUSIC, SideMenuPages.HOME, SideMenuPages.SEARCH, SideMenuPages.LIVE_TV))
        assertEquals(listOf(SettingsCategory.SEARCH, SettingsCategory.MUSIC, SettingsCategory.HOME_PAGE, SettingsCategory.LIVE_TV), order.take(4))
        assertTrue(SettingsCategory.SPORTS in order && SettingsCategory.RADIO_PAGE !in order) // Radio's settings are linked from Music's
        assertTrue(order.indexOf(SettingsCategory.SPORTS) < order.indexOf(SettingsCategory.SHARING))
        assertEquals(1, order.indices.count { order.startsNewGroup(it) && order[it].group == SettingsRailGroup.PERSONAL })
    }

    @Test
    fun `a phone's list has no entries that only lead to a page`() {
        assertTrue(visibleSettingsCategories(isEssentialMode = false, isDebugBuild = false, isPhone = true).none { it.linkOnly })
    }
}
