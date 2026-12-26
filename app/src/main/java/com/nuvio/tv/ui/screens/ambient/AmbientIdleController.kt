package com.nuvio.tv.ui.screens.ambient

import android.os.SystemClock
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AmbientIdleController {
    private val _lastInteractionAt = MutableStateFlow(SystemClock.uptimeMillis())
    val lastInteractionAt: StateFlow<Long> = _lastInteractionAt.asStateFlow()

    private val _isShowing = MutableStateFlow(false)
    val isShowing: StateFlow<Boolean> = _isShowing.asStateFlow()

    private var swallowedKeyCode: Int? = null

    /** Without use the TV dims, then goes to standby ([ScreensaverSleep]). */
    enum class Rest { AWAKE, DIMMED, OFF }
    private val _rest = MutableStateFlow(Rest.AWAKE)
    val rest: StateFlow<Rest> = _rest.asStateFlow()

    fun rest(rest: Rest) {
        _rest.value = rest
    }

    /** The screensaver is switched on in Settings (set by [AmbientModeHost]), so it can be started by hand. */
    @Volatile var enabled: Boolean = false

    fun onInteraction() {
        _lastInteractionAt.value = SystemClock.uptimeMillis()
        _rest.value = Rest.AWAKE
    }

    fun show() {
        _isShowing.value = true
    }

    fun dismiss() {
        _isShowing.value = false
        onInteraction()
    }

    fun consumeKeyEvent(event: KeyEvent): Boolean {
        val dark = _rest.value != Rest.AWAKE
        onInteraction()
        val continuesSwallowedPress = event.keyCode == swallowedKeyCode &&
            (event.action == KeyEvent.ACTION_UP || event.repeatCount > 0)
        if (continuesSwallowedPress) {
            if (event.action == KeyEvent.ACTION_UP) swallowedKeyCode = null
            return true
        }
        swallowedKeyCode = null
        if ((_isShowing.value || dark) && event.action == KeyEvent.ACTION_DOWN) {
            swallowedKeyCode = event.keyCode
            dismiss()
            return true
        }
        return false
    }
}
