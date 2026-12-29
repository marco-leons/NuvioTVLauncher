package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.launcher.POP_OUT_ICONS
import com.nuvio.tv.launcher.PopOutFrame
import com.nuvio.tv.launcher.PopOutPane
import com.nuvio.tv.launcher.popOutEntries
import com.nuvio.tv.launcher.sidebarPanelWidth
import com.nuvio.tv.launcher.testMenu
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.testing.assertNothingCutOff
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every page's settings in the panel beside it, and Appearance's: all of them fit, however far down they are. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SettingsTestApp::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SideMenuPageSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun show(page: String) {
        val harness = SettingsScreenHarness()
        compose.setContent {
            harness.Content {
                PopOutFrame(onClose = {}) {
                    val settings = rememberPopOutSettings() ?: return@PopOutFrame
                    val entry = remember { popOutEntries(testMenu(), settings.visible).first { it.id == page } }
                    val first = remember { FocusRequester() }
                    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
                    Box(Modifier.width(sidebarPanelWidth() - POP_OUT_ICONS)) { // Without the icons, whose own test is SidebarSettingsPanelTest
                        PopOutPane(entry, settings, true, first, { true }, { harness.owner }, {}, {}, {}, {}, {})
                    }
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
        compose.assertNothingCutOff { settle() }
        compose.onNode(hasText(last)).performScrollTo().assertIsDisplayed()
    }

    @Test fun `Home's fit`() = fits(SideMenuPages.HOME, "Corner Radius")
    @Test fun `Discover's fit`() = fits(SideMenuPages.DISCOVER, "Use Tracker Ratings")
    @Test fun `the Apps page's fit`() = fits(SideMenuPages.APPS, "Background")
    @Test fun `the Calendar's fit`() = fits(SideMenuPages.CALENDAR, "Look Up Shows Again")
    @Test fun `Live TV's fit`() = fits(SideMenuPages.LIVE_TV, "Stop the Preview After")
    @Test fun `Recordings' fit`() = fits(SideMenuPages.RECORDINGS, "Smaller Recordings")
    @Test fun `Sports' fit`() = fits(SideMenuPages.SPORTS, "Condensed Games")
    @Test fun `On Demand's fit`() = fits(SideMenuPages.ON_DEMAND, "Update Now")
    @Test fun `nuTube's fit`() = fits(SideMenuPages.YOUTUBE, "Real Thumbnails")
    @Test fun `Music's fit`() = fits(SideMenuPages.MUSIC, "Sleep Timer")

    @Test fun `Appearance's fit`() = fits(SettingsCategory.APPEARANCE.name, "Settings Theme")

    private fun fits(category: SettingsCategory) {
        show(category.name)
        compose.assertNothingCutOff { settle() }
    }

    /** The rows that come up when [row] is opened. */
    private fun fitsInside(category: SettingsCategory, row: String) {
        show(category.name)
        compose.onNode(hasText(row) and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `Connected Services fits`() = fitsInside(SettingsCategory.INTEGRATION, "Connected Services")
    @Test fun `Usenet fits`() = fitsInside(SettingsCategory.INTEGRATION, "Usenet")
    @Test fun `TMDB fits`() = fitsInside(SettingsCategory.INTEGRATION, "TMDB")
    @Test fun `MDBList fits`() = fitsInside(SettingsCategory.INTEGRATION, "MDBList Ratings")
    @Test fun `Anime Skip fits`() = fitsInside(SettingsCategory.INTEGRATION, "Anime-Skip")
    @Test fun `Webhooks fit`() = fitsInside(SettingsCategory.INTEGRATION, "Playback Webhooks")
    @Test fun `Stream Selection fits`() = fitsInside(SettingsCategory.PLAYBACK, "Stream Selection")
    @Test fun `Up Next fits`() = fitsInside(SettingsCategory.PLAYBACK, "Up Next")
    @Test fun `Player Interface fits`() = fitsInside(SettingsCategory.PLAYBACK, "Player Interface")
    @Test fun `the poster cards' fit`() = fitsInside(SettingsCategory.LAYOUT, "Poster Card")
    @Test fun `the detail page's fit`() = fitsInside(SettingsCategory.LAYOUT, "Detail Page")
    @Test fun `the quick settings bar's fit`() = fitsInside(SettingsCategory.DEFAULT_LAUNCHER, "Quick Settings Bar")

    @Test fun `Account and Profiles fits`() = fits(SettingsCategory.SHARING)
    @Test fun `Playback fits`() = fits(SettingsCategory.PLAYBACK)
    @Test fun `Content and Addons fits`() = fits(SettingsCategory.CONTENT_DISCOVERY)
    @Test fun `Integrations fit`() = fits(SettingsCategory.INTEGRATION)
    @Test fun `the Side Menu's fit`() = fits(SettingsCategory.SIDE_MENU)
    @Test fun `the Default Launcher's fit`() = fits(SettingsCategory.DEFAULT_LAUNCHER)
    @Test fun `Remote and Buttons fits`() = fits(SettingsCategory.LAUNCHER_BUTTONS)
    @Test fun `VPN fits`() = fits(SettingsCategory.VPN)
    @Test fun `Advanced fits`() = fits(SettingsCategory.ADVANCED)

    @Test fun `a page in the menu has Move and Hide beside its name`() {
        show(SideMenuPages.HOME)
        compose.onNode(isFocused()).assert(hasText("Layout"))
        press(Key.DirectionUp)
        compose.onNode(isFocused()).assert(hasContentDescription("Move") or hasContentDescription("Hide"))
    }

    @Test fun `the first rows are not there twice, and the page's own cards come last`() {
        show(SideMenuPages.LIVE_TV)
        compose.onNode(hasText("Cards on This Page")).assertExists()
        compose.onNode(hasText("Show Info Panel")).assertDoesNotExist()
        compose.onAllNodes(hasText("Info Panel")).assertCountEquals(1)
    }
}
