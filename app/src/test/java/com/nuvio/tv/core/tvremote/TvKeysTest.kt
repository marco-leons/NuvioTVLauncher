package com.nuvio.tv.core.tvremote

import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class TvKeysTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val pressed = mutableListOf<KeyEvent>()
    private var window: View? = View(context)

    private fun TestScope.keys() = TvKeys(context, this, { error("No action expected") }, { window }, { _, event -> pressed += event })
    private fun repeats() = pressed.map { "${it.action}:${it.repeatCount}" }

    @Test fun `a tap is a press and a release`() = runTest {
        assertTrue(keys().tap(KeyEvent.KEYCODE_DPAD_LEFT))
        advanceTimeBy(5_000)
        assertEquals(listOf("0:0", "1:0"), repeats())
        assertEquals(setOf(KeyEvent.KEYCODE_DPAD_LEFT), pressed.map { it.keyCode }.toSet())
    }

    @Test fun `a held button repeats until it is let go`() = runTest {
        val keys = keys()
        keys.down(KeyEvent.KEYCODE_DPAD_CENTER)
        advanceTimeBy(530)
        keys.up(KeyEvent.KEYCODE_DPAD_CENTER)
        advanceTimeBy(5_000)
        assertEquals(listOf("0:0", "0:1", "0:2", "0:3", "1:0"), repeats())
        assertTrue(pressed[1].isLongPress)
    }

    @Test fun `a new button lets go of the one before`() = runTest {
        val keys = keys()
        keys.down(KeyEvent.KEYCODE_DPAD_UP)
        keys.down(KeyEvent.KEYCODE_DPAD_DOWN)
        keys.up(KeyEvent.KEYCODE_DPAD_UP) // Late, and for a button already up
        keys.release()
        assertEquals(
            listOf(KeyEvent.KEYCODE_DPAD_UP to 0, KeyEvent.KEYCODE_DPAD_UP to 1, KeyEvent.KEYCODE_DPAD_DOWN to 0, KeyEvent.KEYCODE_DPAD_DOWN to 1),
            pressed.map { it.keyCode to it.action }
        )
    }

    @Test fun `over another app the arrows say they can't, and power never goes to Nuvio's window`() = runTest {
        val keys = keys()
        assertFalse(keys.tap(KeyEvent.KEYCODE_POWER))
        window = null
        assertFalse(keys.tap(KeyEvent.KEYCODE_DPAD_LEFT))
        assertTrue(keys.tap(KeyEvent.KEYCODE_VOLUME_UP))
        assertTrue(pressed.isEmpty())
    }
}
