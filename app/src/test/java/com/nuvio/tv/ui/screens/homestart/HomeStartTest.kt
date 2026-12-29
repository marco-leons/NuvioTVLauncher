package com.nuvio.tv.ui.screens.homestart

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.core.homerows.HomeListPage
import com.nuvio.tv.core.homerows.HomeStart
import com.nuvio.tv.core.homerows.HomeStartAsk
import com.nuvio.tv.core.homerows.StarterHome
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.screens.addon.EditHomeScene
import com.nuvio.tv.ui.screens.addon.EditHomeStart
import com.nuvio.tv.ui.screens.addon.REMOTE
import com.nuvio.tv.ui.screens.addon.shot
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The page a new profile picks its Home on, on a TV, a phone and a tablet. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeStartTest {
    @get:Rule(order = 0) val byRemote = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()
    private val scene = EditHomeScene()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val ask = HomeStartAsk(context).apply { set(2, ask = true) }
    private val start = mockk<HomeStart>(relaxed = true) { coEvery { hasHome() } returns false }
    private val model by lazy {
        HomeStartViewModel(
            context, ask, start,
            mockk {
                every { profiles } returns MutableStateFlow(listOf(UserProfile(id = 1, name = "Sam", avatarColorHex = "#3A7D8C"), UserProfile(id = 2, name = "Kim", avatarColorHex = "#3A7D8C")))
                every { activeProfileId } returns MutableStateFlow(2)
            },
            mockk { coEvery { savedPosters(any()) } answers { scene.pictures(firstArg<String>().length) } },
            mockk { coEvery { load(any(), any()) } returns HomeListPage(emptyList(), hasMore = false) },
            mockk { every { homeApps } returns MutableStateFlow(emptyList()) }
        )
    }

    @After fun clear() { MobileMode.phoneDevice = false; MobileMode.touchscreen = null; EditHomeStart.openFirst = false }

    private fun settle(times: Int = 8) {
        compose.mainClock.autoAdvance = false
        repeat(times) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun onTv() {
        asTelevision()
        compose.setContent { CompositionLocalProvider(LocalInputModeManager provides REMOTE) { NuvioTheme { HomeStartScreen(model, scene.order, scene.edit) } } }
        settle(12)
    }

    private fun onTouch() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        MobileMode.phoneDevice = true
        MobileMode.touchscreen = true
        compose.setContent { NuvioTheme { HomeStartScreen(model, scene.order, scene.edit) } }
        settle(12)
    }

    private fun press(vararg names: String) = names.forEach { name ->
        val key = when (name) { "down" -> Key.DirectionDown; "right" -> Key.DirectionRight; else -> Key.DirectionCenter }
        compose.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
        settle()
    }
    private val keys = SemanticsMatcher("takes keys") { it.config.contains(SemanticsActions.OnClick) }
    private fun tap(text: String) { compose.onAllNodes(hasText(text) and keys).onFirst().performSemanticsAction(SemanticsActions.OnClick); settle() }
    private fun focused() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }

    @Test
    fun `every page on a TV`() {
        onTv()
        compose.shot("start-pick")
        assertTrue("${focused()}", "Choose What You Like" in focused())
        compose.assertNothingCutOff { settle() }
        tap("Choose What You Like")
        compose.shot("start-likes")
        compose.assertNothingCutOff { settle() }
        tap("Next")
        tap("Comedy")
        tap("Netflix")
        compose.shot("start-taste")
        compose.assertNothingCutOff { settle() }
        tap("Next")
        compose.shot("start-ready")
        assertTrue("${focused()}", "Go to Home" in focused())
        compose.assertNothingCutOff { settle() }
        tap("Edit Home First")
        coVerify(exactly = 1) { start.use(match { rows -> rows.size == 5 }, any(), match { it.size == 9 }) }
        assertEquals(emptySet<String>(), ask.asking.value)
        assertTrue(EditHomeStart.openFirst)
    }

    @Test
    fun `a ready-made Home shows when it has the highlight and is used after OK`() {
        onTv()
        press("down")
        compose.shot("start-film")
        assertEquals(StarterHome.FILM_LOVER, model.state.value.home)
        press("ok", "ok")
        coVerify(exactly = 1) { start.use(StarterHome.FILM_LOVER.rows, any(), any()) }
        assertEquals(emptySet<String>(), ask.asking.value)
    }

    @Test
    fun `the standard Home changes nothing`() {
        onTv()
        repeat(5) { press("down") }
        compose.shot("start-standard")
        press("ok")
        coVerify(exactly = 0) { start.use(any(), any(), any()) }
        assertEquals(emptySet<String>(), ask.asking.value)
    }

    @Test
    fun `a profile that has a Home by now isn't asked`() {
        coEvery { start.hasHome() } returns true
        onTv()
        assertEquals(emptySet<String>(), ask.asking.value)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xhdpi")
    fun `on a phone`() = byFinger("phone")

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    fun `on a tablet held upright`() = byFinger("tablet")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun `on a tablet held sideways`() = byFinger("wide")

    private fun byFinger(name: String) {
        onTouch()
        tap("Film Lover")
        compose.shot("start-$name")
        compose.assertTapsFit()
        coVerify(exactly = 0) { start.use(any(), any(), any()) }
        tap("Choose What You Like")
        tap("Next")
        compose.shot("start-$name-likes")
        compose.assertTapsFit()
        tap("Next")
        compose.shot("start-$name-taste")
        compose.assertTapsFit()
        tap("Next")
        compose.shot("start-$name-ready")
        compose.assertTapsFit()
        tap("Go to Home")
        coVerify(exactly = 1) { start.use(any(), any(), any()) }
    }
}
