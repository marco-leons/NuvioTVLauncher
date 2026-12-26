package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.launcher.TurnOnStart
import com.nuvio.tv.core.launcher.TurnOnTarget
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings -> Launcher: When the TV Turns On, with the remote. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class TurnOnStartSettingsTest {
    @get:Rule val compose = createComposeRule()

    private val hdmi = TurnOnTarget(isInput = true, id = "hw1", label = "HDMI 1")
    private val apps = (1..12).map { TurnOnTarget(isInput = false, id = "app$it", label = "App $it") }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun focused(text: String) = compose.onNode(hasText(text) and isFocused()).assertIsFocused()

    @Test
    fun `the list starts on the one chosen and goes from Off through the inputs to the apps`() {
        asTelevision()
        var picked: TurnOnTarget? = null
        compose.setContent {
            NuvioTheme { TurnOnTargetDialog(listOf(hdmi) + apps, hdmi.copy(label = "Old Name"), { picked = it }, {}) }
        }
        compose.waitForIdle()
        focused("HDMI 1")
        compose.assertNothingCutOff { compose.waitForIdle() }
        press(Key.DirectionUp)
        focused("Off")
        repeat(2) { press(Key.DirectionDown) }
        focused("App 1")
        compose.assertNothingCutOff { compose.waitForIdle() }
        press(Key.DirectionCenter)
        assertEquals(apps[0], picked)
    }

    @Test
    fun `the standby switch only shows with something chosen`() {
        asTelevision()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        TurnOnStart.setTarget(context, hdmi)
        compose.setContent { NuvioTheme { Column { TurnOnStartSettings() } } }
        compose.waitForIdle()
        compose.onNodeWithText("HDMI 1").assertExists()
        compose.onNodeWithText("Also After Standby").assertExists()
        compose.assertNothingCutOff { compose.waitForIdle() }
    }

    @Test
    fun `nothing chosen says Off`() {
        asTelevision()
        compose.setContent { NuvioTheme { Column { TurnOnStartSettings() } } }
        compose.waitForIdle()
        compose.onNodeWithText("Off").assertExists()
        compose.onNodeWithText("Also After Standby").assertDoesNotExist()
    }
}
