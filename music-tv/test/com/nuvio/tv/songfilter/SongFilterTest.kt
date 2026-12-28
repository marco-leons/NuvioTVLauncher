package com.nuvio.tv.songfilter

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.MusicCuration
import com.nuvio.tv.music.MusicDetailScreen
import com.nuvio.tv.music.MusicDetailState
import com.nuvio.tv.music.MusicDiscoverScreen
import com.nuvio.tv.music.MusicLibrary
import com.nuvio.tv.music.MusicRuntime
import com.nuvio.tv.music.MusicSpotify
import com.nuvio.tv.music.MusicSpotifyStore
import com.nuvio.tv.music.MusicTextTheme
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.AccountScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Discover's song filters: which songs fit them, what is asked for, and their buttons on the page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SongFilterTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    @Before fun openMusic() {
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) {} }
        repeat(100) { if (opening.isActive) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        assertTrue(opening.isCompleted)
        SONG_FILTERS.set(context, true)
        SongFilterChoice.filters = SongFilters()
    }

    @After fun closeMusic() { MusicRuntime.current?.close(context) }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        Snapshot.sendApplyNotifications()
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun show(content: @Composable () -> Unit) {
        asTelevision()
        compose.setContent { NuvioTheme { MusicTextTheme { CompositionLocalProvider(LocalInputModeManager provides remote, content = content) } } }
        settle()
    }

    private fun about(vararg songs: String) = JSONObject("{${songs.joinToString(",")}}")

    private fun song(id: String, name: String, artist: String, first: String, year: Int, area: String, tag: String) =
        """"$id":{"recording":{"name":"$name","length":200000,"first_release_date":"$first"},"release":{"name":"Album","year":$year,"caa_id":5,"caa_release_mbid":"r"},
           "artist":{"name":"$artist","artists":[{"area":"$area"}]},"tag":{"artist":[{"artist_mbid":"$artist","tag":"$tag","count":3},{"artist_mbid":"$artist","tag":"pop","count":1}]}}"""

    private fun found(vararg ids: String) = ids.mapIndexed { i, id -> SongFinder.Found(id, 1000 - i) }

    @Test
    fun `a decade goes by when the song first came out`() {
        val about = about(
            song("a", "Old Song", "One", "1994-05-01", 2010, "Netherlands", "rock"),
            song("b", "New Song", "Two", "2004", 2004, "Netherlands", "rock")
        )
        val picked = SongFinder.pick(found("a", "b", "unknown"), about, SongFilters(decade = 1990)).single()
        assertEquals("Old Song", picked.title)
        assertEquals("https://coverartarchive.org/release/r/5-250.jpg", picked.imageUrl)
    }

    @Test
    fun `songs of a mood are checked for their artist's genre and country`() {
        val about = about(
            song("a", "Right", "One", "1994", 1994, "Scotland", "hip hop"),
            song("b", "Wrong Genre", "Two", "1994", 1994, "United Kingdom", "rock"),
            song("c", "Wrong Country", "Three", "1994", 1994, "France", "hip hop")
        )
        val filters = SongFilters(mood = SongMood.PARTY, genre = SongGenre.HIP_HOP, country = "GB")
        assertEquals(listOf("Right"), SongFinder.pick(found("a", "b", "c"), about, filters).map { it.title })
    }

    @Test
    fun `hits come in order, once each, and no artist fills the list`() {
        val about = about(*(1..9).map { song("s$it", if (it == 2) "Song 1" else "Song $it", "One", "1994", 1994, "France", "pop") }.toTypedArray())
        val picked = SongFinder.pick(found(*(1..9).map { "s$it" }.toTypedArray()), about, SongFilters(genre = SongGenre.POP, known = SongKnown.HITS))
        assertEquals(listOf("Song 1", "Song 3", "Song 4", "Song 5"), picked.map { it.title })
    }

    @Test
    fun `live versions and remixes are left out`() {
        val names = listOf("Song (live in Paris)", "Song (Radio Edit)", "Song - Remix", "(I’ve Had) The Time", "Live Forever", "Mixed Feelings")
        val about = about(*names.mapIndexed { i, name -> song("s$i", name, "Artist $i", "1994", 1994, "France", "pop") }.toTypedArray())
        val picked = SongFinder.pick(found(*names.indices.map { "s$it" }.toTypedArray()), about, SongFilters(genre = SongGenre.POP, known = SongKnown.HITS))
        assertEquals(names.drop(3), picked.map { it.title })
    }

    @Test
    fun `what musicbrainz is asked`() {
        assertEquals("tag:\"hip hop\" AND country:NL AND begin:[* TO 1999]", SongFinder.query(SongFilters(genre = SongGenre.HIP_HOP, country = "NL", decade = 1990)))
        assertEquals("tag:[* TO *] AND begin:[1960 TO 1989]", SongFinder.query(SongFilters(decade = 1980)))
        val nirvana = JSONObject("""{"tags":[{"name":"grunge","count":40},{"name":"hip hop","count":1}]}""")
        assertFalse(SongFinder.isMostly(nirvana, SongGenre.HIP_HOP))
        assertTrue(SongFinder.isMostly(nirvana, null))
    }

    @Test
    fun `the page's id brings the filters back`() {
        val filters = SongFilters(SongMood.SAD, SongGenre.RNB, 2000, "US", "Guns N' Roses", SongKnown.GEMS)
        assertEquals(filters, SongFilters.ofPage(filters.pageId()))
        assertFalse(SongFilters(known = SongKnown.HITS).canFind)
    }

    @Test
    fun `a saved list never replaces a playlist`() {
        assertEquals("Rock", freeName("Rock", listOf("Pop")))
        assertEquals("Rock 3", freeName("Rock", listOf("rock", "Rock 2")))
    }

    private fun discover() = show { MusicDiscoverScreen(MusicCuration(), false, {}, {}, {}, {}, remember { FocusRequester() }, null) }

    @Test
    fun `nothing picked`() {
        discover()
        compose.onNode(hasText("Find Songs") and hasClickAction()).assertIsNotEnabled()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `everything picked`() {
        SongFilterChoice.filters = SongFilters(SongMood.MELANCHOLIC, SongGenre.SOUNDTRACK, 1990, "GB", "The Alan Parsons Project", SongKnown.GEMS)
        discover()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `no filters while the switch is off`() {
        SONG_FILTERS.set(context, false)
        discover()
        compose.onNode(hasText("Find Songs")).assertDoesNotExist()
    }

    @Test
    fun `the songs are saved as a playlist`() {
        val songs = (1..5).map { Song("v$it", "Song $it", "Artist $it", null) } + Song("sp:x", "Not Looked For Yet", "Artist", null) + Song("sp:y", "Not There", "Artist", null)
        val missing = MusicSpotifyStore::class.java.getDeclaredField("_missing").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (missing.get(MusicSpotify) as MutableStateFlow<Set<String>>).value = setOf("y")
        show { MusicDetailScreen(MusicDetailState(open = true, browseId = SongFilters(genre = SongGenre.ROCK).pageId(), title = "Rock", type = BrowseType.PLAYLIST, songs = songs), {}, {}, {}, {}, { _, _ -> }, {}) }
        compose.assertNothingCutOff { settle() }
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Save as Playlist") or hasText("Save as Playlist")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(songs.dropLast(1).map { it.videoId }, MusicLibrary.playlists.value.single { it.name == "Rock" }.songs.map { it.videoId })
    }
}
