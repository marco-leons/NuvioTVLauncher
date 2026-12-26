package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.LocalOpenSidebar
import com.nuvio.tv.core.aerial.AerialVideos
import com.nuvio.tv.ui.components.DaySky
import com.nuvio.tv.ui.components.skyAt
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.savePicture
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Aerial videos where the carousel of titles is, driven by the remote's keys. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeAerialHeroTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var index = 0
    private var menuOpened = 0

    private fun settle() { compose.mainClock.advanceTimeBy(400); compose.waitForIdle() }
    private fun press(key: Key) { compose.onRoot().performKeyInput { pressKey(key) }; compose.waitForIdle(); settle() }

    @After fun off() = AERIAL_ON_HOME.set(context, false)

    @Test
    fun `right and OK go to another video, left opens the menu, and the maker is named`() {
        asTelevision()
        AERIAL_ON_HOME.set(context, true)
        val viewModel = mockk<HeroLandingViewModel>(relaxed = true) {
            every { enabled } returns MutableStateFlow(false) // the carousel is off: the videos don't need it
            every { settled } returns MutableStateFlow(true)
            every { slides } returns MutableStateFlow(emptyList())
            every { landing } returns true
            every { slideIndex } returns 0
            every { peek } returns HeroPeek()
            every { slideIndex = any() } answers { index = firstArg() }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme { CompositionLocalProvider(LocalOpenSidebar provides { menuOpened++ }) { HeroLandingHost(onOpen = { _, _ -> error("no title to open") }, scrollToTopTrigger = 0, viewModel = viewModel) { Box(androidx.compose.ui.Modifier) } } }
        }
        settle()
        compose.onNodeWithText(AerialVideos.all[0].credit).assertExists()
        compose.savePicture("aerial-hero")
        compose.assertNothingCutOff { settle() }
        press(Key.DirectionRight)
        assertEquals(1, index)
        compose.onNodeWithText(context.getString(AerialVideos.all[1].title)).assertExists()
        press(Key.DirectionCenter)
        assertEquals(2, index)
        repeat(AerialVideos.all.size) { press(Key.DirectionRight) }
        assertEquals("round again", 2, index)
        press(Key.DirectionLeft)
        assertEquals(1, menuOpened)
    }

    @Test
    fun `every video names its maker and is Commons' own copy`() {
        AerialVideos.listed.forEach {
            assertTrue(it.url, it.url.startsWith("https://upload.wikimedia.org/wikipedia/commons/transcoded/") && it.url.endsWith(".webm.1080p.vp9.webm"))
            assertTrue(it.credit, it.credit.contains("CC BY") && it.credit.first().isLetterOrDigit())
        }
        assertEquals(AerialVideos.listed.size, AerialVideos.listed.map { it.url }.toSet().size)
    }

    @Test
    fun `the sky changes evenly over the day, with stars only at night`() {
        assertEquals(1f, skyAt(0).stars, 0f)
        assertEquals(0f, skyAt(720).stars, 0f)
        assertEquals("the day ends as the next begins", skyAt(0), skyAt(1439))
        (1..1439).forEach { minute -> assertTrue("a jump at $minute", kotlin.math.abs(skyAt(minute).stars - skyAt(minute - 1).stars) < 0.02f) }
        compose.setContent { NuvioTheme { DaySky() } }
        compose.savePicture("day-sky")
    }
}
