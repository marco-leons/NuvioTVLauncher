package com.nuvio.tv.ui.screens.ambient

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import com.nuvio.tv.core.launcher.LauncherAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** The picture is dim for so long before the TV goes off: time to pick up the remote. */
internal const val DIM_FOR_MS = 5 * 60_000L
private const val DIM_TO = 0.8f

/**
 * Without a press of the remote for [offAfterMinutes] the TV goes to standby, dim for the last minutes of it. Any press
 * brings the picture back. The wait starts when nothing plays any more ([idle]), so it never runs from before a film.
 * Without the accessibility service (or before Android 9) the screen goes black and lets the TV's own timer turn it off.
 */
@Composable
internal fun ScreensaverSleep(controller: AmbientIdleController, idle: Boolean, offAfterMinutes: Int, turnOff: () -> Unit = ::standby) {
    LaunchedEffect(idle, offAfterMinutes) {
        controller.rest(AmbientIdleController.Rest.AWAKE)
        if (!idle || offAfterMinutes <= 0) return@LaunchedEffect
        val idleSince = SystemClock.uptimeMillis()
        controller.lastInteractionAt.collectLatest { usedAt ->
            delay(maxOf(usedAt, idleSince) + offAfterMinutes * 60_000L - DIM_FOR_MS - SystemClock.uptimeMillis())
            controller.rest(AmbientIdleController.Rest.DIMMED)
            delay(DIM_FOR_MS)
            controller.rest(AmbientIdleController.Rest.OFF)
            turnOff()
        }
    }
    val rest by controller.rest.collectAsState()
    val dark by animateFloatAsState(
        when (rest) {
            AmbientIdleController.Rest.AWAKE -> 0f
            AmbientIdleController.Rest.DIMMED -> DIM_TO
            AmbientIdleController.Rest.OFF -> 1f
        },
        tween(if (rest == AmbientIdleController.Rest.DIMMED) 4_000 else 400),
        label = "screensaverDim"
    )
    Spacer(Modifier.fillMaxSize().drawBehind { if (dark > 0f) drawRect(Color.Black, alpha = dark) }) // theme-check: ok: darkness
}

private fun standby() {
    if (Build.VERSION.SDK_INT >= 28) LauncherAccessibilityService.performGlobal(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
}
