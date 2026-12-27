package com.nuvio.tv.ui.screens.smarthome

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.nuvio.tv.cameras.Camera
import com.nuvio.tv.core.smarthome.AlertBook
import com.nuvio.tv.core.smarthome.AlertTopic
import com.nuvio.tv.core.smarthome.HomeAlert
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The Smart Home page and its pop-ups, on a TV and a phone: nothing cut off, and the buttons do what they say. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmartHomePageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val cameras = listOf(Camera("Front Door", "rtsp://a"), Camera("Garden", "rtsp://b"))
    private val door = AlertTopic("tv-door", camera = "rtsp://a")
    private val now = System.currentTimeMillis() / 1000
    private val long = HomeAlert("9", door.link, "The washing machine in the basement is done with its very long program", "Take it out before it smells. ".repeat(30), now - 90_000)
    private val book = AlertBook(listOf(door, AlertTopic("a-topic-with-the-longest-name-there-can-be-on-any-server-1234567", "http://192.168.1.5:8080")), listOf(HomeAlert("1", door.link, "", "Someone is at the door", now), long))
    private val done = mutableListOf<String>()
    private val actions = SmartHomeActions({ done += "home" }, { done += "cameras" }, { done += "add" }, { done += it.name }, { done += "alert ${it.id}" }, { done += "clear" })

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun draw(tv: Boolean = true, content: @Composable () -> Unit) {
        if (tv) asTelevision()
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().pageBackground()) { content() } } }
        settle()
    }

    private fun press(text: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true))
        settle()
        compose.onAllNodes(hasText(text, substring = true) and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    @Test
    fun `everything on the page does what it says`() {
        draw { SmartHomeContent(true, cameras, book, actions) }
        compose.picture("smart-home")
        compose.onNode(isFocused() and hasText("Google Home")).assertIsDisplayed()
        listOf("Google Home", "2 cameras", "Opens Front Door", "Add a Topic", "Clear all", "Someone is at", "The washing").forEach(::press)
        assertEquals(listOf("home", "cameras", "tv-door", "add", "clear", "alert 1", "alert 9"), done)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `a TV without the panel says so and starts on the cameras`() {
        draw { SmartHomeContent(false, emptyList(), AlertBook(), actions) }
        compose.picture("smart-home-empty")
        compose.onNode(hasText("doesn't have Google", substring = true)).assertIsDisplayed()
        compose.onNode(isFocused() and hasText("Cameras")).assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    @Config(qualifiers = "w411dp-h924dp-port-xhdpi")
    fun `on a phone`() {
        draw(tv = false) { SmartHomeContent(true, cameras, book, actions) }
        compose.picture("smart-home-phone")
        compose.assertTapsFit()
    }

    @Test
    fun `a long alert is whole, with its camera`() {
        draw { AlertDialog(long, cameras[0]) {} }
        compose.picture("smart-home-alert")
        compose.onNode(isFocused() and hasText("Open the Camera")).assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `the code for the phone`() {
        draw { Column(Modifier.width(480.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { TopicCode(door) { done += "closed" } } }
        settle()
        compose.picture("smart-home-code")
        compose.onNode(hasText("https://ntfy.sh/tv-door")).assertIsDisplayed()
        compose.assertNothingCutOff { settle() }
    }
}
