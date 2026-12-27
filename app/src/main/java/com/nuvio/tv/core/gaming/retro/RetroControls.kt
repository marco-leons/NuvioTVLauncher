package com.nuvio.tv.core.gaming.retro

import android.view.KeyEvent
import kotlin.math.abs

/**
 * What a button does in an old game. The consoles' controllers have A at the right and B at the bottom, Android's the
 * other way round, so those two swap to keep every button in its place; so do X and Y. A TV remote plays as player one.
 */
internal object RetroControls {
    private val gamepad = mapOf(
        KeyEvent.KEYCODE_BUTTON_A to KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_B to KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_BUTTON_X to KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_Y to KeyEvent.KEYCODE_BUTTON_X
    ) + listOf(
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR
    ).associateWith { it }

    /** Arrows steer, OK is A, Rewind is B, Play is Start, Forward is Select. On a keyboard: Z and X, Enter and Shift. */
    private val remote = mapOf(
        KeyEvent.KEYCODE_DPAD_CENTER to KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_X to KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_MEDIA_REWIND to KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_Z to KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MEDIA_PLAY to KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_MEDIA_PAUSE to KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_ENTER to KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_SHIFT_RIGHT to KeyEvent.KEYCODE_BUTTON_SELECT
    )

    private val arrows = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)

    /** The console's button for [keyCode], or null when the game has nothing on it. */
    fun button(keyCode: Int, fromGamepad: Boolean): Int? =
        if (keyCode in arrows) keyCode else (if (fromGamepad) gamepad else remote)[keyCode]

    /** The arrows: the D-pad, or the stick on a console whose controller had none. */
    fun arrows(hatX: Float, hatY: Float, stickX: Float, stickY: Float, ownStick: Boolean): Pair<Float, Float> {
        fun one(hat: Float, stick: Float) = if (hat != 0f || ownStick || abs(stick) < STICK) hat else if (stick > 0) 1f else -1f
        return one(hatX, stickX) to one(hatY, stickY)
    }

    /** A pulled trigger counts as pressed from here. */
    const val TRIGGER = 0.5f
    private const val STICK = 0.5f
}

/** Gives each controller its player, in the order they are first used. A remote is always player one. */
internal class RetroPlayers {
    private val seats = ArrayList<Int>()

    fun of(deviceId: Int, isGamepad: Boolean): Int {
        if (!isGamepad) return 0
        if (deviceId !in seats) seats.add(deviceId)
        return seats.indexOf(deviceId).coerceAtMost(MOST - 1)
    }

    private companion object { const val MOST = 4 }
}
