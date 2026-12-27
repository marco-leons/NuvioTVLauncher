package com.nuvio.tv.ui.screens.web

import android.app.Activity
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import java.time.Duration
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper

/** The remote on a website: the arrows move a pointer and scroll, OK presses, holding it opens the menu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PointerFrameTest {
    private val taps = mutableListOf<Pair<Float, Float>>()
    private var scrolled = 0f
    private var at = 0f to 0f
    private var menus = 0
    private var plays = 0
    private lateinit var frame: PointerFrame
    private var downAt = 0L

    private fun page(activity: Activity, onTap: (Float, Float) -> Unit) = object : View(activity) {
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_UP) onTap(event.x, event.y)
            return true
        }
        override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_SCROLL) scrolled += event.getAxisValue(MotionEvent.AXIS_VSCROLL)
            at = event.x to event.y
            return true
        }
    }

    @Before fun show() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        frame = PointerFrame(activity, page(activity) { x, y -> taps += x to y }, { menus++ }, { plays++ })
        activity.setContentView(frame)
        ShadowLooper.idleMainLooper()
        // Frames come with the time, otherwise a held arrow never lets the looper go idle.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
    }

    private fun key(action: Int, code: Int, repeat: Int = 0): Boolean {
        val now = SystemClock.uptimeMillis()
        if (action == KeyEvent.ACTION_DOWN && repeat == 0) downAt = now
        return frame.dispatchKeyEvent(KeyEvent(downAt, now, action, code, repeat))
    }

    private fun hold(code: Int, ms: Long) {
        key(KeyEvent.ACTION_DOWN, code)
        repeat((ms / FRAME_MS).toInt()) { ShadowLooper.idleMainLooper(FRAME_MS, TimeUnit.MILLISECONDS) }
        key(KeyEvent.ACTION_UP, code)
        ShadowLooper.idleMainLooper()
    }

    @Test fun `it starts in the middle and OK presses there`() {
        hold(KeyEvent.KEYCODE_DPAD_CENTER, 50)
        assertEquals(listOf(frame.width / 2f to frame.height / 2f), taps)
        assertEquals(0, menus)
    }

    @Test fun `a short press moves a little, holding goes further, and it stops on release`() {
        val middle = frame.width / 2f
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT)
        val little = at.first - middle
        assertTrue("$little", little in 10f..60f)
        hold(KeyEvent.KEYCODE_DPAD_RIGHT, 600)
        val far = at.first
        assertTrue("$far", far - middle > 200f)
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
        assertEquals(far, at.first)
        assertEquals(0f, scrolled)
    }

    @Test fun `at the bottom the page scrolls and the pointer stays on it`() {
        hold(KeyEvent.KEYCODE_DPAD_DOWN, 3_000)
        assertTrue("$scrolled", scrolled < -3f)
        assertTrue("${at.second}", at.second < frame.height)
    }

    @Test fun `holding OK is the menu, once, and doesn't press`() {
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        repeat(12) {
            ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS)
            key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, it + 1)
        }
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, menus)
        assertTrue(taps.isEmpty())
    }

    @Test fun `a full-screen video gets the presses`() {
        val video = mutableListOf<Float>()
        frame.over = page(frame.context as Activity) { x, _ -> video += x }
        ShadowLooper.idleMainLooper()
        hold(KeyEvent.KEYCODE_DPAD_CENTER, 50)
        assertEquals(1, video.size)
        frame.over = null
        hold(KeyEvent.KEYCODE_DPAD_CENTER, 50)
        assertEquals(1, taps.size)
    }

    @Test fun `play goes to the site, Back doesn't stay here, and a phone keeps its keys`() {
        assertTrue(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(1, plays)
        assertFalse(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        frame.pointer = false
        assertFalse(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN))
    }

    private companion object { const val FRAME_MS = 16L }
}
