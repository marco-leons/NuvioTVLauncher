package com.nuvio.tv.launcher

import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.Icons
import com.nuvio.tv.RADIO_MENU_ROUTE
import com.nuvio.tv.DrawerItem
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.ui.components.LocalNarrowMenu
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.screens.settings.HomeSettingsGroups
import com.nuvio.tv.ui.screens.settings.LayoutSection
import com.nuvio.tv.ui.screens.settings.LiveTvPage
import com.nuvio.tv.ui.screens.settings.PopOutPartRows
import com.nuvio.tv.ui.screens.settings.SettingsSearchDestination
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.screens.settings.LayoutSettingsUiState
import com.nuvio.tv.ui.screens.settings.PanelRow
import com.nuvio.tv.ui.screens.settings.PanelSwitch
import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.ui.screens.settings.visibleSettingsCategories
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** The settings that come out of the side menu: its icons, with the settings of the highlighted one beside them. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SidebarSettingsPanelTest {
    @get:Rule val compose = createComposeRule()
    private var closed by mutableStateOf(false)
    private val pages = mutableListOf<String>()
    private val visible = visibleSettingsCategories(isEssentialMode = false, isDebugBuild = false)

    /** Over a page that is pushed over by it. */
    private fun show(asked: String = SideMenuPages.HOME, modern: Boolean = false, rows: @Composable (PopOutEntry, FocusRequester) -> Unit = { entry, first ->
        PanelRow("First of ${entry.id}", Modifier.focusRequester(first), "Guide") {}
        PanelSwitch("Info Panel", true) {}
    }) {
        val entries = popOutEntries(testMenu(), visible)
        compose.setContent {
            NuvioTheme {
                Box(Modifier.fillMaxSize().besidePanel(0.dp).testTag("page"))
                if (!closed) PopOutFrame({ closed = true }) {
                    PopOut(entries, modern, asked, { pages += it }) { entry, _, first, _ -> ScrollingRows { rows(entry, first) } }
                }
            }
        }
        settle()
    }

    private fun pageLeft() = compose.onNodeWithTag("page").getUnclippedBoundsInRoot().left

    private fun settle() {
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isDialog()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun back() {
        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun icon(name: String) = compose.onNode(isFocused()).assert(hasContentDescription(name))

    @Test fun `it opens on the icon of the page, whose settings are beside it`() {
        show()
        icon("Home")
        compose.onAllNodesWithText("First of home").assertCountEquals(1)
        assertTrue(pages.isEmpty())
    }

    @Test fun `Right goes into the settings and brings the page up, Back goes to the icon and then away`() {
        show()
        press(Key.DirectionRight)
        compose.onNode(isFocused()).assert(hasText("First of home"))
        assertEquals(listOf(SideMenuPages.HOME), pages)
        back()
        icon("Home")
        back()
        assertTrue(closed)
        assertEquals(0f, pageLeft().value, 0.5f)
    }

    @Test fun `going along the icons changes the settings beside them`() {
        show()
        press(Key.DirectionDown)
        icon("Discover")
        compose.onAllNodesWithText("First of discover").assertCountEquals(1)
        repeat(2) { press(Key.DirectionUp) }
        icon("Appearance")
        press(Key.DirectionCenter)
        compose.onNode(isFocused()).assert(hasText("First of APPEARANCE"))
        press(Key.DirectionLeft)
        icon("Appearance")
    }

    @Test fun `it takes a third of the screen and pushes the page over by as much`() {
        show()
        assertEquals(320f, pageLeft().value, 0.5f)
    }

    @Test fun `the arrow is under the pages, and brings the other settings over the whole screen`() {
        show(modern = true)
        assertEquals(42f, compose.onNode(isFocused()).getUnclippedBoundsInRoot().run { right - left }.value, 0.5f)
        repeat(20) { press(Key.DirectionDown) }
        icon("All Other Settings")
        compose.onNodeWithText("First of MORE").assertExists()
        press(Key.DirectionCenter)
        icon("Account & Profiles")
        assertTrue(compose.onNodeWithText("First of SHARING").getUnclippedBoundsInRoot().run { right - left }.value > 700f)
        compose.onAllNodes(hasContentDescription("Home")).assertCountEquals(0)
        press(Key.DirectionCenter)
        compose.onNode(isFocused()).assert(hasText("First of SHARING"))
        back()
        icon("Account & Profiles")
        repeat(20) { press(Key.DirectionDown) }
        icon("Search Settings")
        back()
        icon("All Other Settings")
        assertEquals(320f, pageLeft().value, 0.5f)
        back()
        assertTrue(closed)
    }

    @Test fun `the up arrow goes back to the pages`() {
        show("VPN")
        icon("VPN")
        repeat(20) { press(Key.DirectionUp) }
        icon("Back to Your Pages")
        press(Key.DirectionCenter)
        icon("All Other Settings")
    }

    @Test fun `a part opens in its page's place, and Back goes to the row it came from`() {
        var go: (String) -> Unit = {}
        val entries = popOutEntries(testMenu(), visible)
        compose.setContent {
            NuvioTheme {
                if (!closed) PopOutFrame({ closed = true }) {
                    PopOut(entries, false, LAUNCHER_ENTRY, { pages += it }) { entry, _, first, to ->
                        go = to
                        ScrollingRows { if (entry.id == LAUNCHER_ENTRY) PopOutPartRows(LAUNCHER_ENTRY, first, to) else PanelRow("First of ${entry.id}", Modifier.focusRequester(first), "") {} }
                    }
                }
            }
        }
        settle()
        press(Key.DirectionRight)
        compose.onNode(isFocused()).assert(hasText("Sidebar"))
        repeat(2) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        compose.onNode(isFocused()).assert(hasText("First of NOW_PLAYING"))
        back()
        compose.onNode(isFocused()).assert(hasText("Now Playing"))
        compose.runOnUiThread { go(PopOutPart.LIVE_SETUP.id) }
        settle()
        assertEquals("the page comes up beside its parts", listOf(SideMenuPages.LIVE_TV), pages)
        press(Key.DirectionLeft)
        icon("Live TV")
    }

    @Test fun `what has moved is found where it is now`() {
        fun at(category: SettingsCategory, section: String?, page: LiveTvPage? = null) = popOutEntryOf(category, SettingsSearchDestination(category, section, page))
        assertEquals("CARD_DEPTH", at(SettingsCategory.LAYOUT, LayoutSection.CARD_DEPTH.name))
        assertEquals("LAYOUT", at(SettingsCategory.LAYOUT, LayoutSection.STREAMS.name))
        assertEquals("LIVE_SETUP", at(SettingsCategory.LIVE_TV, "sources", LiveTvPage.MAIN))
        assertEquals("LIVE_SAFETY", at(SettingsCategory.LIVE_TV, "parental", LiveTvPage.MAIN))
        assertEquals("SIDE_MENU", popOutEntryOf(SettingsCategory.SIDE_MENU))
        val ids = popOutEntries(testMenu(), visible).map { it.id }
        assertEquals("no id is there twice", ids.distinct(), ids)
    }

    @Test fun `the pages keep the menu's order under Launcher and Appearance, the rest is behind the arrow, and apps go away`() {
        val entries = popOutEntries(testMenu(), visible)
        assertEquals(
            listOf("LAUNCHER", "APPEARANCE", "home", "discover", "search", "apps", "calendar", "livetv", "sports", "youtube", "music"),
            entries.filter { it.app == null && !it.low && it.parent == null }.map { it.id }
        )
        assertEquals(
            listOf(
                "SHARING", "PLAYBACK", "CONTENT_DISCOVERY", "INTEGRATION", "LAYOUT", "LAUNCHER_BUTTONS", "VPN"
            ),
            entries.filter { it.low }.map { it.id }.take(7)
        )
        assertEquals(
            "the pages that aren't in the menu have a group of their own", setOf("ondemand", "recordings", "downloads", "radio"), entries.filter { it.low && it.page != null }.map { it.id }.toSet()
        )
        assertEquals(listOf("ADVANCED", "ABOUT"), entries.filter { it.low }.map { it.id }.takeLast(2))
        assertTrue(entries.filter { it.app != null }.none { it.added })
        val left = visible.filter { c -> entries.none { it.id == popOutEntryOf(c) } }
        assertEquals("every part of Settings has an icon", listOf(SettingsCategory.SEARCH), left)
        assertEquals("every page has one, but Library has none while it is in the menu", SideMenuPages.DEFAULT_ORDER.toSet() - SideMenuPages.LIBRARY, entries.mapNotNull { it.page }.toSet())
        SideMenuPages.DEFAULT_ORDER.forEach { assertTrue(it, SidebarPageMenuRequest.routeOf(it) != null) }
        show()
        compose.onAllNodesWithContentDescriptionSpotify().assertCountEquals(0)
    }

    @Test fun `Radio's settings are with Music, also while it is in the menu`() {
        val with = testMenu() + DrawerItem(route = RADIO_MENU_ROUTE, label = "Radio", icon = Icons.Default.Home)
        assertEquals(0, popOutEntries(with, visible).count { it.page == SideMenuPages.RADIO })
        assertEquals(SideMenuPages.MUSIC, popOutEntryAt(SideMenuPages.RADIO))
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteractionsProvider.onAllNodesWithContentDescriptionSpotify() = onAllNodes(hasContentDescription("Spotify"))

    @Test fun `the rows with the longest names fit in it`() {
        show { _, first ->
            Column { HomeSettingsGroups(LayoutSettingsUiState(), Modifier.focusRequester(first), canReorder = true, onOpen = {}, onEvent = {}) }
            listOf(
                R.string.sportsui_sx_t_only_games_on_my_channels, R.string.iptv_dvr_auto_skip, R.string.iptv_settings_play_straight_from_my_provider,
                R.string.sportsui_sx_t_scoring_alerts_for_my_teams
            ).forEach { SettingsToggleRow(stringResource(it), null, true, {}) }
        }
        press(Key.DirectionRight)
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `a menu opened from it has ordinary rows`() {
        var narrow = true
        show { _, first ->
            PanelRow("Opens On", Modifier.focusRequester(first), "Guide") {}
            NuvioMenuDialog("Pick One", onDismiss = {}) { narrow = LocalNarrowMenu.current }
        }
        assertEquals(false, narrow)
    }
}
