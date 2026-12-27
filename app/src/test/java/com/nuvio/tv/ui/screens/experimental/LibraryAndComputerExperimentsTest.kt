package com.nuvio.tv.ui.screens.experimental

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.R
import com.nuvio.tv.core.ownfiles.OWN_FILES
import com.nuvio.tv.core.ownfiles.OwnFile
import com.nuvio.tv.core.ownfiles.OwnFolder
import com.nuvio.tv.core.ownfiles.OwnItem
import com.nuvio.tv.core.ownfiles.OwnName
import com.nuvio.tv.core.ownfiles.OwnTitle
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.library.OwnFilesMenu
import com.nuvio.tv.ui.screens.library.OwnItemMenu
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.savePicture
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.SettingsTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** My Files' menus and folders, and the pop-up of Settings on Your Computer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryAndComputerExperimentsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun tv() { asTelevision() }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { NuvioTheme { SettingsTheme { content() } } }
        settle()
    }

    private fun press(text: String) = compose.onNode(hasText(text)).performSemanticsAction(SemanticsActions.OnClick)

    private val episodes = (1..3).map { OwnFile("a", "Show/Season 1/A Show With A Rather Long Name S01E0$it.1080p.WEB-DL.DDP5.1.H.264-GROUP.mkv", 5, OwnName("A Show", null, 1, it)) }
    private val item = OwnItem(setOf("s|ashow|"), episodes[0].name, OwnTitle(5, true, "A Show With a Rather Long Name That Keeps Going", 2020), episodes)

    @Test
    fun `the menu of a title is whole`() {
        val chosen = mutableListOf<String>()
        show { OwnItemMenu(item, {}, { chosen += "play" }, { chosen += "details" }, { chosen += "fix" }) }
        compose.assertNothingCutOff { settle() }
        press(context.getString(R.string.own_files_play))
        press(context.getString(R.string.cw_action_go_to_details))
        press(context.getString(R.string.iptv_od_fix_match))
        assertEquals(listOf("play", "details", "fix"), chosen)
        compose.savePicture("own_files_menu")
    }

    @Test
    fun `the list of episodes is whole`() {
        var played: OwnFile? = null
        show { OwnFilesMenu(item, {}) { played = it } }
        compose.assertNothingCutOff { settle() }
        press(context.getString(R.string.own_files_episode, 1, 2))
        assertEquals(episodes[1], played)
        compose.savePicture("own_files_episodes")
    }

    @Test
    fun `the folders are whole, and one can be picked`() {
        val nas = OwnFolder("smb:nas")
        var picked: OwnFolder? = null
        show {
            OwnFoldersMenu(listOf(nas to "nas / media / Films", OwnFolder("folder:x/y") to "USB drive › Movies"), context.getString(R.string.own_files_no_access), {}, {}, {}) { picked = it }
        }
        compose.assertNothingCutOff { settle() }
        press("nas / media / Films")
        assertEquals(nas, picked)
        compose.savePicture("own_files_folders")
    }

    @Test
    fun `both sections are whole with My Files on`() {
        OWN_FILES.set(context, true)
        show { ExperimentalSettingsScreen(listOf(LIBRARY_EXPERIMENTS, COMPUTER_EXPERIMENTS)) }
        compose.onNodeWithText(context.getString(R.string.own_files_folders)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.computer_title)).assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
        compose.savePicture("library_computer_experiments")
    }

    private fun popup(state: ComputerState) = show {
        NuvioDialog({}, context.getString(R.string.computer_title), context.getString(R.string.computer_dialog_sub), width = 640.dp, usePlatformDefaultWidth = false) { ComputerPopup(state) {} }
    }

    @Test
    fun `the pop-up shows the address and the code`() {
        popup(ComputerState("http://192.168.178.120:8140", "http://192.168.178.120:8140/?code=123456", "123456"))
        repeat(5) { Thread.sleep(100); settle() }
        compose.onNodeWithText("192.168.178.120:8140").assertIsDisplayed()
        compose.onNodeWithText("123 456").assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
        compose.savePicture("computer_popup")
    }

    @Test
    fun `the pop-up says why there is no page`() {
        popup(ComputerState(problem = R.string.error_network_required))
        compose.onNodeWithText(context.getString(R.string.error_network_required)).assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
    }
}
