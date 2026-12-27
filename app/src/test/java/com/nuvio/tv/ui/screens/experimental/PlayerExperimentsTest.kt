package com.nuvio.tv.ui.screens.experimental

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.R
import com.nuvio.tv.core.phonesound.ListenState
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.domain.model.MetaCastMember
import com.nuvio.tv.mobile.ListenCard
import com.nuvio.tv.ui.screens.player.CAST_WITH_PHOTOS
import com.nuvio.tv.ui.screens.player.PauseOverlay
import com.nuvio.tv.ui.screens.player.PlayerButton
import com.nuvio.tv.ui.screens.player.PlayerButtonAction
import com.nuvio.tv.ui.screens.player.PlayerButtonLayout
import com.nuvio.tv.ui.screens.player.PlayerButtons
import com.nuvio.tv.ui.screens.player.PlayerButtonsEditor
import com.nuvio.tv.ui.screens.player.PlayerButtonsRow
import com.nuvio.tv.ui.screens.player.PlayerRecap
import com.nuvio.tv.ui.screens.player.RecapDialog
import com.nuvio.tv.ui.screens.settings.InternetRow
import com.nuvio.tv.ui.screens.settings.LineVerdict
import com.nuvio.tv.ui.screens.settings.SoundCheck
import com.nuvio.tv.ui.screens.settings.TestPictures
import com.nuvio.tv.ui.screens.settings.TestPicturesRow
import com.nuvio.tv.ui.screens.settings.toneSamples
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.savePicture
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.SettingsTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Experimental › Settings › Player: arranging the buttons, the pause screen's cast and the recap window. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerExperimentsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun television() = asTelevision()

    @Before @After
    fun reset() {
        listOf(1, 2).forEach { ActiveProfile.id = it; PlayerButtons.reset(context) }
        ActiveProfile.id = 1
        CAST_WITH_PHOTOS.set(context, false)
    }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun strip(name: String) = compose.onNode(hasContentDescription(name, substring = true))
    private fun press(name: String, key: Key) {
        strip(name).performKeyInput { pressKey(key) }
        settle()
    }

    @Test
    fun `the section is whole`() {
        compose.setContent { NuvioTheme { SettingsTheme { ExperimentalSettingsScreen(listOf(PLAYER_EXPERIMENTS)) } } }
        settle()
        compose.savePicture("player-experiments")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `the internet and sound rows of Check My Device are whole`() {
        compose.setContent {
            NuvioTheme {
                SettingsTheme {
                    Column(Modifier.fillMaxSize().padding(48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        InternetRow(testing = true, speed = null) {}
                        InternetRow(testing = false, speed = 48.6) {}
                        SoundCheck()
                        TestPicturesRow()
                    }
                }
            }
        }
        settle()
        compose.savePicture("check-my-device")
        compose.onNode(hasText("49 Mbps")).assertExists()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `the test pictures follow each other, each with its explanation whole`() {
        var done = false
        compose.setContent { NuvioTheme { TestPictures { done = true } } }
        settle()
        for (title in listOf("Brightness", "Contrast", "Motion")) {
            compose.onNode(hasText(title)).assertExists()
            compose.savePicture("test-picture-${title.lowercase()}")
            compose.assertNothingCutOff { settle() }
            compose.onNode(hasText("Next Picture") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
            settle()
        }
        compose.onNode(hasText("Brightness")).assertExists()
        compose.onNode(hasText("Done") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(done)
    }

    @Test
    fun `what a speed is enough for, and a test sound in one speaker`() {
        assertEquals(listOf(LineVerdict.SMALL, LineVerdict.HD, LineVerdict.UHD, LineVerdict.HUGE), listOf(8.0, 20.0, 60.0, 300.0).map(LineVerdict::of))
        val left = toneSamples(left = true)
        assertTrue(left.filterIndexed { i, _ -> i % 2 == 0 }.any { it > 5_000 })
        assertTrue(left.filterIndexed { i, _ -> i % 2 == 1 }.all { it.toInt() == 0 })
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h740dp-port-xhdpi", application = android.app.Application::class)
    fun `listening on the phone is whole, and its timing moves`() {
        var later = 0
        compose.setContent {
            NuvioTheme {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ListenCard(ListenState.SWITCHED_OFF, 0, {}, {})
                    ListenCard(ListenState.PLAYING, 75, {}, { later = it })
                }
            }
        }
        settle()
        compose.savePicture("listen-on-phone")
        compose.onNode(hasText("Stop Listening")).assertExists()
        compose.onNode(hasText("Sound 75 ms later")).assertExists()
        compose.onNode(hasContentDescription("Play the sound later")).assertExists()
        compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { assertTrue(it.boundsInRoot.right <= compose.activity.resources.displayMetrics.widthPixels) }
        assertEquals(0, later)
    }

    @Test
    fun `a button is moved and hidden with the remote, for one profile only`() {
        compose.setContent { NuvioTheme { PlayerButtonsEditor {} } }
        settle()
        compose.savePicture("player-buttons-editor")
        strip("Next Episode").assertIsFocused()
        press("Next Episode", Key.DirectionCenter)
        press("Next Episode", Key.DirectionRight)
        press("Next Episode", Key.DirectionCenter)
        assertEquals(listOf(PlayerButton.SUBTITLES, PlayerButton.NEXT_EPISODE, PlayerButton.AUDIO), PlayerButtons.get(context).order.take(3))
        press("Next Episode", Key.DirectionDown)
        compose.onNode(hasText("Hide") and hasClickAction()).assertIsFocused().performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(setOf(PlayerButton.NEXT_EPISODE), PlayerButtons.get(context).hidden)
        compose.savePicture("player-buttons-hidden")
        compose.assertNothingCutOff { settle() }
        ActiveProfile.id = 2
        assertEquals(PlayerButtonLayout(PlayerButton.entries), PlayerButtons.get(context))
        ActiveProfile.id = 1
        compose.onNode(hasText("Reset") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(PlayerButtonLayout(PlayerButton.entries), PlayerButtons.get(context))
    }

    private fun showRow(open: Boolean) {
        compose.setContent {
            NuvioTheme {
                Box(Modifier.fillMaxSize().background(Color.DarkGray).padding(48.dp), contentAlignment = Alignment.CenterStart) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PlayerButtonsRow(
                            actions = PlayerButton.entries.filterNot { it == PlayerButton.MORE || it == PlayerButton.REPORT }.associateWith { PlayerButtonAction({}) },
                            moreOpen = open, onToggleMore = {}, upFocusRequester = FocusRequester(), onHideControls = {}, onResetHideTimer = {}, report = {}
                        )
                    }
                }
            }
        }
        settle()
    }

    private fun shown(label: String) = compose.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `the player's row follows the order, and hides what comes after the arrow`() {
        PlayerButtons.set(context, PlayerButtonLayout(PlayerButton.entries.toMutableList().also { it.remove(PlayerButton.SPEED); it.add(0, PlayerButton.SPEED) }, setOf(PlayerButton.AUDIO)))
        showRow(open = false)
        compose.savePicture("player-row")
        assertTrue(shown("Playback speed") && shown("Subtitles") && shown("More Actions"))
        assertTrue(!shown("Audio tracks") && !shown("Manual Zoom"))
    }

    @Test
    fun `there is no arrow with nothing behind it`() {
        PlayerButtons.set(context, PlayerButtonLayout(PlayerButton.entries - PlayerButton.MORE + PlayerButton.MORE))
        showRow(open = false)
        assertTrue(shown("Manual Zoom") && !shown("More Actions"))
    }

    @Test
    fun `the cast with photos fits the pause screen`() {
        CAST_WITH_PHOTOS.set(context, true)
        compose.setContent {
            NuvioTheme {
                PauseOverlay(
                    visible = true, onClose = {}, title = "A Show With a Name That Is Long Enough to Take Up Two Whole Lines of the Pause Screen", logo = null, episodeTitle = "The Episode", season = 1, episode = 2,
                    year = "2020", type = "series", description = "What happens in this episode takes a good number of words to tell. ".repeat(6),
                    cast = List(8) { MetaCastMember(name = "Actor Name $it", character = "Character $it", tmdbId = it) }
                )
            }
        }
        settle()
        compose.savePicture("pause-cast")
        // Nothing on it takes the highlight, so its first and last lines tell whether it all fits.
        val top = compose.onNode(hasText(context.getString(R.string.pause_you_are_watching))).getUnclippedBoundsInRoot()
        val last = compose.onNode(hasText("Character 5")).getUnclippedBoundsInRoot()
        assertTrue("$top", top.top >= 24.dp)
        assertTrue("$last", last.bottom <= 540.dp && last.right <= 960.dp)
    }

    @Test
    fun `a full length recap fits its window`() {
        compose.setContent { NuvioTheme { RecapDialog(PlayerRecap("They find out who sent the letter and leave the town at night. ".repeat(10))) {} } }
        settle()
        compose.savePicture("recap")
        compose.assertNothingCutOff { settle() }
        compose.onNode(hasText("Close") and hasClickAction()).assertIsFocused()
    }
}
