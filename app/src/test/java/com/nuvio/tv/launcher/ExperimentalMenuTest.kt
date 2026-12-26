package com.nuvio.tv.launcher

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.LegacySidebarScaffold
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.ModernSidebarScaffold
import com.nuvio.tv.livetv.ui.LocalSideMenuFit
import com.nuvio.tv.mobile.LocalPhonePages
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Experimental in both side menus: OK opens its own menu, and Back or its top row goes back to the entry. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExperimentalMenuTest(private val modern: Boolean) {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "modern {0}")
        fun menus() = listOf(arrayOf<Any>(true), arrayOf<Any>(false))
    }

    private val main = listOf(
        DrawerItem("Home", "Home", icon = Icons.Default.Home),
        DrawerItem(EXPERIMENTAL_ROUTE, "Experimental", icon = Icons.Default.AutoAwesome, isGroup = true),
        DrawerItem("Settings", "Settings", icon = Icons.Default.Settings, pinnedBottom = true)
    )
    private val own = experimentalMenu("Experimental", ExperimentalPage.entries.map { it to it.name })
    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
    private var open by mutableStateOf(false)
    private var left = false

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun press(key: Int) {
        compose.runOnUiThread {
            compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        }
        settle()
        compose.runOnUiThread { compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key)) }
        settle()
    }

    private fun assertFocused(label: String) =
        compose.onNode(isFocused() and (hasText(label) or hasAnyDescendant(hasText(label))), useUnmergedTree = true).assertExists()

    private fun show() {
        asTelevision()
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(
                    LocalInputModeManager provides remote, LocalSideMenuFit provides true, LocalPhonePages provides { Box {} },
                    LocalContentFocusRequester provides remember { FocusRequester() }
                ) {
                    val held = remember { mutableStateOf(false) }
                    val nav = rememberNavController()
                    val items = if (open) own else main
                    if (modern) ModernSidebarScaffold(
                        longPressBackHeld = held, navController = nav, startDestination = "Home", currentRoute = "Home", rootRoutes = setOf("Home"),
                        drawerItems = items, selectedDrawerRoute = "Home".takeIf { !open }, selectedDrawerItem = main.first(), sidebarCollapsed = false,
                        modernSidebarBlurEnabled = false, hideBuiltInHeaders = false, activeProfileName = "", activeProfileColorHex = "#FFFFFF",
                        activeProfileAvatarImageUrl = null, showProfileSelector = false, onNavigate = {}, onExitApp = { left = true },
                        onToggleGroup = { open = !open }, onSidebarExpandedChange = { if (!it) open = false }
                    ) else LegacySidebarScaffold(
                        longPressBackHeld = held, navController = nav, startDestination = "Home", currentRoute = "Home", rootRoutes = setOf("Home"),
                        drawerItems = items, selectedDrawerRoute = "Home".takeIf { !open }, sidebarCollapsed = false, hideBuiltInHeaders = false,
                        onNavigate = {}, onExitApp = { left = true }, onToggleGroup = { open = !open }, onSidebarExpandedChange = { if (!it) open = false }
                    )
                }
            }
        }
        settle()
        back() // Back opens the menu
    }

    @Test
    fun `OK opens the menu on its first page and Back returns to the entry`() {
        show()
        assertFocused("Home")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertFocused("Experimental")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(open)
        assertFocused("TODAY")
        compose.assertNothingCutOff { settle() }
        back()
        assertTrue(!open && !left)
        assertFocused("Experimental")
    }

    @Test
    fun `the top row goes back too`() {
        show()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertFocused("Experimental")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(open)
        press(KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(false, open)
        assertFocused("Experimental")
    }
}
