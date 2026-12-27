package com.nuvio.tv.core.gaming.moonlight

import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import com.limelight.binding.input.ControllerHandler
import com.limelight.binding.input.KeyboardTranslator
import com.limelight.nvstream.NvConnection
import com.limelight.nvstream.input.KeyboardPacket
import com.limelight.nvstream.input.MouseButtonPacket
import com.limelight.nvstream.jni.MoonBridge

/** Passes buttons, keys and the mouse on to the PC. Moonlight's own code does the game controllers. */
internal class StreamInput(private val connection: NvConnection, private val controllers: ControllerHandler, private val keyboard: KeyboardTranslator) {
    /** The remote's arrows move the mouse and OK clicks, instead of acting as a controller. */
    var remoteIsMouse = false
    private var modifiers = 0
    private var buttons = 0

    /** False when the button isn't for the PC. */
    fun key(event: KeyEvent, gamepad: Boolean): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        if (!gamepad && remoteIsMouse && mouseByRemote(event, down)) return true
        if (ControllerHandler.isGameControllerDevice(event.device) && (if (down) controllers.handleButtonDown(event) else controllers.handleButtonUp(event))) return true
        return type(event, down)
    }

    private fun type(event: KeyEvent, down: Boolean): Boolean {
        val modifier = when (event.keyCode) {
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> KeyboardPacket.MODIFIER_CTRL
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> KeyboardPacket.MODIFIER_SHIFT
            KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> KeyboardPacket.MODIFIER_ALT
            KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT -> KeyboardPacket.MODIFIER_META
            else -> 0
        }.toInt()
        modifiers = if (down) modifiers or modifier else modifiers and modifier.inv()
        val key = keyboard.translate(event.keyCode, event.deviceId)
        if (key.toInt() == 0) {
            val letter = event.unicodeChar
            if (letter == 0 || letter and KeyCharacterMap.COMBINING_ACCENT != 0) return false
            if (down) connection.sendUtf8Text(String(Character.toChars(letter)))
            return true
        }
        if (down && event.repeatCount > 0) return true
        connection.sendKeyboardInput(
            key, if (down) KeyboardPacket.KEY_DOWN else KeyboardPacket.KEY_UP, modifiers.toByte(),
            if (keyboard.hasNormalizedMapping(event.keyCode, event.deviceId)) 0 else MoonBridge.SS_KBE_FLAG_NON_NORMALIZED
        )
        return true
    }

    private fun mouseByRemote(event: KeyEvent, down: Boolean): Boolean {
        // Slow at first, to land on something small.
        val step = (STEP + event.repeatCount * FASTER).coerceAtMost(FASTEST).toShort()
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) connection.sendMouseMove((-step).toShort(), 0)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) connection.sendMouseMove(step, 0)
            KeyEvent.KEYCODE_DPAD_UP -> if (down) connection.sendMouseMove(0, (-step).toShort())
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) connection.sendMouseMove(0, step)
            KeyEvent.KEYCODE_DPAD_CENTER -> if (event.repeatCount == 0) click(MouseButtonPacket.BUTTON_LEFT, down)
            else -> return false
        }
        return true
    }

    private fun click(button: Byte, down: Boolean) = if (down) connection.sendMouseButtonDown(button) else connection.sendMouseButtonUp(button)

    /** Sticks and triggers, or a mouse at ([x], [y]) of a picture of [width] x [height]. */
    fun motion(event: MotionEvent, x: Float, y: Float, width: Int, height: Int): Boolean {
        if (event.source and InputDevice.SOURCE_CLASS_JOYSTICK != 0) return controllers.handleMotionEvent(event)
        if (event.source and InputDevice.SOURCE_CLASS_POINTER == 0 || width <= 0 || height <= 0) return false
        connection.sendMousePosition(
            x.coerceIn(0f, width.toFloat()).toInt().toShort(), y.coerceIn(0f, height.toFloat()).toInt().toShort(), width.toShort(), height.toShort()
        )
        if (event.actionMasked == MotionEvent.ACTION_SCROLL) {
            connection.sendMouseHighResScroll((event.getAxisValue(MotionEvent.AXIS_VSCROLL) * WHEEL).toInt().toShort())
            connection.sendMouseHighResHScroll((event.getAxisValue(MotionEvent.AXIS_HSCROLL) * WHEEL).toInt().toShort())
        }
        // A finger has no buttons: down is the left one.
        val finger = event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
        val now = if (!finger) event.buttonState
        else if (event.actionMasked in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP)) MotionEvent.BUTTON_PRIMARY else 0
        val changed = now xor buttons
        buttons = now
        for ((mask, button) in MOUSE) if (changed and mask != 0) click(button, now and mask != 0)
        return true
    }

    private companion object {
        const val STEP = 6
        const val FASTER = 3
        const val FASTEST = 60
        const val WHEEL = 120
        val MOUSE = listOf(
            MotionEvent.BUTTON_PRIMARY to MouseButtonPacket.BUTTON_LEFT, MotionEvent.BUTTON_SECONDARY to MouseButtonPacket.BUTTON_RIGHT, MotionEvent.BUTTON_TERTIARY to MouseButtonPacket.BUTTON_MIDDLE
        )
    }
}
