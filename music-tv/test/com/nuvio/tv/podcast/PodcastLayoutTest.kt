package com.nuvio.tv.podcast

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.focus.FocusRequester
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.livetv.mui.MuiChrome
import com.nuvio.tv.livetv.mui.NavChrome
import com.nuvio.tv.music.MusicBarButtons
import com.nuvio.tv.music.MusicNowPlayingScreen
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.music.MusicPlayerStore
import com.nuvio.tv.music.MusicRuntime
import com.nuvio.tv.music.MusicTab
import com.nuvio.tv.music.MusicTextTheme
import com.nuvio.tv.music.MusicTopNavigation
import com.nuvio.tv.music.NowPlayingPanels
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.AccountScope
import io.mockk.coEvery
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.IOException

/** Every button, card and row of podcasts is in full view when highlighted: the tab, a podcast's page, its menu, Now Playing and Music's tabs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PodcastLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val show = PodcastShow("1", "The Very Long Name of a Daily News Podcast From Hilversum", "Nederlandse Publieke Omroep", null, "https://a.invalid/f")
    private val shows = listOf(show) + (2..12).map { PodcastShow("$it", "Podcast $it", "Maker $it") }
    private val now = System.currentTimeMillis()
    private val episodes = (1..12).map {
        PodcastEpisode(
            PodcastEpisode.idOf("1", "$it"), if (it % 3 == 0) "Episode $it: everything that happened today, and what it means for tomorrow and after" else "Episode $it",
            "https://a.invalid/$it.mp3", now - it * 86_400_000L, 2_400_000L, "What this one is about. ".repeat(20)
        )
    }

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    @Before
    fun prepare() {
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) {} }
        repeat(100) { if (opening.isActive) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        assertTrue(opening.isCompleted)
        PodcastLibrary.init(context)
        PODCASTS.set(context, true)
        mockkObject(PodcastApi)
        coEvery { PodcastApi.popular(any(), any()) } returns shows
        coEvery { PodcastApi.feed(any()) } returns PodcastFeed("A daily podcast about the news.", episodes)
    }

    @After
    fun close() {
        unmockkObject(PodcastApi)
        PodcastLibrary.removeProfile(context, 1)
        MusicRuntime.current?.close(context)
    }

    private fun show(content: @Composable () -> Unit) {
        asTelevision()
        compose.setContent { NuvioTheme { MusicTextTheme { CompositionLocalProvider(LocalInputModeManager provides remote, content = content) } } }
        settle()
    }

    private fun check(content: @Composable () -> Unit) {
        show(content)
        compose.assertNothingCutOff { settle() }
    }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        Snapshot.sendApplyNotifications()
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun listened() {
        PodcastLibrary.toggleFollow(show)
        PodcastLibrary.heard(episodes[1].toSong(show), 1_200_000L, 2_400_000L)
        PodcastLibrary.setDone(show, episodes[2], true)
    }

    @Test
    fun `the tab with something to carry on with`() {
        listened()
        PodcastLibrary.setCountry("GB")
        check { PodcastTab({}, {}) }
    }

    @Test
    fun `the tab when apple can't be reached`() {
        coEvery { PodcastApi.popular(any(), any()) } throws IOException("offline")
        check { PodcastTab({}, {}) }
    }

    @Test
    fun `a podcast's page`() {
        listened()
        check { PodcastPage(show, {}, {}) }
    }

    @Test
    fun `play carries on with the episode that was left`() {
        listened()
        show { PodcastPage(show, {}, {}) }
        compose.onNodeWithText("Continue").assertExists()
        assertTrue(compose.onAllNodesWithText("min left", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Played", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun `an episode's menu`() = check { PodcastMenu(PodcastMenuTarget(show, episodes[2]), {}, { _, _ -> }, {}) }

    @Test
    fun `now playing an episode`() {
        val field = MusicPlayerStore::class.java.getDeclaredField("_state").apply { isAccessible = true }
        val songs = episodes.map { it.toSong(show) }
        @Suppress("UNCHECKED_CAST")
        (field.get(MusicPlayer) as MutableStateFlow<MusicPlayerStore.State>).value =
            MusicPlayerStore.State(song = songs[2], queue = songs, index = 2, isPlaying = true, durationMs = 2_400_000, positionMs = 60_000)
        // The player lets go of Music as it leaves the screen, so it leaves before Music closes.
        var open by mutableStateOf(true)
        check { if (open) MusicNowPlayingScreen(remember { NowPlayingPanels() }, {}, {}, null, { _, _ -> }, {}, {}) }
        listOf("Lyrics", "Karaoke Mode").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithText("What this one is about.", substring = true).assertExists()
        open = false
        settle()
    }

    private fun topBar(pillEnd: Int) {
        MuiChrome.reserveNavPill = pillEnd > 0
        NavChrome.pillEndPx.intValue = pillEnd
        val state = MusicPlayerStore.State(song = episodes[2].toSong(show), isPlaying = true)
        try {
            check { MusicTopNavigation(MusicTab.PODCASTS, {}, state, "Someone", null, false, {}, {}, {}, {}, {}, {}, MusicBarButtons(), remember { FocusRequester() }) }
        } finally {
            MuiChrome.reserveNavPill = false
            NavChrome.pillEndPx.intValue = 0
        }
    }

    @Test fun `music's tabs with podcasts`() = topBar(0)
    @Test fun `music's tabs with podcasts beside the floating menu`() = topBar(340)
}
