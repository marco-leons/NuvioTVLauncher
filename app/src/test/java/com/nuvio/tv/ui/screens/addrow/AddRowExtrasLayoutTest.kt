package com.nuvio.tv.ui.screens.addrow

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.core.anime.AnimeFacts
import com.nuvio.tv.core.anime.AnimeRow
import com.nuvio.tv.core.homerows.HomeListKind
import com.nuvio.tv.core.homerows.HomeListRow
import com.nuvio.tv.core.homerows.HomeRowFilter
import com.nuvio.tv.core.homerows.PublicListCard
import com.nuvio.tv.core.letterboxd.LetterboxdFilm
import com.nuvio.tv.core.letterboxd.LetterboxdList
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.POSTER_RATINGS
import com.nuvio.tv.ui.components.PosterRating
import com.nuvio.tv.ui.screens.addon.CombineRowMenu
import com.nuvio.tv.ui.screens.addon.ShuffleRowMenu
import com.nuvio.tv.ui.screens.detail.AnimeSection
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** What Experimental adds to Add Row, to a row's menu and to a title's page, with long names. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AddRowExtrasLayoutTest {
    @get:Rule(order = 0) val byRemote = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }
    @get:Rule(order = 1) val compose = createComposeRule()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
    private val rows = List(9) { HomeListRow(id = "r$it", name = "A Public List With Quite A Long Name $it", kind = HomeListKind.TRAKT, listId = it + 1L) }
    private val adding = mockk<AddRowViewModel>(relaxed = true) {
        every { added } returns MutableStateFlow(setOf("anime:TRENDING"))
    }
    private val anime = mockk<AddAnimeViewModel> {
        every { covers } returns MutableStateFlow(AnimeRow.entries.associateWith { List(5) { p -> "file:///none$p.jpg" } })
    }
    private fun file(name: String, done: Int? = null, failed: Boolean = false) =
        LetterboxdFileList(LetterboxdList(LetterboxdList.Kind.LIST, name, List(1_234) { LetterboxdFilm("$it", null) }), name, done = done, failed = failed)
    private val upload = MutableStateFlow<LetterboxdUpload?>(null)
    private val letterboxd = mockk<AddLetterboxdViewModel>(relaxed = true) {
        every { profile } returns MutableStateFlow(
            AddRowCards("somebody", listOf(PublicListCard(HomeListRow(name = "Watched By Somebody_With_A_Long_Name", kind = HomeListKind.LETTERBOXD, owner = "somebody"), "Letterboxd", emptyList())), loading = false)
        )
        every { lists } returns MutableStateFlow(listOf(file("Watchlist"), file("A List With Quite A Long Name Of Its Own", done = 1_000), file("Another", failed = true)))
        every { upload } returns this@AddRowExtrasLayoutTest.upload
    }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun show(content: @Composable () -> Unit) {
        asTelevision()
        compose.setContent {
            NuvioTheme { CompositionLocalProvider(LocalInputModeManager provides remote) { Column(Modifier.fillMaxSize()) { content() } } }
        }
        settle()
    }

    private fun onTv(content: @Composable () -> Unit) {
        show(content)
        compose.assertNothingCutOff { settle() }
    }

    /** The switches outlive a test. */
    @After
    fun off() = listOf(MORE_ROW_FILTERS, POSTER_RATINGS).forEach { it.set(context, false) }

    @Test
    fun `more filters`() {
        MORE_ROW_FILTERS.set(context, true)
        val filter = HomeRowFilter(country = "GB", minVotes = 10_000, allGenres = true).withGenres(listOf("genre_35", "genre_878", "genre_27")).withServices(listOf(8, 9))
        every { adding.preview } returns MutableStateFlow(AddRowPreview(filter, loading = false))
        onTv { AddOwnFilters(adding) }
        compose.onNodeWithText("Match: All Genres").assertIsDisplayed()
    }

    @Test fun anime() = onTv { AddAnimeRows(adding, anime) }
    @Test fun letterboxd() = onTv { AddLetterboxd(adding, {}, letterboxd) }

    private fun press(text: String) {
        compose.onNode(hasClickAction() and hasText(text, substring = true)).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    @Test
    fun `picking several`() {
        var picked by mutableStateOf(listOf(1, 3))
        onTv {
            val first = remember { FocusRequester() }
            NuvioMenuDialog("Genre", {}) { PickSeveral(List(6) { it to "A Long Genre $it" }, picked, { picked = it }, first) }
        }
        press("A Long Genre 3")
        assertEquals(listOf(1), picked)
        press("A Long Genre 5")
        assertEquals(listOf(1, 5), picked)
    }

    @Test
    fun `sending the file`() = onTv {
        LetterboxdUploadPage(LetterboxdUpload(Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888), "http://192.168.178.200:8120")) {}
    }

    @Test
    fun `sending without a network`() = onTv { LetterboxdUploadPage(LetterboxdUpload(problem = "No network. Connect this TV to the internet first.")) {} }

    @Test fun `shuffle menu`() = onTv { ShuffleRowMenu(rows[0], {}, {}) }
    @Test fun `combine menu`() = onTv { CombineRowMenu(rows[0], rows, {}, {}) }
    @Test fun `nothing to combine`() = onTv { CombineRowMenu(rows[0], rows.take(1), {}, {}) }

    @Test
    fun `about an anime`() {
        show { AnimeSection(AnimeFacts("とても長い名前のアニメ", "FALL", 2026, "A Studio With A Long Name", "LIGHT_NOVEL", 91, 1_800_000_000), "A Name") }
        compose.onNodeWithText("91%", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `a rating on the smallest poster`() {
        POSTER_RATINGS.set(context, true)
        val title = MetaPreview(
            id = "tt1", type = ContentType.MOVIE, name = "x", poster = null, posterShape = PosterShape.POSTER, background = null, logo = null,
            description = null, releaseInfo = null, imdbRating = 9.9f, genres = emptyList()
        )
        show { Box(Modifier.size(70.dp, 105.dp)) { PosterRating(title) } }
        compose.onNodeWithText("9.9", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xhdpi")
    fun `on a phone`() {
        compose.setContent { NuvioTheme { Column { AddLetterboxd(adding, {}, letterboxd) } } }
        settle()
        compose.onNodeWithText("Watchlist").performClick()
        verify { letterboxd.pick(any(), any()) }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xhdpi")
    fun `sending the file from a phone`() {
        compose.setContent { NuvioTheme { LetterboxdUploadPage(LetterboxdUpload(Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888), "http://192.168.178.200:8120")) {} } }
        settle()
        compose.assertTapsFit()
    }
}
