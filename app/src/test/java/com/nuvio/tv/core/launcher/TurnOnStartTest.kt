package com.nuvio.tv.core.launcher

import android.app.Application
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import com.nuvio.tv.MainActivity
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** What opens when the TV turns on, after a restart and after standby. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class)
class TurnOnStartTest {
    private val app = RuntimeEnvironment.getApplication()
    private val realOpener = TurnOnStart.opener
    private val opened = mutableListOf<String>()
    private var opens = true
    private val kodi = TurnOnTarget(isInput = false, id = "org.xbmc.kodi", label = "Kodi")
    private val hdmi = TurnOnTarget(isInput = true, id = "tv/.Hdmi/HW1", label = "HDMI 1")

    @Before
    fun setUp() {
        TurnOnStart.opener = { _, target -> opened += target.id; opens }
        TurnOnStart.userTookOver()
        boot(1)
    }

    @After
    fun tearDown() {
        TurnOnStart.userTookOver()
        TurnOnStart.opener = realOpener
        StartPageReturn.screenChanged(true)
    }

    private fun boot(count: Int) = Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, count)

    private fun later(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

    @Test
    fun `nothing chosen opens nothing`() {
        TurnOnStart.nuvioResumed(app)
        TurnOnStart.woke(app)
        assertFalse(TurnOnStart.takesOver(app))
        assertFalse(TurnOnStart.openedThisBoot(app))
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `the choice is kept, and Off clears it`() {
        TurnOnStart.setTarget(app, hdmi)
        assertEquals(hdmi, TurnOnStart.target(app))
        TurnOnStart.setTarget(app, null)
        assertNull(TurnOnStart.target(app))
    }

    @Test
    fun `choosing an app doesn't open it until the next restart, and then once`() {
        TurnOnStart.setTarget(app, kodi)
        TurnOnStart.nuvioResumed(app)
        assertTrue(opened.isEmpty())
        boot(2)
        TurnOnStart.nuvioResumed(app)
        assertEquals(listOf(kodi.id), opened)
        assertTrue(TurnOnStart.openedThisBoot(app))
        // Home pressed straight after it: Nuvio stays.
        TurnOnStart.nuvioResumed(app)
        assertEquals(1, opened.size)
    }

    @Test
    fun `Nuvio first opened long after a restart isn't the TV turning on`() {
        TurnOnStart.setTarget(app, kodi)
        boot(2)
        later(6 * 60_000L)
        TurnOnStart.nuvioResumed(app)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `waking opens it, and the Home the TV sends as it wakes doesn't cover it`() {
        TurnOnStart.setTarget(app, kodi)
        TurnOnStart.woke(app)
        TurnOnStart.nuvioResumed(app)
        assertEquals(2, opened.size)
        later(5_000)
        TurnOnStart.nuvioResumed(app)
        assertEquals(2, opened.size)
    }

    @Test
    fun `waking keeps what was on screen with After Standby off`() {
        TurnOnStart.setTarget(app, kodi)
        TurnOnStart.setAfterStandby(app, false)
        assertFalse(TurnOnStart.opensOnWake(app))
        TurnOnStart.woke(app)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `an HDMI input the TV hasn't listed yet is tried again, until the user takes over`() {
        opens = false
        TurnOnStart.setTarget(app, hdmi)
        boot(2)
        TurnOnStart.nuvioResumed(app)
        later(2_000)
        assertEquals(3, opened.size)
        TurnOnStart.userTookOver()
        later(20_000)
        assertEquals(3, opened.size)
    }

    @Test
    fun `the launcher's own starts put it back at most twice and never put Nuvio over it`() {
        TurnOnStart.setTarget(app, kodi)
        TurnOnStart.woke(app)
        repeat(4) { assertTrue(TurnOnStart.takesOver(app)) }
        assertEquals(3, opened.size)
        later(5_000)
        assertFalse(TurnOnStart.takesOver(app))
    }

    @Test
    fun `a Home press after waking brings Nuvio up, the Home that woke the TV doesn't`() {
        LauncherSetup.allowAccessibilityFallback(app)
        val store = mockk<ButtonMappingDataStore>(relaxed = true) { every { state } returns flowOf(ButtonMapperPersistedState()) }
        ButtonKeyEventHandler(ButtonMappingRepository(store), mockk(relaxed = true), mockk(relaxed = true))
        val service = Robolectric.buildService(LauncherAccessibilityService::class.java).create().get()
        val onKeyEvent = LauncherAccessibilityService::class.java.getDeclaredMethod("onKeyEvent", KeyEvent::class.java)
        onKeyEvent.isAccessible = true
        fun home() = SystemClock.uptimeMillis().let { at ->
            listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { onKeyEvent.invoke(service, KeyEvent(at, at, it, KeyEvent.KEYCODE_HOME, 0)) }
        }
        TurnOnStart.setTarget(app, kodi)
        later(1_000)
        StartPageReturn.screenChanged(false)
        StartPageReturn.screenChanged(true)
        TurnOnStart.woke(app)
        home()
        assertNull(shadowOf(app).nextStartedActivity)
        assertTrue(opened.size > 1)
        later(3_200) // Still held in front, but no longer the TV's own Home.
        home()
        assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity?.component?.className)
    }
}
