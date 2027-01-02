package com.nuvio.tv.ui.screens.addon

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.nuvio.tv.core.performance.PerformanceMode
import com.nuvio.tv.ui.theme.NuvioMotion

private const val ROW_MS = 320
private const val STEP_MS = 55
private const val MOST_STEPS = 4
private const val SMALL = 0.9f

/** How far the rows have come in as Edit Home opens, in milliseconds. It happens once, not on the way back from a page opened here. */
internal class RowsArrival(private val time: Animatable<Float, *>) {
    /** A row comes in [steps] rows after the one the page opens on. */
    fun modifier(steps: Int): Modifier = Modifier.graphicsLayer {
        val share = NuvioMotion.tokens.easings.emphasized.transform(((time.value - steps.coerceAtMost(MOST_STEPS) * STEP_MS) / ROW_MS).coerceIn(0f, 1f))
        alpha = share
        scaleX = SMALL + (1f - SMALL) * share
        scaleY = scaleX
    }
}

/** Starts once the rows are there ([ready]). */
@Composable
internal fun rememberRowsArrival(ready: Boolean): RowsArrival {
    val end = ROW_MS + MOST_STEPS * STEP_MS
    var been by rememberSaveable { mutableStateOf(PerformanceMode.active.value) }
    val time = remember { Animatable(if (been) end.toFloat() else 0f) }
    LaunchedEffect(ready) {
        if (!ready || been) return@LaunchedEffect
        time.animateTo(end.toFloat(), tween(end, easing = LinearEasing))
        been = true
    }
    return remember(time) { RowsArrival(time) }
}
