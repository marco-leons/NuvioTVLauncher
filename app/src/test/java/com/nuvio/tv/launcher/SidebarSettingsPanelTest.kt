package com.nuvio.tv.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.CustomPosterQrState
import com.nuvio.tv.ui.screens.settings.LayoutSettingsContent
import com.nuvio.tv.ui.screens.settings.LayoutSettingsUiState
import com.nuvio.tv.ui.screens.settings.LayoutSettingsViewModel
import com.nuvio.tv.ui.screens.settings.LocalSettingsDepth
import com.nuvio.tv.ui.screens.settings.LocalSettingsHeaderShown
import com.nuvio.tv.ui.screens.settings.PAGES_WITH_SETTINGS
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsDepth
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.screens.settings.StreamBadgeSettingsUiState
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Holding OK on a page in the side menu: its settings at the edge of the screen. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SidebarSettingsPanelTest {
    @get:Rule val compose = createComposeRule()
    private var done = ""

    private fun show() {
        compose.setContent {
            NuvioTheme {
                Box(Modifier.fillMaxSize())
                SidebarPanel("Live TV", canMove = true, onMove = { done = "move" }, onHide = { done = "hide" }, onClose = { done = "close" }) { first ->
                    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
                    androidx.compose.foundation.layout.Column {
                        SettingsActionRow("Default Sort Order", "How each group is sorted unless you pick another", "A to Z", {}, Modifier.focusRequester(first))
                        SettingsToggleRow("Show Description", "The text about the show", true, {})
                    }
                }
            }
        }
        settle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isDialog()).performKeyInput { pressKey(key) }
        settle()
    }

    @Test fun `it opens on the first setting, with Move and Hide above it`() {
        show()
        compose.onNode(isFocused()).assert(hasText("Default Sort Order"))
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertTrue(done, done == "move" || done == "hide")
        val first = done
        press(if (first == "move") Key.DirectionRight else Key.DirectionLeft)
        press(Key.DirectionCenter)
        assertEquals(setOf("move", "hide"), setOf(first, done))
    }

    @Test fun `nothing on it is cut off`() {
        show()
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `Home's settings fit in it`() {
        val model = mockk<LayoutSettingsViewModel>(relaxed = true) {
            every { uiState } returns MutableStateFlow(LayoutSettingsUiState())
            every { streamBadgeUiState } returns MutableStateFlow(StreamBadgeSettingsUiState())
            every { customPosterQrState } returns MutableStateFlow(CustomPosterQrState())
        }
        compose.setContent {
            NuvioTheme {
                Box(Modifier.fillMaxSize())
                SidebarPanel("Home", canMove = true, onMove = {}, onHide = {}, onClose = {}) { first ->
                    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
                    CompositionLocalProvider(LocalSettingsDepth provides SettingsDepth(all = false), LocalSettingsHeaderShown provides false) {
                        LayoutSettingsContent(model, first, homeOnly = true, onNavigateToCatalogOrder = {}, onNavigateToCollections = {})
                    }
                }
            }
        }
        settle()
        compose.onNode(isFocused()).assert(hasText("Home Layout", substring = true))
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `every page of the menu has a route, and only Search and Library have no settings`() {
        PAGES_WITH_SETTINGS.forEach { assertTrue(it, SidebarPageMenuRequest.routeOf(it) != null) }
        assertEquals(setOf(SideMenuPages.SEARCH, SideMenuPages.LIBRARY), SideMenuPages.DEFAULT_ORDER.toSet() - PAGES_WITH_SETTINGS)
    }
}
