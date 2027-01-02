package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.nuvio.tv.launcher.LAUNCHER_ENTRY
import com.nuvio.tv.launcher.POP_OUT_ICONS
import com.nuvio.tv.launcher.LocalPopOutEntries
import com.nuvio.tv.launcher.POP_OUT_MORE
import com.nuvio.tv.launcher.PopOutFrame
import com.nuvio.tv.launcher.PopOutPane
import com.nuvio.tv.launcher.PopOutPart
import com.nuvio.tv.launcher.isSettings
import com.nuvio.tv.launcher.popOutEntries
import com.nuvio.tv.launcher.sidebarPanelWidth
import com.nuvio.tv.launcher.testMenu
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.ui.components.LocalNarrowMenu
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
                    val entries = remember { popOutEntries(testMenu(), settings.visible) + POP_OUT_MORE }
                    val entry = remember { entries.first { it.id == page } }
                    val first = remember { FocusRequester() }
                    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
                    val wide = if (entry.low) LocalConfiguration.current.screenWidthDp.dp else sidebarPanelWidth()
                    Box(Modifier.width(wide - POP_OUT_ICONS)) { // Without the icons, whose own test is SidebarSettingsPanelTest
                        CompositionLocalProvider(LocalNarrowMenu provides !entry.isSettings, LocalPopOutEntries provides entries) {
                            PopOutPane(entry, settings, true, first, { true }, { harness.owner }, {}, {}, {}, {}, {}, {})
                        }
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
    @Test fun `Live TV's fit`() = fits(SideMenuPages.LIVE_TV, "Preview Channels")
    @Test fun `Search's fit`() = fits(SideMenuPages.SEARCH, "From On Demand")
    @Test fun `Downloads' fit`() = fits(SideMenuPages.DOWNLOADS)
    @Test fun `Recordings' fit`() = fits(SideMenuPages.RECORDINGS)
    @Test fun `Sports' fit`() = fits(SideMenuPages.SPORTS, "Condensed Games")
    @Test fun `On Demand's fit`() = fits(SideMenuPages.ON_DEMAND, "Update Now")
    @Test fun `nuTube's fit`() = fits(SideMenuPages.YOUTUBE, "Real Thumbnails")
    @Test fun `Music's fit`() = fits(SideMenuPages.MUSIC, "Sleep Timer")

    @Test fun `Appearance's fit`() = fits(SettingsCategory.APPEARANCE.name, "App Icon")

    private fun fits(category: SettingsCategory) = fits(category.name)

    private fun fits(entry: String) {
        show(entry)
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `Launcher's fit`() = fits(LAUNCHER_ENTRY, "Home Button")
    @Test fun `Quick Settings fit`() = fits(PopOutPart.QUICK_SETTINGS.id)
    @Test fun `Now Playing fits`() = fits(PopOutPart.NOW_PLAYING.id)
    @Test fun `the cards of each page fit`() = fits(PopOutPart.CARDS.id, "Library")
    @Test fun `Card Depth fits`() = fits(PopOutPart.CARD_DEPTH.id)
    @Test fun `Custom Poster Source fits`() = fits(PopOutPart.CUSTOM_POSTERS.id)
    @Test fun `Live TV's Setup fits`() = fits(PopOutPart.LIVE_SETUP.id)
    @Test fun `Live TV's Guide fits`() = fits(PopOutPart.LIVE_GUIDE.id)
    @Test fun `Live TV's Info Panel fits`() = fits(PopOutPart.LIVE_INFO.id)
    @Test fun `Radio's fit`() = fits(SideMenuPages.RADIO)
    @Test fun `Live TV's Watching fits`() = fits(PopOutPart.LIVE_WATCHING.id)
    @Test fun `Live TV's Home Screen fits`() = fits(PopOutPart.LIVE_HOME.id)
    @Test fun `Live TV's Parental Controls fit`() = fits(PopOutPart.LIVE_SAFETY.id, "Parental Controls")
    @Test fun `the names behind the arrow fit`() {
        show(POP_OUT_MORE.id)
        compose.onNode(hasText("About")).assertIsDisplayed()
    }

    /** The rows that come up when [row] is opened. */
    private fun fitsInside(category: SettingsCategory, row: String, skip: (String) -> Boolean = { false }) {
        show(category.name)
        val it = hasText(row) and hasClickAction()
        compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(it) // The page is a lazy list
        compose.onAllNodes(it).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.assertNothingCutOff(skip) { settle() }
    }

    @Test fun `Connected Services fits`() = fitsInside(SettingsCategory.INTEGRATION, "Connected Services")
    @Test fun `Usenet fits`() = fitsInside(SettingsCategory.INTEGRATION, "Usenet")
    @Test fun `TMDB fits`() = fitsInside(SettingsCategory.INTEGRATION, "TMDB")
    @Test fun `MDBList fits`() = fitsInside(SettingsCategory.INTEGRATION, "MDBList Ratings")
    @Test fun `Anime Skip fits`() = fitsInside(SettingsCategory.INTEGRATION, "Anime-Skip")
    @Test fun `Webhooks fit`() = fitsInside(SettingsCategory.INTEGRATION, "Playback Webhooks")
    @Test fun `Stream Selection fits`() = fitsInside(SettingsCategory.PLAYBACK, "Stream Selection")
    @Test fun `Up Next fits`() = fitsInside(SettingsCategory.PLAYBACK, "Up Next")
    @Test fun `Player Interface fits`() = fitsInside(SettingsCategory.PLAYBACK, "Player Interface") {
        "Set Up for This Device" in it // Scrolled out of view above, where only a remote's Up brings it back
    }
    @Test fun `the detail page's fit`() = fits(SettingsCategory.LAYOUT)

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
        compose.onNode(isFocused()).assert(hasText("Edit Home"))
        press(Key.DirectionUp)
        compose.onNode(isFocused()).assert(hasContentDescription("Move") or hasContentDescription("Hide"))
    }

    @Test fun `Live TV's other pages come first, and its rows are not there twice`() {
        show(SideMenuPages.LIVE_TV)
        compose.onNode(isFocused()).assert(hasText("Setup"))
        compose.onNode(hasText("Show Info Panel")).assertDoesNotExist()
        compose.onAllNodes(hasText("Info Panel")).assertCountEquals(1)
    }

    private fun click(text: String) {
        compose.onAllNodes(hasText(text) and hasClickAction()).onLast().performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    /** The page that opens from [row] of [entry]'s settings. */
    private fun edits(entry: String, row: String, second: String) {
        show(entry)
        compose.onNode(isFocused()).assert(hasText(row))
        click(row)
        compose.onAllNodes(isFocused()).onLast().assert(hasText("Move"))
        compose.onAllNodes(hasText(second)).onLast().assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `Edit Music Home's fit`() = edits(SideMenuPages.MUSIC, "Edit Music Home", "Your Playlists")
    @Test fun `Edit nuTube's fit`() = edits(SideMenuPages.YOUTUBE, "Edit nuTube", "Subscriptions")
    @Test fun `Edit Sidebar's fit`() = edits(SettingsCategory.SIDE_MENU.name, "Edit Sidebar", "Apps")

    @Test fun `a page is put back only after asking`() {
        show(SideMenuPages.SEARCH)
        compose.onNode(hasContentDescription("Reset This Page")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.onAllNodes(isFocused()).onLast().assert(hasText("Cancel"))
        click("Cancel")
        compose.onNode(hasText("Reset This Page?")).assertDoesNotExist()
    }

    @Test fun `a page that isn't in the menu can be added to it, and one without settings of its own has no Reset`() {
        show(SideMenuPages.DOWNLOADS)
        compose.onNode(hasText("Add to Sidebar")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Hide")).assertDoesNotExist()
        compose.onNode(hasContentDescription("Reset This Page")).assertDoesNotExist()
    }
}
