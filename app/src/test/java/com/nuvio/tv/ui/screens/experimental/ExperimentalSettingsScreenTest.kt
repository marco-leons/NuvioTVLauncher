package com.nuvio.tv.ui.screens.experimental

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ExperimentalSettings
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.SettingsTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExperimentalSettingsScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val first = ExperimentalSwitch("test_first", R.string.nav_home, R.string.experimental_sub)
    private val second = ExperimentalSwitch("test_second", R.string.nav_library, R.string.experimental_sub)

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    @Test
    fun `switches start off, and OK turns one on and keeps it`() {
        asTelevision()
        compose.setContent {
            NuvioTheme {
                SettingsTheme {
                    ExperimentalSettingsScreen(
                        listOf(ExperimentalSection(R.string.nav_search, listOf(first)), ExperimentalSection(R.string.nav_discover, listOf(second)))
                    )
                }
            }
        }
        settle()
        assertFalse(first.on(context).value)
        compose.onNode(isToggleable() and hasText(context.getString(R.string.nav_library))).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.onNode(isToggleable() and hasText(context.getString(R.string.nav_library))).assertIsOn()
        assertTrue(second.on(context).value)
        assertFalse(first.on(context).value)
        ExperimentalSettings.reload(context)
        assertTrue(second.on(context).value)
        compose.assertNothingCutOff { settle() }
    }
}
