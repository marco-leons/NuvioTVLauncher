package com.nuvio.tv.core.tvremote

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import com.nuvio.tv.MainActivity
import com.nuvio.tv.core.launcher.ButtonAction
import com.nuvio.tv.core.launcher.ButtonActionExecutor
import com.nuvio.tv.core.launcher.HomeForegroundDelivery
import com.nuvio.tv.core.launcher.LauncherAccessibilityService
import com.nuvio.tv.core.launcher.LauncherHomeRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The TV's side of the phone's buttons. In Nuvio they are real key presses. Over another app only what Android allows
 * is left: Home, volume and media keys, and with the Home button override on, Back and (from Android 13) the arrows
 * and OK. Everything here runs on the main thread, where [scope] works too.
 */
internal class TvKeys(
    private val context: Context,
    private val scope: CoroutineScope,
    private val actions: () -> ButtonActionExecutor,
    private val ownWindow: () -> View? = OwnWindows::focused,
    private val press: (View, KeyEvent) -> Unit = OwnWindows::press,
) {
    private var held: Held? = null

    private class Held(val code: Int, val downAt: Long) { var repeats: Job? = null; var opened = false }

    /** A press and release. False when the app in front can't be controlled from here. */
    fun tap(code: Int): Boolean = down(code).also { up(code) }

    fun down(code: Int): Boolean {
        held?.let { up(it.code) }
        val mine = Held(code, SystemClock.uptimeMillis())
        held = mine
        when (code) {
            KeyEvent.KEYCODE_HOME -> {
                mine.repeats = scope.launch {
                    delay(HOME_HOLD_MS)
                    mine.opened = true
                    actions().execute(ButtonAction.OpenQuickSettings)
                }
                return true
            }
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE -> {
                volume(code)
                if (code != KeyEvent.KEYCODE_VOLUME_MUTE) mine.repeat { volume(code) }
                return true
            }
            // Android doesn't take this one from an app's window
            KeyEvent.KEYCODE_POWER -> return Build.VERSION.SDK_INT >= 28 && LauncherAccessibilityService.performGlobal(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
        }
        val window = ownWindow()
        if (window == null) {
            if (code in MEDIA) return media(code)
            val action = GLOBAL_ACTIONS[code] ?: return false
            return LauncherAccessibilityService.performGlobal(action).also { done ->
                if (done && code != KeyEvent.KEYCODE_BACK && code != KeyEvent.KEYCODE_DPAD_CENTER) mine.repeat { LauncherAccessibilityService.performGlobal(action) }
            }
        }
        press(window, event(mine, KeyEvent.ACTION_DOWN, 0))
        var count = 0
        mine.repeat { ownWindow()?.let { press(it, event(mine, KeyEvent.ACTION_DOWN, ++count)) } }
        return true
    }

    fun up(code: Int) {
        val mine = held?.takeIf { it.code == code } ?: return
        held = null
        mine.repeats?.cancel()
        when (code) {
            KeyEvent.KEYCODE_HOME -> if (!mine.opened) home(mine.downAt)
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_POWER -> Unit
            else -> ownWindow()?.let { press(it, event(mine, KeyEvent.ACTION_UP, 0)) }
        }
    }

    /** The phone is gone: a held button is let go. */
    fun release() { held?.let { up(it.code) } }

    /** Repeats while held, as a remote does; never for longer than [HOLD_LIMIT_MS], should the release get lost. */
    private fun Held.repeat(again: () -> Unit) {
        repeats = scope.launch {
            delay(FIRST_REPEAT_MS)
            val until = SystemClock.uptimeMillis() + HOLD_LIMIT_MS
            while (SystemClock.uptimeMillis() < until) {
                again()
                delay(REPEAT_MS)
            }
            up(code)
        }
    }

    private fun home(pressedAt: Long) {
        if (HomeForegroundDelivery.deliver(SystemClock.uptimeMillis())) return
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_MAIN, null, context, MainActivity::class.java).addCategory(Intent.CATEGORY_HOME)
                    .putExtra(LauncherHomeRequest.EXTRA_GO_HOME, true)
                    .putExtra(LauncherHomeRequest.EXTRA_HOME_PRESS_UPTIME_MS, pressedAt)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }

    private fun volume(code: Int) {
        val direction = when (code) {
            KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
            KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
            else -> AudioManager.ADJUST_TOGGLE_MUTE
        }
        runCatching { context.getSystemService(AudioManager::class.java)?.adjustSuggestedStreamVolume(direction, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI) }
    }

    private fun media(code: Int): Boolean = runCatching {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
    }.isSuccess

    private fun event(held: Held, action: Int, repeat: Int) = KeyEvent(
        held.downAt, SystemClock.uptimeMillis(), action, held.code, repeat, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
        if (action == KeyEvent.ACTION_DOWN && repeat > 0) KeyEvent.FLAG_LONG_PRESS.takeIf { repeat == 1 } ?: 0 else 0,
        InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD
    )

    companion object {
        private const val FIRST_REPEAT_MS = 400L
        private const val REPEAT_MS = 60L
        private const val HOME_HOLD_MS = 500L
        private const val HOLD_LIMIT_MS = 20_000L

        private val MEDIA = setOf(
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP,
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        )

        private val GLOBAL_ACTIONS: Map<Int, Int> = buildMap {
            put(KeyEvent.KEYCODE_BACK, AccessibilityService.GLOBAL_ACTION_BACK)
            if (Build.VERSION.SDK_INT >= 33) {
                put(KeyEvent.KEYCODE_DPAD_UP, AccessibilityService.GLOBAL_ACTION_DPAD_UP)
                put(KeyEvent.KEYCODE_DPAD_DOWN, AccessibilityService.GLOBAL_ACTION_DPAD_DOWN)
                put(KeyEvent.KEYCODE_DPAD_LEFT, AccessibilityService.GLOBAL_ACTION_DPAD_LEFT)
                put(KeyEvent.KEYCODE_DPAD_RIGHT, AccessibilityService.GLOBAL_ACTION_DPAD_RIGHT)
                put(KeyEvent.KEYCODE_DPAD_CENTER, AccessibilityService.GLOBAL_ACTION_DPAD_CENTER)
            }
        }

        /** The buttons a phone may press; anything else is refused. */
        val ALLOWED = MEDIA + setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN,
        )

        /** Whether the arrows and OK work over other apps on this TV. */
        fun worksOverOtherApps(): Boolean = Build.VERSION.SDK_INT >= 33 && LauncherAccessibilityService.isOperational.value
    }
}
