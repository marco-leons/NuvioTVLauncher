package com.nuvio.tv.ui.screens.experimental

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.launcher.HomeOverridePolicy
import com.nuvio.tv.core.notification.MutedApps
import com.nuvio.tv.core.notification.NOTIFICATION_POPUPS
import com.nuvio.tv.ui.screens.ambient.SCREENSAVER_OFF_AFTER
import com.nuvio.tv.ui.screens.ambient.SCREENSAVER_SCENE
import com.nuvio.tv.ui.screens.ambient.ScreensaverScene
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.savePicture
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.SettingsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The sections for Home, Apps and Notifications in Experimental › Settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeExperimentsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    @Test
    fun `every setting is whole, none is on, and no two share a key`() {
        asTelevision()
        val switches = EXPERIMENTAL_SECTIONS.flatMap { it.switches }
        assertEquals(switches.size, switches.map { it.key }.toSet().size)
        switches.forEach { assertFalse(it.key, it.on(context).value) }
        compose.setContent { NuvioTheme { SettingsTheme { ExperimentalSettingsScreen() } } }
        settle()
        compose.savePicture("experimental-settings")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `a muted app is listed and can be heard again`() {
        asTelevision()
        MutedApps.setMuted(context, "com.example.noisy", true)
        compose.setContent { NuvioTheme { SettingsTheme { ExperimentalSettingsScreen(listOf(NOTIFICATION_EXPERIMENTS)) } } }
        settle()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Muted Apps"))
        compose.onNode(hasClickAction() and hasText("Muted Apps")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.savePicture("muted-apps")
        compose.assertNothingCutOff { settle() }
        compose.onNode(hasClickAction() and hasText("com.example.noisy")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(emptySet<String>(), MutedApps.get(context))
    }

    @Test
    fun `what the screensaver shows is picked from a list`() {
        asTelevision()
        SCREENSAVER_OFF_AFTER.set(context, 30)
        compose.setContent { NuvioTheme { SettingsTheme { ExperimentalSettingsScreen(listOf(SCREENSAVER_EXPERIMENTS)) } } }
        settle()
        compose.savePicture("screensaver-settings")
        compose.assertNothingCutOff { settle() }
        compose.onNode(hasClickAction() and hasText("Screensaver Shows")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.savePicture("screensaver-choices")
        compose.assertNothingCutOff { settle() }
        compose.onNode(hasClickAction() and hasText("Paintings")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(ScreensaverScene.ART, SCREENSAVER_SCENE.get(context))
        compose.onNode(hasClickAction() and hasText("Paintings")).assertExists()
        SCREENSAVER_SCENE.set(context, ScreensaverScene.TITLES)
        SCREENSAVER_OFF_AFTER.set(context, 0)
    }

    @Test
    fun `the pop-ups keep the accessibility service on`() {
        assertFalse(HomeOverridePolicy.otherJobs(context))
        NOTIFICATION_POPUPS.set(context, true)
        assertTrue(HomeOverridePolicy.otherJobs(context))
        NOTIFICATION_POPUPS.set(context, false)
    }
}
