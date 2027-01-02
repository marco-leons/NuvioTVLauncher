package com.nuvio.tv.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import com.nuvio.tv.core.performance.PerformanceMode
import com.nuvio.tv.ui.theme.NuvioMotion

/**
 * Home to Edit Home and back: Home sinks away while the page pops up over it, and comes forward again as the page drops
 * back. Performance Mode keeps the plain fade.
 */
internal object EditHomeTransition {
    private const val PAGE_SMALL = 0.84f
    private const val HOME_SMALL = 0.92f
    private val times get() = NuvioMotion.tokens.durations

    fun applies(from: String, to: String): Boolean = !PerformanceMode.active.value &&
        ((from == Screen.Home.route && to == Screen.CatalogOrder.route) || (from == Screen.CatalogOrder.route && to == Screen.Home.route))

    /** A little past its size and back: that is the pop. */
    val pageIn: EnterTransition
        get() = scaleIn(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow), initialScale = PAGE_SMALL) +
            fadeIn(tween(times.fast))
    val homeOut: ExitTransition get() = scaleOut(NuvioMotion.mediumTween(), targetScale = HOME_SMALL) + fadeOut(tween(times.fast))
    val homeIn: EnterTransition get() = scaleIn(tween(times.medium, easing = NuvioMotion.tokens.easings.emphasized), initialScale = HOME_SMALL) + fadeIn(tween(times.fast))
    val pageOut: ExitTransition get() = scaleOut(tween(times.medium, easing = NuvioMotion.tokens.easings.emphasized), targetScale = PAGE_SMALL) + fadeOut(tween(times.fast))
}
