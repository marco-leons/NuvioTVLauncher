package com.nuvio.tv.ui.screens.addon

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.core.homerows.CollectionPack
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.screens.addrow.AddRowTab
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import io.mockk.verify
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

/** Edit Home and its Add a Row, with long names, on a TV, a phone and a tablet. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditHomeTest {
    /** As on a TV, where a highlight whose card goes away falls on the first thing on the page. Before the page is there. */
    @get:Rule(order = 0) val byRemote = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()
    private val scene = EditHomeScene()

    @After fun clear() { MobileMode.phoneDevice = false; MobileMode.touchscreen = null }

    private fun settle(times: Int = 8) {
        compose.mainClock.autoAdvance = false
        repeat(times) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent(content)
        settle(12)
    }

    private fun onTv(startAt: String? = null) {
        asTelevision()
        show { scene.TvPage(startAt) }
    }

    private fun onTouch() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        MobileMode.phoneDevice = true
        MobileMode.touchscreen = true
        show { scene.Page() }
    }

    private val keys = SemanticsMatcher("takes keys") { it.config.contains(SemanticsProperties.Focused) }
    private fun item(text: String) = compose.onAllNodes(hasText(text) and keys).onFirst()
    private fun press(first: Key, second: Key? = null, third: Key? = null, fourth: Key? = null) = listOfNotNull(first, second, third, fourth).forEach { key ->
        compose.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
        settle()
    }
    private fun focused() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString { node ->
        (node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } + node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }).joinToString(" ")
    }
    private fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle() }
    private fun names() = scene.state.value.items.map { it.catalogName.last() }.joinToString("")

    @Test
    fun `a TV opens on the row's buttons and nothing is cut off`() {
        onTv(startAt = "addon_movie_3")
        compose.shot("tv-open")
        assertEquals("Move", focused())
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `moving a row with the remote`() {
        onTv()
        press(Key.DirectionCenter, Key.DirectionDown, Key.DirectionDown)
        compose.shot("tv-move")
        assertEquals("120345678", names())
        press(Key.DirectionCenter)
        assertEquals("Move", focused())
        assertEquals(null, scene.state.value.movingKey)
        compose.shot("tv-dropped")
    }

    @Test
    fun `Add Below opens the picker with the row in its place`() {
        onTv(startAt = "addon_movie_3")
        press(Key.DirectionRight)
        assertEquals("Add Below", focused())
        compose.shot("tv-gap")
        press(Key.DirectionCenter)
        compose.shot("tv-picker")
        press(Key.DirectionDown, Key.DirectionRight)
        compose.shot("tv-preview")
        back()
        assertEquals("Move", focused())
        verify { scene.edit.aim("addon_movie_3", any()) }
    }

    @Test
    fun `an added row gets the highlight`() {
        onTv(startAt = "addon_movie_3")
        press(Key.DirectionRight, Key.DirectionCenter)
        scene.landed.value = "addon_movie_5"
        settle()
        assertEquals("Move", focused())
        compose.shot("tv-landed")
    }

    @Test
    fun `Remove takes it off, stays on the next row and offers Undo`() {
        onTv(startAt = "addon_movie_3")
        press(Key.DirectionRight, Key.DirectionRight)
        assertEquals("Remove", focused())
        press(Key.DirectionCenter)
        assertEquals("01245678", names())
        assertEquals("Move", focused())
        compose.shot("tv-removed")
        item("Undo").performSemanticsAction(SemanticsActions.OnClick)
        verify { scene.edit.undo() }
    }

    @Test
    fun `More changes the buttons, and Back brings them back`() {
        onTv(startAt = "addon_movie_3")
        press(Key.DirectionRight, Key.DirectionRight, Key.DirectionRight, Key.DirectionCenter)
        compose.shot("tv-more")
        assertEquals("Rename", focused())
        press(Key.DirectionLeft)
        assertEquals("Back", focused())
        press(Key.DirectionCenter)
        assertEquals("Move", focused())
        press(Key.DirectionRight, Key.DirectionRight, Key.DirectionRight, Key.DirectionCenter)
        back()
        assertEquals("Move", focused())
    }

    @Test
    fun `More opens the editor of a collection of your own and Back returns to its row`() {
        asTelevision()
        var onPage by mutableStateOf(true)
        show {
            val pages = rememberSaveableStateHolder() // Keeps what the page saves while another one is open, as navigation does
            if (onPage) pages.SaveableStateProvider("edit home") { scene.TvPage(startAt = "addon_movie_0") }
        }
        fun openEditor() {
            press(Key.DirectionRight, Key.DirectionRight, Key.DirectionRight, Key.DirectionCenter)
            assertEquals("Edit Collection", focused())
            press(Key.DirectionCenter)
            assertEquals("2", scene.edited)
        }
        press(Key.DirectionDown, Key.DirectionDown)
        openEditor()
        scene.edited = null
        onPage = false; settle()
        onPage = true; settle(12)
        openEditor()
        compose.shot("tv-collection")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `the top and the end`() {
        onTv()
        press(Key.DirectionUp)
        item("Add a Row").performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        compose.shot("tv-top")
        item("Add a Row at the End").performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        compose.shot("tv-end")
        press(Key.DirectionCenter)
        compose.shot("tv-end-picker")
        verify { scene.edit.aim("addon_movie_6", any()) }
    }

    private fun openTab(tab: AddRowTab) {
        onTv(startAt = "addon_movie_3")
        press(Key.DirectionRight, Key.DirectionCenter)
        repeat(tab.ordinal) { press(Key.DirectionRight) }
        compose.shot("tab-${tab.name}")
        // The rows' own buttons are behind the picker, where the highlight can't go while it is open.
        compose.assertNothingCutOff(skip = { it in setOf("Move", "Add Below", "Remove", "More") }) { settle() }
    }

    @Test fun `for you`() = openTab(AddRowTab.FOR_YOU)
    @Test fun discover() = openTab(AddRowTab.DISCOVER)
    @Test fun `public lists`() = openTab(AddRowTab.PUBLIC_LISTS)
    @Test fun collections() = openTab(AddRowTab.COLLECTIONS)
    @Test fun `add-ons`() = openTab(AddRowTab.ADDONS)
    @Test fun `live and sports`() = openTab(AddRowTab.LIVE_SPORTS)
    @Test fun `your own`() = openTab(AddRowTab.OWN)

    @Test
    fun `a pack opens with OK and Back returns to its card`() {
        onTv(startAt = "addon_movie_3")
        press(Key.DirectionRight, Key.DirectionCenter)
        repeat(AddRowTab.COLLECTIONS.ordinal) { press(Key.DirectionRight) }
        item(CollectionPack.KAPTAIN.title).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        press(Key.DirectionCenter)
        compose.shot("tv-pack")
        item("Add All").assertIsFocused()
        press(Key.DirectionRight, Key.DirectionCenter)
        item(CollectionPack.KAPTAIN.title).assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xhdpi")
    fun `on a phone`() {
        onTouch()
        compose.shot("phone-open")
        compose.assertTapsFit()
        compose.onNodeWithText("Add a Row").performClick()
        settle()
        compose.shot("phone-picker")
        compose.assertTapsFit()
        compose.onNodeWithText("A Mood With A Long Name 0").performClick()
        verify { scene.adding.toggleSlice("tile0") }
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    fun `on a tablet held upright`() {
        onTouch()
        compose.shot("tablet-open")
        compose.assertTapsFit()
        compose.onNodeWithText("Add a Row").performClick()
        settle()
        compose.shot("tablet-picker")
        compose.assertTapsFit()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun `on a tablet held sideways`() {
        onTouch()
        compose.shot("wide-open")
        compose.assertTapsFit()
        compose.onNodeWithText("Add a Row").performClick()
        settle()
        compose.onNodeWithText("A Mood With A Long Name 0").performClick()
        settle()
        compose.shot("wide-picker")
        compose.assertTapsFit()
        compose.onNodeWithText("Add Here").performClick()
        verify { scene.adding.toggleSlice("tile0") }
    }
}
