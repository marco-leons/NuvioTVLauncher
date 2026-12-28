package com.nuvio.tv.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.components.LocalNarrowMenu
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.screens.settings.HomeRows
import com.nuvio.tv.ui.screens.settings.LayoutSettingsUiState
import com.nuvio.tv.ui.screens.settings.PAGES_WITH_SETTINGS
import com.nuvio.tv.ui.screens.settings.PanelRow
import com.nuvio.tv.ui.screens.settings.PanelSwitch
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

/** Holding OK on a page in the side menu: its settings at the edge of the screen. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SidebarSettingsPanelTest {
    @get:Rule val compose = createComposeRule()
    private var done by mutableStateOf("")

    /** The panel over a page that is pushed over by it. */
    private fun show(name: String = "Live TV", rows: @Composable (FocusRequester) -> Unit) {
        compose.setContent {
            NuvioTheme {
                Box(Modifier.fillMaxSize().besidePanel(0.dp).testTag("page"))
                if (done != "all") SidebarPanel(
                    name, canMove = true,
                    onMove = { done = "move" }, onHide = { done = "hide" }, onAppearance = { done = "look" }, onAll = { done = "all" }, onClose = { done = "close" }
                ) { first, _ ->
                    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
                    rows(first)
                }
            }
        }
        settle()
    }

    private fun showSimple() = show { first ->
        PanelRow("Opens On", Modifier.focusRequester(first), "Guide") {}
        PanelSwitch("Info Panel", true, note = R.string.panel_note_live_info) {}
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

    @Test fun `it opens on the first setting, with Appearance, All Settings, Move and Hide at the bottom`() {
        showSimple()
        compose.onNode(isFocused()).assert(hasText("Opens On"))
        repeat(2) { press(Key.DirectionDown) }
        compose.onNode(isFocused()).assert(hasText("Appearance"))
        press(Key.DirectionDown)
        compose.onNode(isFocused()).assert(hasText("All Settings"))
        press(Key.DirectionDown)
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        assertEquals("move", done)
    }

    @Test fun `it takes a quarter of the screen and pushes the page over by as much`() {
        showSimple()
        assertEquals(240f, pageLeft().value, 0.5f)
    }

    @Test fun `closing it slides the page back first`() {
        showSimple()
        repeat(3) { press(Key.DirectionDown) }
        compose.mainClock.autoAdvance = false
        compose.onNode(isDialog()).performKeyInput { pressKey(Key.DirectionCenter) } // All Settings
        val steps = (1..12).map { compose.mainClock.advanceTimeBy(32); SidebarPanelPush.share to done }
        assertTrue("$steps", steps.any { (share, closed) -> share > 0f && share < 1f && closed == "" })
        compose.mainClock.autoAdvance = true
        settle()
        assertEquals("all", done)
        assertEquals(0f, pageLeft().value, 0.5f)
    }

    @Test fun `Home's rows fit in it`() {
        show("Home") { first -> HomeRows(LayoutSettingsUiState(), first, canReorder = true, onOpen = {}, onEvent = {}) }
        compose.onNode(isFocused()).assert(hasText("Layout"))
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `the rows with the longest names fit in it`() {
        show("Sports") { first ->
            PanelSwitch(stringResource(R.string.sportsui_sx_t_only_games_on_my_channels), true, Modifier.focusRequester(first)) {}
            PanelSwitch(stringResource(R.string.iptv_settings_skip_commercials), false) {}
            PanelSwitch(stringResource(R.string.iptv_dvr_auto_skip), false, note = R.string.panel_note_auto_skip) {}
            PanelSwitch(stringResource(R.string.iptv_settings_play_straight_from_my_provider), false, note = R.string.panel_note_play_direct) {}
            PanelSwitch(stringResource(R.string.sportsui_sx_t_scoring_alerts_for_my_teams), true) {}
        }
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `a menu opened from it has ordinary rows`() {
        var narrow = true
        show { first ->
            PanelRow("Opens On", Modifier.focusRequester(first), "Guide") {}
            NuvioMenuDialog("Pick One", onDismiss = {}) { narrow = LocalNarrowMenu.current }
        }
        assertEquals(false, narrow)
    }

    @Test fun `every page of the menu has a route, and only Search and Library have no settings`() {
        PAGES_WITH_SETTINGS.forEach { assertTrue(it, SidebarPageMenuRequest.routeOf(it) != null) }
        assertEquals(setOf(SideMenuPages.SEARCH, SideMenuPages.LIBRARY), SideMenuPages.DEFAULT_ORDER.toSet() - PAGES_WITH_SETTINGS)
    }
}
