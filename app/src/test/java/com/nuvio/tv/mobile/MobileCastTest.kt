package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import com.nuvio.tv.R
import com.nuvio.tv.core.cast.CastDevice
import com.nuvio.tv.core.cast.CastPlayback
import com.nuvio.tv.core.cast.CastRequest
import com.nuvio.tv.core.cast.CastState
import com.nuvio.tv.core.cast.PlayTarget
import com.nuvio.tv.core.party.PartyMedia
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The list of screens, the controls and the bar of what is cast, by touch. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-port-xhdpi", application = android.app.Application::class)
class MobileCastTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val touch = TabletPill(byFinger = true)

    @Before fun touchscreen() = touch.touch()

    private val living = CastDevice("a", "Living Room", CastDevice.Kind.NUVIO_TV)
    private val bedroom = CastDevice("b", "Bedroom TV", CastDevice.Kind.GOOGLE_CAST)

    private fun state(target: PlayTarget, live: Boolean = false, error: Int? = null) = CastState(
        available = true, devices = listOf(living, bedroom), device = bedroom, error = error,
        request = CastRequest(target, "The Long Way Home", "Chapter Two", live = live, media = { error("not asked here") }),
        playback = CastPlayback(CastPlayback.Phase.PLAYING, 1_500_000, 5_400_000, 0.4f)
    )
    private val film = PlayTarget.Video(PartyMedia("movie", "tt1", "movie"))

    private fun settle() = repeat(14) { compose.mainClock.advanceTimeBy(100); Thread.sleep(20); compose.waitForIdle() }

    private fun show(name: String, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { content() } } }
        settle()
        touch.picture(compose, "cast-$name")
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            val laidOut = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!(laidOut)
            assertFalse("${laidOut.single().layoutInput.text} is cut off", laidOut.single().hasVisualOverflow)
        }
    }

    @Test fun `the screens are listed and one is picked`() {
        var picked: CastDevice? = null
        show("picker") { CastPickerSheet(CastState(devices = listOf(living, bedroom)), { picked = it }, {}) }
        compose.onNodeWithText("Bedroom TV").performClick()
        settle()
        assertEquals(bedroom, picked)
    }

    @Test fun `none found yet`() = show("searching") { CastPickerSheet(CastState(), {}, {}) }
    @Test fun `the controls of a film`() = show("film") { MobileCastControls(state(film)) {} }
    @Test fun `the controls of a channel`() = show("live") { MobileCastControls(state(PlayTarget.Live("k"), live = true)) {} }
    @Test fun `the controls of a song, with an error`() = show("song") { MobileCastControls(state(PlayTarget.Music(emptyList()), error = R.string.cast_error_format)) {} }
    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `in German`() = show("german") { MobileCastControls(state(film)) {} }
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun `held sideways`() = show("sideways") { MobileCastControls(state(film)) {} }
    @Test fun `the bar`() = show("bar") { Box(Modifier.align(Alignment.BottomCenter)) { CastBarRow(state(film)) } }
}
