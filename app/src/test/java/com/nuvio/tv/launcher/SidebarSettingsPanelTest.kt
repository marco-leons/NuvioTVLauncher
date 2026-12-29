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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.ui.components.LocalNarrowMenu
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.screens.settings.HomeSettingsGroups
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
        icon("Integrations")
        press(Key.DirectionCenter)
        compose.onNode(isFocused()).assert(hasText("First of INTEGRATION"))
        press(Key.DirectionLeft)
        icon("Integrations")
    }

    @Test fun `it takes a third of the screen and pushes the page over by as much`() {
        show()
        assertEquals(320f, pageLeft().value, 0.5f)
    }

    @Test fun `the icons keep the menu's size and scroll, in both menus`() {
        show(modern = true)
        assertEquals(48f, compose.onNode(isFocused()).getUnclippedBoundsInRoot().run { right - left }.value, 0.5f)
        repeat(30) { press(Key.DirectionDown) }
        icon("Search Settings")
        assertEquals(48f, compose.onNode(isFocused()).getUnclippedBoundsInRoot().run { right - left }.value, 0.5f)
    }

    @Test fun `the pages keep the menu's order, between what matters most and the rest, and apps go away`() {
        val entries = popOutEntries(testMenu(), visible)
        assertEquals(
            listOf("SHARING", "APPEARANCE", "PLAYBACK", "CONTENT_DISCOVERY", "INTEGRATION", "home", "discover", "search", "library", "apps", "calendar", "livetv", "sports", "youtube", "music"),
            entries.filter { it.app == null }.map { it.id }.take(15)
        )
        assertTrue(entries.single { it.app != null }.id, !entries.single { it.app != null }.added)
        val left = visible.filter { c -> entries.none { it.id == popOutEntryOf(c) } }
        assertEquals("every part of Settings has an icon", listOf(SettingsCategory.SEARCH), left)
        assertEquals("every page has one, but Radio is with Music", SideMenuPages.DEFAULT_ORDER.toSet() - SideMenuPages.RADIO, entries.mapNotNull { it.page }.toSet())
        SideMenuPages.DEFAULT_ORDER.forEach { assertTrue(it, SidebarPageMenuRequest.routeOf(it) != null) }
        show()
        compose.onAllNodesWithContentDescriptionSpotify().assertCountEquals(0)
    }

    @Test fun `Radio has its own settings while it is in the menu, and is with Music when it isn't`() {
        val with = testMenu() + DrawerItem(route = RADIO_MENU_ROUTE, label = "Radio", icon = Icons.Default.Home)
        assertEquals(1, popOutEntries(with, visible).count { it.id == SideMenuPages.RADIO })
        assertEquals(SideMenuPages.RADIO, popOutEntryAt(SideMenuPages.RADIO, with))
        assertEquals(0, popOutEntries(testMenu(), visible).count { it.id == SideMenuPages.RADIO })
        assertEquals(SideMenuPages.MUSIC, popOutEntryAt(SideMenuPages.RADIO, testMenu()))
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
