package com.nuvio.tv.ui.screens.addrow

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.core.discover.DiscoverSliceGroup
import com.nuvio.tv.core.homerows.CollectionPack
import com.nuvio.tv.core.homerows.HomeListKind
import com.nuvio.tv.core.homerows.HomeListRow
import com.nuvio.tv.core.homerows.HomeRowFilter
import com.nuvio.tv.core.homerows.PublicListCard
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.livetv.home.HomeRowsSetupViewModel
import com.nuvio.tv.ui.screens.addon.CatalogOrderItem
import com.nuvio.tv.ui.screens.addon.CatalogOrderUiState
import com.nuvio.tv.ui.screens.addon.CatalogOrderViewModel
import com.nuvio.tv.ui.screens.discover.DiscoverPickerState
import com.nuvio.tv.ui.screens.discover.DiscoverPickerTile
import com.nuvio.tv.ui.screens.discover.DiscoverPickerViewModel
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Add Row's pages with long names and full rows, on a TV and on an upright phone. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AddRowLayoutTest {
    /** As on a TV, where a highlight whose card goes away falls on the first thing on the page. Before the page is there. */
    @get:Rule(order = 0) val byRemote = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }
    @get:Rule(order = 1) val compose = createComposeRule()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
    private val cards = List(14) {
        val row = HomeListRow(name = "A Public List With Quite A Long Name $it", kind = HomeListKind.TRAKT, listId = it + 1L)
        PublicListCard(row, "MDBList · somebody with a long name · 1400 items", List(5) { p -> "file:///none$p.jpg" })
    }
    private val adding = mockk<AddRowViewModel>(relaxed = true) {
        every { full } returns MutableStateFlow(false)
        every { savedSlices } returns MutableStateFlow(setOf("tile1"))
        every { added } returns MutableStateFlow(setOf(cards[1].row.sourceKey))
        every { site } returns MutableStateFlow(null)
        every { publicLists } returns MutableStateFlow(AddRowCards(cards = cards, loading = false))
        every { series } returns MutableStateFlow(AddRowCards(cards = cards, loading = false))
        every { preview } returns MutableStateFlow(AddRowPreview(HomeRowFilter(genre = "genre_878", service = 8, yearFrom = 2020, yearTo = 2029), loading = false))
    }
    private val slices = mockk<DiscoverPickerViewModel>(relaxed = true) {
        every { state } returns MutableStateFlow(
            DiscoverPickerState(DiscoverSliceGroup.MOOD, List(14) { DiscoverPickerTile("tile$it", "A Mood With A Long Name $it", "file:///none.jpg") })
        )
    }
    private val order = mockk<CatalogOrderViewModel>(relaxed = true) {
        every { uiState } returns MutableStateFlow(CatalogOrderUiState(isLoading = false, items = List(9) {
            CatalogOrderItem(
                key = if (it < 2) "collection_$it" else "addon_movie_$it", disableKey = "$it", catalogName = "A Catalog With Quite A Long Name $it",
                addonName = if (it < 2) "3 folders" else "Some Add-on", addonId = if (it < 2) "" else "addon", typeLabel = "movie",
                isDisabled = it % 2 == 0, canMoveUp = true, canMoveDown = true, canMove = true
            )
        }))
    }
    private val packs = mockk<CollectionPacksViewModel>(relaxed = true) {
        every { states } returns MutableStateFlow(mapOf(CollectionPack.KAPTAIN to PackState(List(14) {
            Collection("$it", "A Collection With Quite A Long Name $it", folders = listOf(CollectionFolder("$it", "Folder", coverImageUrl = "file:///none.jpg")))
        }), CollectionPack.PERFECT to PackState(failed = true)))
        every { added } returns MutableStateFlow(setOf("1"))
    }
    private val ownRows = mockk<HomeRowsSetupViewModel>(relaxed = true) { every { favoritesCount } returns MutableStateFlow(1234) }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun onTv(page: AddRowPage) = onTv {
        when (page) {
            AddRowPage.DISCOVER -> AddDiscoverRows(adding, slices)
            AddRowPage.PUBLIC_LISTS -> AddPublicLists(adding) {}
            AddRowPage.COLLECTIONS -> AddCollections(adding, order, packs) {}
            AddRowPage.OWN -> AddOwnFilters(adding)
            else -> AddAddonRows(order)
        }
    }

    private fun onTv(content: @Composable () -> Unit) {
        asTelevision()
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalInputModeManager provides remote) {
                    Column(Modifier.fillMaxSize()) { content() }
                }
            }
        }
        settle()
        compose.assertNothingCutOff { settle() }
    }

    @Test fun discover() = onTv(AddRowPage.DISCOVER)
    @Test fun `public lists`() = onTv(AddRowPage.PUBLIC_LISTS)
    @Test fun collections() = onTv(AddRowPage.COLLECTIONS)
    @Test fun `a shared pack`() = onTv { AddPackCollections(CollectionPack.KAPTAIN, packs) {} }
    @Test fun `own filters`() = onTv(AddRowPage.OWN)
    @Test fun `add-ons`() = onTv(AddRowPage.ADDONS)

    @Test
    fun `the whole page on a TV`() {
        asTelevision()
        compose.setContent {
            NuvioTheme { CompositionLocalProvider(LocalInputModeManager provides remote) { AddRowScreen({}, adding, slices, order, ownRows, packs) } }
        }
        settle()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `a pack opens with OK and Back returns to its card`() {
        asTelevision()
        val keys = SemanticsMatcher("takes keys") { it.config.contains(SemanticsProperties.Focused) }
        fun item(text: String) = compose.onNode(hasText(text) and keys)
        fun press(key: Key) { compose.onRoot().performKeyInput { pressKey(key) }; settle() }
        compose.setContent {
            NuvioTheme { CompositionLocalProvider(LocalInputModeManager provides remote) { AddRowScreen({}, adding, slices, order, ownRows, packs) } }
        }
        settle()
        repeat(AddRowPage.COLLECTIONS.ordinal) { press(Key.DirectionDown) }
        item(CollectionPack.KAPTAIN.title).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        press(Key.DirectionCenter)
        item("Add All").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        item(CollectionPack.KAPTAIN.title).assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xhdpi")
    fun `on a phone`() {
        compose.setContent { NuvioTheme { AddRowScreen({}, adding, slices, order, ownRows, packs) } }
        settle()
        compose.assertTapsFit()
        compose.onNodeWithText("A Mood With A Long Name 0").performClick()
        verify { adding.toggleSlice("tile0") }
    }
}
