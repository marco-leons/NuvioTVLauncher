package com.nuvio.tv.ui.screens.experimental

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.nuvio.tv.data.trailer.TrailerPlaybackSource
import com.nuvio.tv.livetv.mui.MuiScale
import com.nuvio.tv.livetv.mui.MuiTheme
import com.nuvio.tv.livetv.mui.f1Tab
import com.nuvio.tv.livetv.publictv.PUBLIC_CHANNELS
import com.nuvio.tv.livetv.publictv.PublicProgram
import com.nuvio.tv.livetv.publictv.PublicTvContent
import com.nuvio.tv.livetv.publictv.PublicTvState
import com.nuvio.tv.livetv.sports.F1Finish
import com.nuvio.tv.livetv.sports.F1Lap
import com.nuvio.tv.livetv.sports.F1Race
import com.nuvio.tv.livetv.sports.F1Stop
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.screens.discover.TrailerFeedContent
import com.nuvio.tv.ui.screens.discover.TrailerFeedState
import com.nuvio.tv.ui.screens.discover.TrailerTitle
import com.nuvio.tv.ui.screens.today.Looked
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.sites.SiteCardMenu
import com.nuvio.tv.youtube.sites.kickCard
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The pages of Experimental's Video section, on a TV and a phone: nothing cut off, and the buttons do what they say. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VideoExperimentsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val done = mutableListOf<String>()

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun show(tv: Boolean = true, content: @Composable () -> Unit) {
        if (tv) asTelevision()
        compose.setContent { NuvioTheme { content() } }
        settle()
    }

    private fun press(text: String) {
        compose.onNode((hasText(text) or hasContentDescription(text)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private val tabs = PUBLIC_CHANNELS.keys.toList()
    private val german = PublicTvState(
        tabs = tabs, tab = "DE", live = Looked(PUBLIC_CHANNELS.getValue("DE")),
        programs = Looked(List(12) { PublicProgram("$it", "ARD", "A Series With a Long Name $it", "A program with a title that is far too long for one tile $it", Instant.now().minusSeconds(9_000), 5_320, "https://v/$it.mp4") })
    )

    @Composable
    private fun PublicTv(state: PublicTvState, back: Boolean = true) =
        PublicTvContent(state, 200.dp, { done += "tab $it" }, { done += "search $it" }, { done += "again" }, { done += "play ${it.title} ${it.type} ${it.id}" }, if (back) ({ done += "back" }) else null)

    @Test
    fun `channels and programs of a country`() {
        show { PublicTv(german) }
        compose.picture("public-tv")
        press("Das Erste")
        press("Netherlands")
        press("Back")
        assertEquals(listOf("play Das Erste tv ", "tab NL", "back"), done)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `programs found by a search`() {
        show { PublicTv(german.copy(query = "wien")) }
        press(german.programs!!.value!!.first().title)
        assertEquals(listOf("play ${german.programs!!.value!!.first().title} recording rec:mediathek/0"), done)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `nothing that plays here`() {
        show { PublicTv(PublicTvState(tabs = tabs, tab = "DK", live = Looked(emptyList())), back = false) }
        compose.picture("public-tv-nothing")
        press("Retry")
        assertEquals(listOf("again"), done)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun `on a phone`() {
        show(tv = false) { PublicTv(german) }
        compose.picture("public-tv-phone")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `the results of a race`() {
        val finishes = List(20) { F1Finish((it + 1).takeIf { p -> p < 19 }, "Andrea Kimi Antonelli $it", "Mercedes-AMG Petronas", if (it == 0) "1:30:00.500" else "+$it.123", 20 - it, it % 4, List(it % 4 + 1) { "MHS".random().toString() }) }
        val race = F1Race("Race", finishes, List(5) { F1Lap("Driver $it", 50 + it, 81.3 + it) }, List(5) { F1Stop("Driver $it", 20, 2.1 + it) })
        show { MuiTheme { MuiScale { LazyColumn(Modifier.fillMaxSize()) { f1Tab(listOf(race, race.copy(name = "Sprint"))) } } } }
        compose.picture("f1-results")
        compose.assertNothingCutOff { settle() }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `trailers one after another`() {
        var state by mutableStateOf(TrailerFeedState(TrailerTitle(7, true, "A Series", "2026", "What it is about, at some length. ".repeat(8)), TrailerPlaybackSource("https://t")))
        show { TrailerFeedContent(state, { done += "go $it" }, { id, type -> done += "$type $id" }) { _, _ -> } }
        compose.picture("trailer-feed")
        listOf(Key.DirectionDown, Key.DirectionUp, Key.DirectionCenter).forEach { key -> compose.onNode(isFocused()).performKeyInput { pressKey(key) }; settle() }
        assertEquals(listOf("go 1", "go -1", "series tmdb:7"), done)
        state = TrailerFeedState(over = true)
        settle()
        press("Retry")
        assertEquals("go 1", done.last())
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `the menu of a Kick channel`() {
        val card = kickCard("someone")
        show { SiteCardMenu(card, card.site!!, { done += "open" }, { done += "forget" }, { done += "close" }) }
        press("Remove from My Channels")
        assertEquals(listOf("close", "forget"), done)
        compose.assertNothingCutOff { settle() }
    }
}
