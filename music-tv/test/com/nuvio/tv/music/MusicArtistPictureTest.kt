package com.nuvio.tv.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.nuvio.tv.radio.RadioOnAirArt
import com.nuvio.tv.radio.RadioSongLike
import com.nuvio.tv.radio.RadioStation
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

private const val PICTURE = "https://a.invalid/drawn"

/** Now Playing's Artist Picture tab: when the picture shows, and that the page stays whole over it. */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MusicArtistPictureTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
    private val song = Song("v1", "Song", "The Artist feat. Somebody", null, albumId = "MPRE1", albumName = "Album")
    private val station = RadioStation("s1", "Station", "https://a.invalid/1", null, "Netherlands", "NL", listOf("pop")).toSong()
    private var open by mutableStateOf(true)
    private lateinit var view: View

    @Before fun openMusic() {
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) {} }
        repeat(100) { if (opening.isActive) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        assertTrue(opening.isCompleted)
        // The artist's picture is plain red and any other black, so whatever red is on screen is the artist's.
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(context).coroutineContext(Dispatchers.Main.immediate).components {
            add(Interceptor { chain ->
                val colour = if (chain.request.data == PICTURE) Color.RED else Color.BLACK
                val picture = Bitmap.createBitmap(128, 72, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }
                SuccessResult(picture.asImage(), chain.request, DataSource.MEMORY)
            })
        }.build())
        mockkObject(YtMusicRepository, MusicBackdrop, MusicLyricsRepository, RadioOnAirArt)
        coEvery { MusicLyricsRepository.lyrics(any()) } returns null
        coEvery { YtMusicRepository.findArtistPageId(any()) } answers { Result.success("UCartist".takeIf { firstArg<String>() == "The Artist" }) }
        coEvery { MusicBackdrop.artistPicture(any(), any()) } answers { "https://a.invalid/artist".takeIf { secondArg<String?>() == "UCartist" } }
        coEvery { MusicBackdrop.of(any(), any()) } answers { PICTURE.takeIf { secondArg<String?>() == "https://a.invalid/artist" } }
        coEvery { RadioOnAirArt.lookup(any()) } returns RadioOnAirArt.Art("Song", "The Artist", "https://a.invalid/artist")
    }

    @After fun closeMusic() {
        // The player lets go of Music as it leaves the screen, so it leaves first.
        open = false
        settle()
        MusicRuntime.current?.close(context)
        SingletonImageLoader.reset()
        unmockkAll()
    }

    private fun play(playing: Song) {
        val field = MusicPlayerStore::class.java.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(MusicPlayer) as MutableStateFlow<MusicPlayerStore.State>).value =
            MusicPlayerStore.State(song = playing, isPlaying = true, durationMs = 200_000, positionMs = 60_000)
        settle()
    }

    private fun show(playing: Song) {
        asTelevision()
        compose.mainClock.autoAdvance = false
        play(playing)
        compose.setContent {
            view = LocalView.current
            if (open) NuvioTheme { MusicTextTheme { CompositionLocalProvider(LocalInputModeManager provides remote) {
                MusicNowPlayingScreen(remember { NowPlayingPanels() }, {}, {}, null, { _, _ -> }, {}, {})
            } } }
        }
        settle()
    }

    private fun settle() = repeat(20) { Thread.sleep(15); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }

    private fun tab(name: String) { compose.onNodeWithText(name).performSemanticsAction(SemanticsActions.OnClick); settle() }

    /** Whether the picture is on screen, by how much redder than green the empty right edge is. */
    private fun assertPicture(shown: Boolean) {
        val screen = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        val pixel = screen.getPixel(screen.width * 98 / 100, screen.height * 45 / 100)
        val red = Color.red(pixel) - Color.green(pixel)
        assertTrue("red by $red", if (shown) red > 50 else red < 30)
    }

    @Test fun `the picture shows on its tab only, and nothing is cut off`() {
        show(song)
        assertPicture(false)
        tab("Artist Picture")
        assertPicture(true)
        // The seek bar's box is taller than its line and reaches a few pixels under the buttons above it, on every tab.
        compose.assertNothingCutOff(skip = { it == "Seek bar" }) { settle() }
        tab("Up Next")
        assertPicture(false)
    }

    @Test fun `it stays on from song to song, with a line when there is no picture`() {
        show(song)
        tab("Artist Picture")
        play(song.copy(videoId = "v2", artist = "Nobody"))
        assertPicture(false)
        compose.onNodeWithText("There's no picture for this song").assertExists()
        play(song.copy(videoId = "v3"))
        assertPicture(true)
    }

    @Test fun `radio shows the artist on air`() {
        RadioSongLike.noteOnAir(station.videoId, "The Artist - Song")
        show(station)
        assertPicture(false)
        tab("Artist Picture")
        assertPicture(true)
    }

    @Test fun `a credit line is looked up whole, then by its first name`() {
        assertEquals(listOf("Simon & Garfunkel", "Simon"), artistNames("Simon & Garfunkel"))
        assertEquals(listOf("Drake feat. Rihanna", "Drake"), artistNames("Drake feat. Rihanna"))
        assertEquals(listOf("Alex Warren"), artistNames(" Alex Warren "))
        assertEquals(emptyList<String>(), artistNames(""))
    }
}
