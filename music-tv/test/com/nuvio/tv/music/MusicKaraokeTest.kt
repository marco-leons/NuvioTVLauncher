package com.nuvio.tv.music

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.lyrics.LyricAlignment
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricWord
import com.music.bitchord.data.model.Song
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.AccountScope
import io.mockk.coEvery
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
class MusicKaraokeTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val screen = TabletPill()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
    private var shown by mutableStateOf(true)
    private val first = Song("a", "Paper Boats", "The Satellites", null)
    private val second = Song("b", "The Long Way Home After Midnight, Live From the Old Harbour Hall", "Ivy Coast", null)

    /** [text] sung word by word, [each] ms a word. */
    private fun sung(from: Long, text: String, each: Long = 500, side: LyricAlignment = LyricAlignment.Start, backing: LyricLine? = null) =
        LyricLine(from, text, text.split(" ").mapIndexed { i, word -> LyricWord(from + i * each, from + (i + 1) * each, word) }, alignment = side, background = backing)

    private val duet = listOf(
        LyricLine(0, ""),
        sung(10_000, "We set our paper boats to sea", backing = sung(12_000, "(out to sea)")),
        sung(14_000, "And watched them drift away from me", side = LyricAlignment.End),
        sung(18_000, "All the lights along the shore, the ones we never noticed there before"),
        LyricLine(25_000, ""),
        sung(40_000, "Come back home")
    )

    @Before fun openMusic() {
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) {} }
        repeat(100) { if (opening.isActive) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        assertTrue(opening.isCompleted)
        mockkObject(MusicLyricsRepository)
        coEvery { MusicLyricsRepository.lyrics(any()) } returns MusicLyricsRepository.Lyrics("BetterLyrics", duet)
        MusicPartyManager.recordAddition("b", "Dana", "phone")
    }

    @After fun closeMusic() {
        shown = false
        settle()
        MusicPartyManager.clearAdditions()
        MusicRuntime.current?.close(ApplicationProvider.getApplicationContext())
        unmockkAll()
    }

    private fun playing(index: Int, positionMs: Long) {
        val field = MusicPlayerStore::class.java.getDeclaredField("_state").apply { isAccessible = true }
        val queue = listOf(first, second)
        @Suppress("UNCHECKED_CAST")
        (field.get(MusicPlayer) as MutableStateFlow<MusicPlayerStore.State>).value =
            MusicPlayerStore.State(song = queue[index], queue = queue, index = index, isPlaying = true, positionMs = positionMs, durationMs = 200_000)
        settle()
    }

    private fun settle() = repeat(10) { compose.mainClock.advanceTimeBy(100); Thread.sleep(10); compose.waitForIdle() }

    private fun nowPlaying() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            if (shown) NuvioTheme {
                CompositionLocalProvider(LocalInputModeManager provides remote) {
                    MusicNowPlayingDialog(onClose = {}) { panels -> MusicNowPlayingScreen(panels, {}, {}, null, { _, _ -> }, {}, {}) }
                }
            }
        }
        settle()
    }

    private fun tap(label: String) { compose.onNodeWithContentDescription(label).performSemanticsAction(SemanticsActions.OnClick); settle() }

    @Test fun `it opens from Now Playing, stays open for the next song and goes back`() {
        playing(0, 8_500)
        nowPlaying()
        screen.picture(compose, "karaoke button")
        tap("Karaoke")
        screen.picture(compose, "karaoke countdown")
        compose.onNodeWithContentDescription("Pause").assertIsFocused()
        compose.onNodeWithText("Up Next · ${second.title} · Ivy Coast · Added by Dana").assertExists()
        playing(1, 15_500)
        screen.picture(compose, "karaoke duet")
        compose.onNodeWithText("Ivy Coast · Added by Dana").assertExists()
        compose.onNodeWithContentDescription("Karaoke").assertDoesNotExist()
        tap("Close")
        compose.onNodeWithContentDescription("Karaoke").assertExists()
        compose.onNodeWithContentDescription("Pause").assertIsFocused()
    }

    @Test fun `lines, backing vocals and buttons are in full view`() {
        playing(0, 12_600)
        nowPlaying()
        tap("Karaoke")
        screen.picture(compose, "karaoke backing")
        val lead = compose.onNodeWithText("We set our paper boats to sea").getUnclippedBoundsInRoot()
        val backing = compose.onNodeWithText("(out to sea)").getUnclippedBoundsInRoot()
        assertTrue("$backing is under $lead", backing.top >= lead.bottom)
        playing(0, 20_000)
        screen.picture(compose, "karaoke long line")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    @Config(qualifiers = "w411dp-h924dp-port-xhdpi")
    fun `on an upright phone`() {
        screen.touch()
        playing(0, 12_600)
        nowPlaying()
        tap("More")
        compose.onNodeWithText("Karaoke").performClick()
        settle()
        settle()
        screen.picture(compose, "karaoke phone")
        compose.assertTapsFit()
        playing(1, 20_000)
        screen.picture(compose, "karaoke phone long line")
        compose.assertTapsFit()
    }

    @Test fun `the countdown runs before the first line and after an instrumental stretch`() {
        assertEquals(listOf(null, 3, 2, 1, null), listOf(6_900L, 7_000L, 8_500L, 9_999L, 10_000L).map { singingIn(duet, it) })
        assertNull("no wait between two lines", singingIn(duet, 13_900))
        assertEquals(1, singingIn(duet, 39_500))
        assertNull("after the last line", singingIn(duet, 50_000))
        val stamps = listOf(LyricLine(1_000, "a"), LyricLine(9_000, "b"), LyricLine(12_000, ""), LyricLine(20_000, "c"))
        assertNull("a slow line isn't an instrumental stretch", singingIn(stamps, 8_000))
        assertEquals(2, singingIn(stamps, 18_500))
        assertNull("singing from the start", singingIn(stamps, 500))
    }

    @Test fun `the song after this one follows Repeat`() {
        val last = MusicPlayerStore.State(song = second, queue = listOf(first, second), index = 1)
        assertNull(last.songAfter())
        assertEquals(first, last.copy(repeatMode = RepeatMode.ALL).songAfter())
        assertEquals(second, last.copy(song = first, index = 0).songAfter())
        assertNull(last.copy(song = first, index = 0, repeatMode = RepeatMode.ONE).songAfter())
    }
}
