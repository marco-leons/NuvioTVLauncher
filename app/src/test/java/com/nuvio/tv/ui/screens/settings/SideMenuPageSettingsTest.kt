package com.nuvio.tv.ui.screens.settings

import androidx.activity.ComponentDialog
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.launcher.SidebarPanel
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.testing.assertNothingCutOff
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Every page's settings in the panel beside it, and Appearance's: all of them fit, however far down they are. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SettingsTestApp::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SideMenuPageSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private var all: Boolean? = null

    private fun show(page: String) {
        val harness = SettingsScreenHarness()
        compose.setContent {
            harness.Content {
                SidebarPanel(page, canMove = true, onMove = {}, onHide = {}, onAll = { all = it }, onClose = {}) { look, first, start, leave ->
                    LaunchedEffect(Unit) { start.requestFocusAfterFrames() }
                    if (look) AppearanceRows(first) else SideMenuPageSettings(page, first, harness.owner, onOpen = {}, onAll = {}, onLeave = leave)
                }
            }
        }
        settle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isDialog()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun fits(page: String, last: String) {
        show(page)
        compose.onNode(hasText(last)).performScrollTo().assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `Home's fit`() = fits(SideMenuPages.HOME, "Corner Radius")
    @Test fun `Discover's fit`() = fits(SideMenuPages.DISCOVER, "Leave Out Languages")
    @Test fun `the Apps page's fit`() = fits(SideMenuPages.APPS, "Hidden Apps")
    @Test fun `the Calendar's fit`() = fits(SideMenuPages.CALENDAR, "Look Up Shows Again")
    @Test fun `Live TV's fit`() = fits(SideMenuPages.LIVE_TV, "Channel Surfing")
    @Test fun `Recordings' fit`() = fits(SideMenuPages.RECORDINGS, "Delete Recordings After")
    @Test fun `Sports' fit`() = fits(SideMenuPages.SPORTS, "Condensed Games")
    @Test fun `On Demand's fit`() = fits(SideMenuPages.ON_DEMAND, "Update Now")
    @Test fun `nuTube's fit`() = fits(SideMenuPages.YOUTUBE, "Real Thumbnails")
    @Test fun `Music's fit`() = fits(SideMenuPages.MUSIC, "Sleep Timer")

    @Test fun `Appearance opens in the same panel, fits, and Back returns to the page's settings`() {
        show(SideMenuPages.HOME)
        compose.onNode(isFocused()).assert(hasText("Layout"))
        press(Key.DirectionUp)
        compose.onNode(isFocused()).assert(hasText("Appearance"))
        press(Key.DirectionCenter)
        compose.onNode(isFocused()).assert(hasText("Theme"))
        compose.onNode(hasText("Rows")).assertDoesNotExist()
        compose.assertNothingCutOff { settle() }
        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        settle()
        compose.onNode(isFocused()).assert(hasText("Appearance"))
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertEquals(false, all)
    }

    @Test fun `All Settings under Appearance leads to its settings`() {
        show(SideMenuPages.HOME)
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertEquals(true, all)
    }

    @Test fun `the first rows are not there twice, and the page's own cards come last`() {
        show(SideMenuPages.LIVE_TV)
        compose.onNode(hasText("Cards on This Page")).assertExists()
        compose.onNode(hasText("Show Info Panel")).assertDoesNotExist()
        compose.onNode(hasText("Info Panel")).assertExists()
    }
}
