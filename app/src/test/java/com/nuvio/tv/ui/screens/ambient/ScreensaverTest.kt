package com.nuvio.tv.ui.screens.ambient

import android.content.Context
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.aerial.AerialVideos
import com.nuvio.tv.core.launcher.HomeOverridePolicy
import com.nuvio.tv.ui.screens.ambient.AmbientIdleController.Rest
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.savePicture
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.random.Random

/** What the screensaver can show, and the TV going to standby after it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensaverTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @After fun reset() { SCREENSAVER_OFF_AFTER.set(context, 0); SCREENSAVER_SCENE.set(context, ScreensaverScene.TITLES) }

    /** Lets [ms] pass, for the clock on the wall and for what waits. */
    private fun pass(ms: Long) {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeByFrame()
        ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    private fun press() = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)

    @Test
    fun `it starts out as it was, and a choice is kept`() {
        assertEquals(ScreensaverScene.TITLES, SCREENSAVER_SCENE.get(context))
        assertEquals(0, SCREENSAVER_OFF_AFTER.get(context))
        assertFalse(HomeOverridePolicy.otherJobs(context))
        SCREENSAVER_SCENE.set(context, ScreensaverScene.CLOCK)
        SCREENSAVER_OFF_AFTER.set(context, 30)
        com.nuvio.tv.launcher.ExperimentalSettings.reload(context)
        assertEquals(ScreensaverScene.CLOCK, SCREENSAVER_SCENE.get(context))
        assertEquals(30, SCREENSAVER_OFF_AFTER.get(context))
        assertTrue("the service that turns the TV off stays on", HomeOverridePolicy.otherJobs(context))
        assertEquals("a name this version doesn't know", ScreensaverScene.TITLES, SCREENSAVER_SCENE.of("GOOGLE_PHOTOS"))
    }

    @Test
    fun `it dims, goes off, and a press only wakes it`() {
        var offs = 0
        val controller = AmbientIdleController()
        compose.setContent { ScreensaverSleep(controller, idle = true, offAfterMinutes = 15) { offs++ } }
        pass(9 * 60_000L)
        assertEquals(Rest.AWAKE, controller.rest.value)
        pass(2 * 60_000L)
        assertEquals(Rest.DIMMED, controller.rest.value)
        assertTrue("the press that lights the screen does nothing else", controller.consumeKeyEvent(press()))
        assertEquals(Rest.AWAKE, controller.rest.value)
        assertFalse(controller.consumeKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP)))
        pass(9 * 60_000L)
        assertEquals("the wait started over", Rest.AWAKE, controller.rest.value)
        pass(2 * 60_000L)
        assertEquals(0, offs)
        pass(5 * 60_000L)
        assertEquals(Rest.OFF, controller.rest.value)
        assertEquals(1, offs)
    }

    @Test
    fun `it never counts while something plays, nor from before it`() {
        var offs = 0
        var idle by mutableStateOf(false)
        val controller = AmbientIdleController()
        compose.setContent { ScreensaverSleep(controller, idle, offAfterMinutes = 15) { offs++ } }
        pass(60 * 60_000L)
        assertEquals(Rest.AWAKE, controller.rest.value)
        compose.runOnUiThread { idle = true }
        pass(1_000)
        pass(5 * 60_000L)
        assertEquals("a film just ended", Rest.AWAKE, controller.rest.value)
        pass(6 * 60_000L)
        assertEquals(Rest.DIMMED, controller.rest.value)
        compose.runOnUiThread { idle = false }
        pass(1_000)
        assertEquals("a song started", Rest.AWAKE, controller.rest.value)
        assertEquals(0, offs)
    }

    @Test
    fun `off is never`() {
        val controller = AmbientIdleController()
        compose.setContent { ScreensaverSleep(controller, idle = true, offAfterMinutes = 0) { error("off") } }
        pass(300 * 60_000L)
        assertEquals(Rest.AWAKE, controller.rest.value)
    }

    @Test
    fun `an aerial video names its maker`() {
        asTelevision()
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { ScreensaverAerial(playing = false, playable = true) } }
        pass(500)
        assertEquals(1, AerialVideos.all.map { it.credit }.distinct().count { runCatching { compose.onNodeWithText(it).assertExists() }.isSuccess })
        compose.savePicture("saver-aerial")
    }

    @Test
    fun `a painting has its name under it`() {
        asTelevision()
        compose.mainClock.autoAdvance = false
        val files = System.getenv("TABLET_PAINTINGS")?.let { File(it).listFiles() }?.sorted()?.take(4).orEmpty()
        val pictures = files.map { android.graphics.BitmapFactory.decodeFile(it.path) }.ifEmpty { listOf(Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)) }
        var at by mutableStateOf(0)
        compose.setContent {
            NuvioTheme {
                val picture = pictures[at]
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) { PaintingSlide("The Starry Night", "Vincent van Gogh  •  1889", picture.asImageBitmap(), paintingGlow(picture).asImageBitmap(), { 1f }, { 1f }) {} }
            }
        }
        pictures.indices.forEach { compose.runOnUiThread { at = it }; pass(500); compose.savePicture("saver-art-$it") }
        compose.onNodeWithText("Vincent van Gogh  •  1889").assertExists()
    }

    @Test
    fun `the sky draws at every hour and in all weather`() {
        asTelevision()
        compose.mainClock.autoAdvance = false
        var now by mutableStateOf(720 to SkyWeather.CLEAR)
        compose.setContent { NuvioTheme { ScreensaverSky(now.first, now.second) } }
        listOf(720 to SkyWeather.PARTLY, 1180 to SkyWeather.CLEAR, 60 to SkyWeather.PARTLY, 800 to SkyWeather.RAIN, 600 to SkyWeather.SNOW, 480 to SkyWeather.FOG, 900 to SkyWeather.OVERCAST, 1400 to SkyWeather.RAIN).forEach {
            compose.runOnUiThread { now = it }
            pass(5_000)
            compose.savePicture("saver-sky-${it.first}-${it.second}")
        }
    }

    @Test
    fun `only a clock shows, also with the clock switched off elsewhere`() {
        asTelevision()
        compose.mainClock.autoAdvance = false
        com.nuvio.tv.ui.screens.home.LauncherClockVisibility.setShown(context, com.nuvio.tv.ui.screens.home.LauncherClockVisibility.Spot.AMBIENT_CLOCK, false)
        compose.setContent { NuvioTheme { ScreensaverClockOnly() } }
        pass(500)
        compose.onNodeWithText(java.text.SimpleDateFormat("yyyy", java.util.Locale.US).format(java.util.Date()), substring = true).assertDoesNotExist()
        compose.savePicture("saver-clock")
        com.nuvio.tv.ui.screens.home.LauncherClockVisibility.setShown(context, com.nuvio.tv.ui.screens.home.LauncherClockVisibility.Spot.AMBIENT_CLOCK, true)
    }

    @Test
    fun `the clock always moves a good way, inside the screen`() {
        val random = Random(1)
        var last = nextClockSpot(null, random)
        repeat(500) {
            val next = nextClockSpot(last, random)
            assertTrue(abs(next.horizontalBias) <= 1f && abs(next.verticalBias) <= 1f)
            assertTrue(abs(next.horizontalBias - last.horizontalBias) + abs(next.verticalBias - last.verticalBias) > 0.7f)
            last = next
        }
    }

    @Test
    fun `weather codes and the sun's way over the sky`() {
        assertEquals(SkyWeather.CLEAR, skyWeather(0))
        assertEquals(SkyWeather.PARTLY, skyWeather(2))
        assertEquals(SkyWeather.OVERCAST, skyWeather(3))
        assertEquals(SkyWeather.FOG, skyWeather(45))
        assertEquals(SkyWeather.RAIN, skyWeather(61))
        assertEquals(SkyWeather.SNOW, skyWeather(75))
        assertEquals(SkyWeather.RAIN, skyWeather(80))
        assertEquals(SkyWeather.SNOW, skyWeather(85))
        assertEquals(SkyWeather.RAIN, skyWeather(95))
        assertTrue(skyBodyAt(720).first)
        assertFalse(skyBodyAt(0).first)
        (0..1439).forEach { assertTrue("$it", skyBodyAt(it).second in 0f..1f) }
    }

    @Test
    fun `every painting has its own file, name and address`() {
        val all = AmbientArt.paintings
        assertEquals(all.size, all.map { it.file }.toSet().size)
        assertEquals(all.size, all.map { it.title to it.painter }.toSet().size)
        assertTrue(all.all { it.year in 1400..1925 && it.title.isNotBlank() && it.painter.isNotBlank() })
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/commons/thumb/e/ea/Van_Gogh_-_Starry_Night_-_Google_Art_Project.jpg/1920px-Van_Gogh_-_Starry_Night_-_Google_Art_Project.jpg",
            all.first { it.title == "The Starry Night" }.url
        )
        assertTrue(all.none { ' ' in it.url || ',' in it.url })
    }
}
