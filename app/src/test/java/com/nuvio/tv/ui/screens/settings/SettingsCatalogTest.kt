package com.nuvio.tv.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCatalogTest {

    @Test
    fun `primary profile in advanced debug build sees every category in group order`() {
        val categories = visibleSettingsCategories(
            isPrimaryProfile = true,
            isEssentialMode = false,
            isDebugBuild = true
        )

        assertEquals(
            listOf(
                SettingsCategory.SEARCH,
                SettingsCategory.ACCOUNT,
                SettingsCategory.SHARING,
                SettingsCategory.HOME_HEADER,
                SettingsCategory.HOME_APPS,
                SettingsCategory.HOME_CONTINUE_WATCHING,
                SettingsCategory.HOME_ROWS,
                SettingsCategory.HOME_POSTERS,
                SettingsCategory.APPEARANCE,
                SettingsCategory.SIDE_MENU,
                SettingsCategory.DETAIL_PAGE,
                SettingsCategory.STREAM_LIST,
                SettingsCategory.AMBIENT,
                SettingsCategory.PLAYBACK,
                SettingsCategory.STREAM_SELECTION,
                SettingsCategory.AUDIO,
                SettingsCategory.SUBTITLES,
                SettingsCategory.SKIP_UP_NEXT,
                SettingsCategory.PICTURE,
                SettingsCategory.PLAYBACK_ADVANCED,
                SettingsCategory.ADDONS,
                SettingsCategory.MEDIA_SERVERS,
                SettingsCategory.DEBRID,
                SettingsCategory.USENET,
                SettingsCategory.P2P,
                SettingsCategory.INFO_RATINGS,
                SettingsCategory.TRACKING,
                SettingsCategory.LIVE_TV,
                SettingsCategory.LIVE_CHANNELS,
                SettingsCategory.LIVE_GUIDE,
                SettingsCategory.LIVE_WATCHING,
                SettingsCategory.RECORDINGS,
                SettingsCategory.ON_DEMAND,
                SettingsCategory.SPORTS,
                SettingsCategory.CALENDAR,
                SettingsCategory.PARENTAL,
                SettingsCategory.YOUTUBE,
                SettingsCategory.MUSIC,
                SettingsCategory.MUSIC_ACCOUNTS,
                SettingsCategory.DEFAULT_LAUNCHER,
                SettingsCategory.LAUNCHER_BUTTONS,
                SettingsCategory.GENERAL,
                SettingsCategory.VPN,
                SettingsCategory.PERFORMANCE,
                SettingsCategory.UPDATES,
                SettingsCategory.ABOUT,
                SettingsCategory.DEBUG
            ),
            categories
        )
    }

    @Test
    fun `secondary profile does not see account or profiles`() {
        val categories = visibleSettingsCategories(
            isPrimaryProfile = false,
            isEssentialMode = false,
            isDebugBuild = false
        )

        assertFalse(SettingsCategory.ACCOUNT in categories)
        assertFalse(SettingsCategory.PROFILES in categories)
        assertEquals(listOf(SettingsCategory.SEARCH, SettingsCategory.SHARING), categories.take(2))
    }

    @Test
    fun `debug is hidden in release builds and in essential mode`() {
        assertFalse(SettingsCategory.DEBUG in visibleSettingsCategories(true, isEssentialMode = false, isDebugBuild = false))
        assertFalse(SettingsCategory.DEBUG in visibleSettingsCategories(true, isEssentialMode = true, isDebugBuild = true))
    }

    @Test
    fun `essential mode leaves out the pages with only fine tuning`() {
        val essential = visibleSettingsCategories(true, isEssentialMode = true, isDebugBuild = false)
        listOf(SettingsCategory.HOME_POSTERS, SettingsCategory.DETAIL_PAGE, SettingsCategory.STREAM_LIST, SettingsCategory.AUDIO, SettingsCategory.P2P, SettingsCategory.PERFORMANCE).forEach { assertFalse(it in essential) }
        assertTrue(SettingsCategory.HOME_HEADER in essential)
        assertTrue(SettingsCategory.PLAYBACK in essential)
    }

    @Test
    fun `updates is hidden in builds that cannot update themselves`() {
        assertFalse(SettingsCategory.UPDATES in visibleSettingsCategories(true, isEssentialMode = false, isDebugBuild = false, hasInAppUpdates = false))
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
            isPrimaryProfile = true,
            isEssentialMode = false,
            isDebugBuild = true
        )
        val dividerBefore = categories.indices.filter { categories.startsNewGroup(it) }.map { categories[it] }

        assertEquals(
            listOf(
                SettingsCategory.ACCOUNT,
                SettingsCategory.HOME_HEADER,
                SettingsCategory.APPEARANCE,
                SettingsCategory.PLAYBACK,
                SettingsCategory.ADDONS,
                SettingsCategory.LIVE_TV,
                SettingsCategory.YOUTUBE,
                SettingsCategory.DEFAULT_LAUNCHER,
                SettingsCategory.GENERAL
            ),
            dividerBefore
        )
        assertFalse(categories.startsNewGroup(0))
    }

    @Test
    fun `secondary profile rail starts without a divider`() {
        val categories = visibleSettingsCategories(
            isPrimaryProfile = false,
            isEssentialMode = true,
            isDebugBuild = false
        )
        assertFalse(categories.startsNewGroup(0))
        assertTrue(categories.startsNewGroup(categories.indexOf(SettingsCategory.ADDONS)))
    }

    @Test
    fun `watch party shows in the phone view only, for every profile, while available`() {
        listOf(true, false).forEach { primary ->
            fun shown(available: Boolean, mobile: Boolean) = SettingsCategory.WATCH_PARTY in visibleSettingsCategories(
                primary, isEssentialMode = false, isDebugBuild = false, isWatchPartyAvailable = available, isMobileView = mobile
            )
            assertTrue(shown(available = true, mobile = true))
            assertFalse(shown(available = false, mobile = true))
            assertFalse(shown(available = true, mobile = false))
        }
        assertEquals(
            listOf(SettingsCategory.SEARCH, SettingsCategory.ACCOUNT, SettingsCategory.SHARING, SettingsCategory.WATCH_PARTY),
            visibleSettingsCategories(true, isEssentialMode = false, isDebugBuild = false, isWatchPartyAvailable = true, isMobileView = true).take(4)
        )
    }

    private fun allCombinations(): List<List<SettingsCategory>> =
        listOf(true, false).flatMap { primary ->
            listOf(true, false).flatMap { essential ->
                listOf(true, false).flatMap { debug ->
                    listOf(true, false).flatMap { watchParty ->
                        listOf(true, false).map { mobile ->
                            visibleSettingsCategories(
                                primary, essential, debug, isWatchPartyAvailable = watchParty, isMobileView = mobile
                            )
                        }
                    }
                }
            }
        }

    @Test
    fun `with tabs the menu lists each group once and every page is a tab of its group`() {
        allCombinations().forEach { pages ->
            val menu = pages.menuItems(tabs = true)
            assertEquals(pages.map { it.group }.distinct(), menu.map { it.group })
            pages.forEach { page ->
                assertTrue(pages.menuItemOf(page, tabs = true) in menu)
                val tabs = pages.tabsWith(page, tabs = true)
                if (tabs.isEmpty()) assertEquals(1, pages.count { it.group == page.group }) else assertTrue(page in tabs)
            }
        }
    }

    @Test
    fun `without tabs the menu lists every page`() {
        allCombinations().forEach { pages ->
            assertEquals(pages, pages.menuItems(tabs = false))
            pages.forEach { page ->
                assertEquals(page, pages.menuItemOf(page, tabs = false))
                assertTrue(pages.tabsWith(page, tabs = false).isEmpty())
            }
        }
    }
}
